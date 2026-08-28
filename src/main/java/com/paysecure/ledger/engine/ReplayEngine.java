package com.paysecure.ledger.engine;

import com.paysecure.ledger.account.Account;
import com.paysecure.ledger.account.AccountRegistry;
import com.paysecure.ledger.config.LedgerProperties;
import com.paysecure.ledger.event.LedgerEvent;
import com.paysecure.ledger.journal.Disposition;
import com.paysecure.ledger.journal.EntryKind;
import com.paysecure.ledger.journal.HoldAction;
import com.paysecure.ledger.journal.HoldRecord;
import com.paysecure.ledger.journal.Journal;
import com.paysecure.ledger.journal.store.InMemoryJournalStore;
import com.paysecure.ledger.journal.store.JournalStore;
import com.paysecure.ledger.journal.Posting;
import com.paysecure.ledger.money.Allocator;
import com.paysecure.ledger.money.Money;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Replays an event stream into a fresh append-only journal.
 *
 * <p>Stateless between calls: the journal is created per replay and returned, so
 * two replays with different configuration cannot contaminate each other. That is
 * what lets the ambiguity tests run four configurations side by side.
 *
 * <h2>How days advance</h2>
 *
 * The stream is consumed in the order given, not sorted. The current day advances
 * when an event arrives from a later day, and each day is closed as it is left
 * behind. An event whose presented day is <em>earlier</em> than the current day is
 * a late arrival: it is applied, dated as the brief dates it, and flagged. E10 is
 * exactly this -- presented day 5, but reaching the core after day-6 event E9.
 *
 * <p>Late arrival needs no special repair path because the day close re-sweeps the
 * whole window and interest is derived from final balances. The same machinery
 * that handles E7's backdating handles E10's late arrival.
 */
@Service
public class ReplayEngine {

    private final LedgerProperties properties;
    private final OverdraftFeeAssessor feeAssessor;
    private final InterestAccountant interestAccountant;

    public ReplayEngine(LedgerProperties properties,
                        OverdraftFeeAssessor feeAssessor,
                        InterestAccountant interestAccountant) {
        this.properties = properties;
        this.feeAssessor = feeAssessor;
        this.interestAccountant = interestAccountant;
    }

    public LedgerProperties properties() {
        return properties;
    }

    /** Replays into heap storage. This is what {@code main} always does. */
    public ReplayResult replay(AccountRegistry registry, List<LedgerEvent> events) {
        return replay(registry, events, new InMemoryJournalStore());
    }

    /**
     * Replays into the supplied storage. Exists so the H2-backed store on branch
     * feat/h2-journal can be driven through exactly the same engine and compared
     * against the heap run on equal terms.
     */
    public ReplayResult replay(AccountRegistry registry, List<LedgerEvent> events,
                               JournalStore store) {
        Journal journal = new Journal(registry, store);

        bookOpeningBalances(registry, journal);

        int currentDay = 0;
        int streamIndex = 0;
        for (LedgerEvent event : events) {
            streamIndex++;
            while (currentDay < event.presentedDay()) {
                if (currentDay >= properties.firstDay()) {
                    closeDay(registry, journal, currentDay);
                }
                currentDay++;
            }
            if (event.presentedDay() < currentDay) {
                journal.appendNote("late arrival: " + event.id() + " is presented on day "
                        + event.presentedDay() + " but reached the core after day "
                        + currentDay + " events. Applied with its own presented day and value"
                        + " date; the day close re-sweeps the window, so no repair path is"
                        + " needed.");
            }
            apply(journal, streamIndex, event, currentDay);
        }

        while (currentDay <= properties.lastDay()) {
            if (currentDay >= properties.firstDay()) {
                closeDay(registry, journal, currentDay);
            }
            currentDay++;
        }

        return new ReplayResult(registry, events, journal);
    }

    private void bookOpeningBalances(AccountRegistry registry, Journal journal) {
        for (Account account : registry.all()) {
            journal.append("OPENING", account.id(), EntryKind.OPENING, account.openingBalance(),
                    0, 0, null, "opening balance");
        }
    }

    // ------------------------------------------------------------------ close

    /**
     * Close a day: assess overdraft fees, snapshot what was observed, and on the
     * capitalisation day accrue and capitalise interest.
     *
     * <p>Order matters. Fees are booked before interest is computed, because a fee
     * is part of the closing balance the accrual runs on. It happens to be
     * provably immaterial -- a fee only exists on a negative day, and a negative
     * day accrues nothing -- but the order is chosen rather than accidental.
     */
    private void closeDay(AccountRegistry registry, Journal journal, int day) {
        for (Account account : registry.all()) {
            Money preFee = journal.closingBalance(account.id(), day);
            List<Integer> feeDays = feeAssessor.sweep(journal, account, day);
            Money closing = journal.closingBalance(account.id(), day);
            journal.appendDayClose(account.id(), day, preFee, closing, feeDays);
        }

        if (day == properties.capitalisationDay()) {
            // Accrue for every account first, then capitalise, so that no
            // account's accrual can see another's capitalisation posting.
            List<List<com.paysecure.ledger.journal.Accrual>> perAccount = new ArrayList<>();
            for (Account account : registry.all()) {
                perAccount.add(interestAccountant.accrue(journal, account));
            }
            int index = 0;
            for (Account account : registry.all()) {
                interestAccountant.capitalise(journal, account, perAccount.get(index++), day);
            }
        }
    }

