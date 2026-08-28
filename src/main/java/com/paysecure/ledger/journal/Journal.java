package com.paysecure.ledger.journal;

import com.paysecure.ledger.account.AccountRegistry;
import com.paysecure.ledger.journal.store.InMemoryJournalStore;
import com.paysecure.ledger.journal.store.JournalStore;
import com.paysecure.ledger.money.Currency;
import com.paysecure.ledger.money.Money;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The append-only journal: seven parallel record streams and one sequence
 * counter.
 *
 * <p>There is deliberately no update, no remove, no clear and no setter. The
 * lists are private, every accessor hands back an unmodifiable copy, and every
 * record is an immutable Java record. The only mutating verb in the API is
 * {@code append}.
 *
 * <p>Consequences of that discipline, all visible elsewhere in the code:
 * an authorization is not closed but released; a debit is not cancelled but
 * reversed with a mirroring posting; a fee is not recalculated but assessed once
 * and left standing. The last of those is the subject of KnownFailureTest.
 *
 * <p>Balances are never stored. They are always folded from the postings, which
 * is what makes a value-dated ledger with backdated entries tractable: asking
 * for day 2's closing balance after day 5's events is just a different filter
 * over the same immutable stream.
 */
public final class Journal {

    private final AccountRegistry registry;
    private final JournalStore store;

    /** Defaults to heap storage. This is the constructor {@code main} uses. */
    public Journal(AccountRegistry registry) {
        this(registry, new InMemoryJournalStore());
    }

    /**
     * Storage is injected so the same journal semantics can run over heap lists or
     * over H2 without the folding, the queries or the append-only discipline
     * knowing which. See {@link JournalStore}.
     */
    public Journal(AccountRegistry registry, JournalStore store) {
        this.registry = registry;
        this.store = store;
    }

    public JournalStore store() {
        return store;
    }

    // ---------------------------------------------------------------- appends

    public Posting append(String eventId, String accountId, EntryKind kind, Money amount,
                          int presentedDay, int valueDate, String reference, String memo) {
        Currency expected = registry.currencyOf(accountId);
        if (amount.currency() != expected) {
            throw new IllegalArgumentException(
                    "posting to " + accountId + " must be in " + expected
                            + ", got " + amount.currency());
        }
        Posting posting = new Posting(store.allocateSequence(), eventId, accountId, kind, amount,
                presentedDay, valueDate, reference, memo);
        store.add(posting);
        return posting;
    }

    public HoldRecord appendHold(String eventId, String accountId, String authorizationId,
                                 HoldAction action, Money amount, int presentedDay,
                                 int valueDate, String memo) {
        HoldRecord record = new HoldRecord(store.allocateSequence(), eventId, accountId,
                authorizationId, action, amount, presentedDay, valueDate, memo);
        store.add(record);
        return record;
    }

    public Decision appendDecision(int streamIndex, String eventId, String description,
                                   String accountId, int presentedDay, Disposition disposition,
                                   String reasonCode, String detail,
                                   List<Long> postingSeqs, List<Long> holdSeqs) {
        Decision decision = new Decision(store.allocateSequence(), streamIndex, eventId,
                description, accountId, presentedDay, disposition, reasonCode, detail,
                postingSeqs, holdSeqs);
        store.add(decision);
        return decision;
    }

    public FeeAssessment appendFeeAssessment(String accountId, int forDay, int assessedOnDay,
                                             Money preFeeBalance, Money fee, long postingSeq) {
        FeeAssessment assessment = new FeeAssessment(store.allocateSequence(), accountId, forDay,
                assessedOnDay, preFeeBalance, fee, postingSeq);
        store.add(assessment);
        return assessment;
    }

    public Accrual appendAccrual(String accountId, int day, Money basis, BigDecimal exact,
                                 Money rounded, Accrual.BasisSource source) {
        Accrual accrual = new Accrual(store.allocateSequence(), accountId, day, basis, exact,
                rounded, source);
        store.add(accrual);
        return accrual;
    }

    public Capitalisation appendCapitalisation(String accountId, int day, List<Accrual> dayAccruals,
                                              Money total, Money sumOfRounded,
                                              Money roundedSumOfExact, long postingSeq) {
        Capitalisation capitalisation = new Capitalisation(store.allocateSequence(), accountId, day,
                dayAccruals, total, sumOfRounded, roundedSumOfExact, postingSeq);
        store.add(capitalisation);
        return capitalisation;
    }

    public DayClose appendDayClose(String accountId, int day, Money observedPreFee,
                                   Money observedClosing, List<Integer> feeDaysBooked) {
        DayClose close = new DayClose(store.allocateSequence(), accountId, day, observedPreFee,
                observedClosing, feeDaysBooked);
        store.add(close);
        return close;
    }

    public void appendNote(String note) {
        store.addNote(note);
    }

    // ------------------------------------------------------------- read views

    public List<Posting> postings() {
        return store.postings();
    }

    public List<HoldRecord> holds() {
        return store.holds();
    }

    public List<Decision> decisions() {
        return store.decisions();
    }

    public List<FeeAssessment> feeAssessments() {
        return store.feeAssessments();
    }

    public List<Accrual> accruals() {
        return store.accruals();
    }

    public List<Capitalisation> capitalisations() {
        return store.capitalisations();
    }

    public List<DayClose> dayCloses() {
        return store.dayCloses();
    }

    public List<String> notes() {
        return store.notes();
    }

    public long nextSequence() {
        return store.nextSequence();
    }

    public AccountRegistry registry() {
        return registry;
    }