    // ------------------------------------------------------------------ apply

    private void apply(Journal journal, int streamIndex, LedgerEvent event, int currentDay) {
        switch (event.type()) {
            case CREDIT -> applyMovement(journal, streamIndex, event, EntryKind.CREDIT, false);
            case DEBIT -> applyMovement(journal, streamIndex, event, EntryKind.DEBIT, true);
            case AUTHORIZATION -> applyAuthorization(journal, streamIndex, event, currentDay);
            case SETTLEMENT -> applySettlement(journal, streamIndex, event);
            case REVERSAL -> applyReversal(journal, streamIndex, event);
        }
    }

    /**
     * A booked credit or debit. Note what is <em>not</em> here: an available-balance
     * test. The brief gates authorizations on available balance, not booked
     * movements. E7 therefore posts and overdraws the account, which is precisely
     * why an overdraft fee exists. See AMBIGUITIES.md A16.
     */
    private void applyMovement(Journal journal, int streamIndex, LedgerEvent event,
                               EntryKind kind, boolean negate) {
        List<Money> parts = Allocator.allocate(event.amount(), event.instalments(),
                properties.instalmentResidual());

        List<Long> seqs = new ArrayList<>();
        int part = 0;
        for (Money slice : parts) {
            part++;
            String reference = event.instalments() > 1
                    ? "instalment " + part + "/" + event.instalments()
                    : null;
            Posting posting = journal.append(event.id(), event.accountId(), kind,
                    negate ? slice.negate() : slice, event.presentedDay(), event.valueDate(),
                    reference, event.note());
            seqs.add(posting.seq());
        }

        String detail = event.instalments() > 1
                ? event.amount() + " split into " + event.instalments() + " instalments: "
                        + parts.stream().map(Money::formatted).toList()
                        + " (three exactly equal amounts do not exist at "
                        + event.amount().currency().exponent() + " dp)"
                : event.amount().toString();

        journal.appendDecision(streamIndex, event.id(), describe(event), event.accountId(),
                event.presentedDay(), Disposition.APPLIED, "OK", detail, seqs, List.of());
    }

    /**
     * An authorization is approved only if the available balance -- ledger balance
     * minus active holds -- remains at or above zero after the hold is applied.
     *
     * <p>The ledger balance used is the balance as of the day the authorization is
     * presented: available balance is a statement about today, not about the whole
     * future of the ledger.
     */
    private void applyAuthorization(Journal journal, int streamIndex, LedgerEvent event,
                                    int currentDay) {
        String authId = event.authorizationId();

        if (journal.authorizationExists(authId)) {
            journal.appendDecision(streamIndex, event.id(), describe(event), event.accountId(),
                    event.presentedDay(), Disposition.REJECTED, "DUPLICATE_AUTHORIZATION_ID",
                    "authorization " + authId + " has already been placed", List.of(), List.of());
            return;
        }

        Money ledger = journal.closingBalance(event.accountId(), currentDay);
        Money holds = journal.activeHolds(event.accountId(), currentDay);
        Money available = ledger.minus(holds);
        Money afterHold = available.minus(event.amount());

        String arithmetic = "ledger " + ledger.formatted()
                + " - holds " + holds.formatted()
                + " - hold " + event.amount().formatted()
                + " = " + afterHold.formatted();

        if (afterHold.isAtOrAboveZero()) {
            HoldRecord hold = journal.appendHold(event.id(), event.accountId(), authId,
                    HoldAction.PLACE, event.amount(), event.presentedDay(), event.valueDate(),
                    "hold placed by " + event.id());
            journal.appendDecision(streamIndex, event.id(), describe(event), event.accountId(),
                    event.presentedDay(), Disposition.APPROVED, "OK",
                    arithmetic + " >= 0", List.of(), List.of(hold.seq()));
        } else {
            journal.appendDecision(streamIndex, event.id(), describe(event), event.accountId(),
                    event.presentedDay(), Disposition.DECLINED, "INSUFFICIENT_AVAILABLE_BALANCE",
                    arithmetic + " < 0", List.of(), List.of());
        }
    }

    /**
     * A settlement discharges an authorization and posts the settled amount.
     *
     * <p>A settlement that names an authorization the ledger has never seen is
     * refused outright: no posting, no hold record, nothing leaves the account.
     * That is E6/Auth-Z. The refusal is itself recorded, so the absence of money
     * movement is provable rather than merely claimed.
     *
     * <p>No available-balance test applies. The funds were committed when the
     * authorization was approved; re-testing at settlement would let an account
     * that has since moved reject money it already promised.
     */
    private void applySettlement(Journal journal, int streamIndex, LedgerEvent event) {
        String authId = event.authorizationId();
        Money placed = journal.placedUnder(authId);

        if (placed == null) {
            journal.appendDecision(streamIndex, event.id(), describe(event), event.accountId(),
                    event.presentedDay(), Disposition.REJECTED, "UNKNOWN_AUTHORIZATION",
                    "no authorization '" + authId + "' exists in the ledger; "
                            + event.amount() + " retained, no postings created",
                    List.of(), List.of());
            return;
        }

        if (journal.authorizationFullyReleased(authId)) {
            journal.appendDecision(streamIndex, event.id(), describe(event), event.accountId(),
                    event.presentedDay(), Disposition.REJECTED, "AUTHORIZATION_ALREADY_SETTLED",
                    "authorization " + authId + " has already been discharged",
                    List.of(), List.of());
            return;
        }

        Posting posting = journal.append(event.id(), event.accountId(), EntryKind.SETTLEMENT,
                event.amount().negate(), event.presentedDay(), event.valueDate(),
                "settles:" + authId, event.note());

        // Full discharge: one settlement closes the authorization and the whole
        // hold falls away, including any unused margin. The alternative -- release
        // only the settled amount and keep the remainder held for a possible
        // further settlement -- is a live choice; see AMBIGUITIES.md A18. It makes
        // no difference to this stream and a test pins that.
        Money releaseAmount = properties.settlementReleasesFullHold()
                ? placed
                : minOf(event.amount(), journal.activeHolds(event.accountId(),
                        event.presentedDay()));

        HoldRecord release = journal.appendHold(event.id(), event.accountId(), authId,
                HoldAction.RELEASE, releaseAmount, event.presentedDay(), event.valueDate(),
                "released by settlement " + event.id());

        String detail = "settled " + event.amount() + " against a " + placed
                + " hold; released " + releaseAmount;
        if (event.amount().compareTo(placed) > 0) {
            detail += " (settlement exceeds the authorized amount)";
            journal.appendNote(event.id() + " settled " + event.amount()
                    + " against a hold of only " + placed);
        }

        journal.appendDecision(streamIndex, event.id(), describe(event), event.accountId(),
                event.presentedDay(), Disposition.APPLIED, "OK", detail,
                List.of(posting.seq()), List.of(release.seq()));
    }

    /**
     * A reversal appends mirroring postings. It does not reach back and delete,
     * amend or annotate the original -- E7's posting is still there, untouched,
     * with its own sequence number, and the ledger simply contains both facts.
     *
     * <p>The reversal's value date is the one the brief states (day 2, matching
     * E7). Where a reversal's stated value date differs from the original's, the
     * stated one wins and the discrepancy is noted rather than silently corrected.
     */
    private void applyReversal(Journal journal, int streamIndex, LedgerEvent event) {
        String target = event.reversesEventId();
        List<Posting> originals = journal.postingsFor(target);

        if (originals.isEmpty()) {
            journal.appendDecision(streamIndex, event.id(), describe(event), event.accountId(),
                    event.presentedDay(), Disposition.REJECTED, "UNKNOWN_EVENT",
                    "no postings exist for event " + target, List.of(), List.of());
            return;
        }

        if (journal.isReversed(target)) {
            journal.appendDecision(streamIndex, event.id(), describe(event), event.accountId(),
                    event.presentedDay(), Disposition.REJECTED, "ALREADY_REVERSED",
                    "event " + target + " has already been reversed", List.of(), List.of());
            return;
        }

        List<Long> seqs = new ArrayList<>();
        Money total = null;
        for (Posting original : originals) {
            if (original.valueDate() != event.valueDate()) {
                journal.appendNote(event.id() + " reverses " + target + " with value date day "
                        + event.valueDate() + ", but the original was value dated day "
                        + original.valueDate() + ". The stated value date is used.");
            }
            Posting mirror = journal.append(event.id(), original.accountId(), EntryKind.REVERSAL,
                    original.amount().negate(), event.presentedDay(), event.valueDate(),
                    "reverses:" + target,
                    "reverses posting #" + original.seq() + " (" + original.eventId() + ")");
            seqs.add(mirror.seq());
            total = total == null ? mirror.amount() : total.plus(mirror.amount());
        }

        journal.appendDecision(streamIndex, event.id(), describe(event), event.accountId(),
                event.presentedDay(), Disposition.APPLIED, "OK",
                "reversed " + target + " with " + seqs.size() + " mirroring posting(s), net "
                        + total, seqs, List.of());
    }

    private static Money minOf(Money left, Money right) {
        return left.compareTo(right) <= 0 ? left : right;
    }

    private static String describe(LedgerEvent event) {
        StringBuilder sb = new StringBuilder(event.type().name());
        if (event.authorizationId() != null) {
            sb.append(' ').append(event.authorizationId());
        }
        if (event.reversesEventId() != null) {
            sb.append(" of ").append(event.reversesEventId());
        }
        return sb.toString();
    }
}