    public Decision decisionFor(String eventId) {
        return store.decisions().stream()
                .filter(d -> d.eventId().equals(eventId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("no decision for " + eventId));
    }

    public List<Posting> postingsFor(String eventId) {
        return store.postings().stream().filter(p -> p.eventId().equals(eventId)).toList();
    }

    // --------------------------------------------------------------- balances

    /** Start a value-dated balance query. */
    public BalanceQuery query(String accountId) {
        return new BalanceQuery(accountId, Integer.MAX_VALUE, Long.MAX_VALUE,
                Integer.MAX_VALUE, EnumSet.noneOf(EntryKind.class));
    }

    /**
     * Closing ledger balance for a day: every posting with value_date on or
     * before that day, as the journal currently stands.
     */
    public Money closingBalance(String accountId, int day) {
        return query(accountId).asOf(day).balance();
    }

    /**
     * Total held against an account by authorizations that have been placed and
     * not released, considering only records presented on or before {@code day}.
     */
    public Money activeHolds(String accountId, int day, long uptoSeq) {
        Currency currency = registry.currencyOf(accountId);
        Map<String, Long> netUnits = new HashMap<>();
        for (HoldRecord record : store.holds()) {
            if (!record.accountId().equals(accountId)) {
                continue;
            }
            if (record.presentedDay() > day || record.seq() > uptoSeq) {
                continue;
            }
            long units = currency.minorUnits(record.amount().amount());
            long signed = record.action() == HoldAction.PLACE ? units : -units;
            netUnits.merge(record.authorizationId(), signed, Long::sum);
        }
        long total = 0;
        for (long net : netUnits.values()) {
            // An over-release cannot make an account richer, so clamp at zero
            // per authorization rather than in aggregate.
            total += Math.max(0L, net);
        }
        return new Money(currency, currency.fromMinorUnits(total));
    }

    public Money activeHolds(String accountId, int day) {
        return activeHolds(accountId, day, Long.MAX_VALUE);
    }

    /** Available balance: ledger balance as of {@code day}, minus active holds. */
    public Money availableBalance(String accountId, int day, long uptoSeq) {
        return query(accountId).asOf(day).upToSeq(uptoSeq).balance()
                .minus(activeHolds(accountId, day, uptoSeq));
    }

    public Money availableBalance(String accountId, int day) {
        return availableBalance(accountId, day, Long.MAX_VALUE);
    }

    /** Total placed under an authorization id, or null if it was never placed. */
    public Money placedUnder(String authorizationId) {
        Money total = null;
        for (HoldRecord record : store.holds()) {
            if (record.authorizationId().equals(authorizationId)
                    && record.action() == HoldAction.PLACE) {
                total = total == null ? record.amount() : total.plus(record.amount());
            }
        }
        return total;
    }

    public boolean authorizationExists(String authorizationId) {
        return placedUnder(authorizationId) != null;
    }

    public boolean authorizationFullyReleased(String authorizationId) {
        Money placed = placedUnder(authorizationId);
        if (placed == null) {
            return false;
        }
        Money released = Money.zero(placed.currency());
        for (HoldRecord record : store.holds()) {
            if (record.authorizationId().equals(authorizationId)
                    && record.action() == HoldAction.RELEASE) {
                released = released.plus(record.amount());
            }
        }
        return released.compareTo(placed) >= 0;
    }

    /** Has an overdraft fee already been assessed for this account and day? */
    public boolean hasOverdraftFeeFor(String accountId, int day) {
        return store.feeAssessments().stream()
                .anyMatch(f -> f.accountId().equals(accountId) && f.forDay() == day);
    }

    public boolean isReversed(String eventId) {
        return store.postings().stream()
                .anyMatch(p -> p.kind() == EntryKind.REVERSAL
                        && ("reverses:" + eventId).equals(p.reference()));
    }

    /**
     * An immutable, chainable filter over the posting stream.
     *
     * <p>Filters, not mutations: every {@code asOf}/{@code upToSeq}/... returns a
     * new query. Tests use these to ask historical questions -- "what was day 2's
     * closing balance as the ledger stood at the end of day 5, ignoring fees?" --
     * without the journal needing to have stored that answer.
     */
    public final class BalanceQuery {

        private final String accountId;
        private final int asOfValueDate;
        private final long uptoSeq;
        private final int uptoPresentedDay;
        private final Set<EntryKind> excluded;

        private BalanceQuery(String accountId, int asOfValueDate, long uptoSeq,
                             int uptoPresentedDay, Set<EntryKind> excluded) {
            this.accountId = accountId;
            this.asOfValueDate = asOfValueDate;
            this.uptoSeq = uptoSeq;
            this.uptoPresentedDay = uptoPresentedDay;
            this.excluded = excluded;
        }

        /** Only postings with value_date on or before {@code day}. */
        public BalanceQuery asOf(int day) {
            return new BalanceQuery(accountId, day, uptoSeq, uptoPresentedDay, excluded);
        }

        /** Only postings appended at or before {@code seq} (a point in history). */
        public BalanceQuery upToSeq(long seq) {
            return new BalanceQuery(accountId, asOfValueDate, seq, uptoPresentedDay, excluded);
        }

        /** Only postings appended on or before {@code day} (knowledge cut-off). */
        public BalanceQuery presentedUpTo(int day) {
            return new BalanceQuery(accountId, asOfValueDate, uptoSeq, day, excluded);
        }

        public BalanceQuery excluding(EntryKind... kinds) {
            Set<EntryKind> next = EnumSet.copyOf(excluded);
            next.addAll(List.of(kinds));
            return new BalanceQuery(accountId, asOfValueDate, uptoSeq, uptoPresentedDay, next);
        }

        public List<Posting> postings() {
            return store.postings().stream()
                    .filter(p -> p.accountId().equals(accountId))
                    .filter(p -> p.valueDate() <= asOfValueDate)
                    .filter(p -> p.seq() <= uptoSeq)
                    .filter(p -> p.presentedDay() <= uptoPresentedDay)
                    .filter(p -> !excluded.contains(p.kind()))
                    .toList();
        }

        public Money balance() {
            Currency currency = registry.currencyOf(accountId);
            Money total = Money.zero(currency);
            for (Posting posting : postings()) {
                total = total.plus(posting.amount());
            }
            return total;
        }
    }
}
