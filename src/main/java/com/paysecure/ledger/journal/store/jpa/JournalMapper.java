package com.paysecure.ledger.journal.store.jpa;

import com.paysecure.ledger.journal.Accrual;
import com.paysecure.ledger.journal.Capitalisation;
import com.paysecure.ledger.journal.DayClose;
import com.paysecure.ledger.journal.Decision;
import com.paysecure.ledger.journal.Disposition;
import com.paysecure.ledger.journal.EntryKind;
import com.paysecure.ledger.journal.FeeAssessment;
import com.paysecure.ledger.journal.HoldAction;
import com.paysecure.ledger.journal.HoldRecord;
import com.paysecure.ledger.journal.Posting;
import com.paysecure.ledger.money.Currency;
import com.paysecure.ledger.money.Money;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Records to rows and back.
 *
 * <p>This class is the price of the H2 variant, and it is worth reading as such.
 * On {@code main} there is no mapper: the thing that is stored is the thing the
 * domain uses. Here every read has to reconstruct invariants the type system used
 * to hold for free -- reattach a currency to an amount, restore canonical scale,
 * parse a list back out of a string, look up referenced records by sequence
 * number. Each of those is a place a bug can live that cannot exist on
 * {@code main}.
 */
final class JournalMapper {

    private JournalMapper() {
    }

    // ------------------------------------------------------------------ money

    /**
     * Rebuild a Money from a DECIMAL column and a currency code.
     *
     * <p>DECIMAL(19,3) returns AED values at scale 3 -- {@code 250.000} for what
     * was stored as {@code 250.00} -- so {@code Currency.exact} is used to restore
     * the currency's own scale. It also refuses anything that is not exactly
     * representable, which turns a corrupted row into an exception rather than a
     * quietly wrong balance.
     */
    static Money money(BigDecimal amount, String currencyCode) {
        Currency currency = Currency.valueOf(currencyCode);
        return Money.of(currency, currency.exact(amount.stripTrailingZeros()));
    }

    static String joinLongs(List<Long> values) {
        return values.isEmpty() ? "" : values.stream().map(String::valueOf)
                .reduce((a, b) -> a + "," + b).orElse("");
    }

    static List<Long> splitLongs(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(",")).map(String::trim).map(Long::valueOf).toList();
    }

    static String joinInts(List<Integer> values) {
        return values.isEmpty() ? "" : values.stream().map(String::valueOf)
                .reduce((a, b) -> a + "," + b).orElse("");
    }

    static List<Integer> splitInts(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(",")).map(String::trim).map(Integer::valueOf).toList();
    }

    // --------------------------------------------------------------- postings

    static PostingEntity toEntity(Posting p) {
        return new PostingEntity(p.seq(), p.eventId(), p.accountId(), p.kind().name(),
                p.amount().amount(), p.amount().currency().name(), p.presentedDay(),
                p.valueDate(), p.reference(), p.memo());
    }

    static Posting toRecord(PostingEntity e) {
        return new Posting(e.getSeq(), e.getEventId(), e.getAccountId(),
                EntryKind.valueOf(e.getKind()), money(e.getAmount(), e.getCurrency()),
                e.getPresentedDay(), e.getValueDate(), e.getReference(), e.getMemo());
    }

    // ------------------------------------------------------------------ holds

    static HoldEntity toEntity(HoldRecord h) {
        return new HoldEntity(h.seq(), h.eventId(), h.accountId(), h.authorizationId(),
                h.action().name(), h.amount().amount(), h.amount().currency().name(),
                h.presentedDay(), h.valueDate(), h.memo());
    }

    static HoldRecord toRecord(HoldEntity e) {
        return new HoldRecord(e.getSeq(), e.getEventId(), e.getAccountId(),
                e.getAuthorizationId(), HoldAction.valueOf(e.getAction()),
                money(e.getAmount(), e.getCurrency()), e.getPresentedDay(), e.getValueDate(),
                e.getMemo());
    }

    // -------------------------------------------------------------- decisions

    static DecisionEntity toEntity(Decision d) {
        return new DecisionEntity(d.seq(), d.streamIndex(), d.eventId(), d.description(),
                d.accountId(), d.presentedDay(), d.disposition().name(), d.reasonCode(),
                d.detail(), joinLongs(d.postingSeqs()), joinLongs(d.holdSeqs()));
    }

    static Decision toRecord(DecisionEntity e) {
        return new Decision(e.getSeq(), e.getStreamIndex(), e.getEventId(), e.getDescription(),
                e.getAccountId(), e.getPresentedDay(), Disposition.valueOf(e.getDisposition()),
                e.getReasonCode(), e.getDetail(), splitLongs(e.getPostingSeqs()),
                splitLongs(e.getHoldSeqs()));
    }

    // --------------------------------------------------------- fee assessments

    static FeeAssessmentEntity toEntity(FeeAssessment f) {
        return new FeeAssessmentEntity(f.seq(), f.accountId(), f.forDay(), f.assessedOnDay(),
                f.preFeeBalance().amount(), f.fee().amount(), f.fee().currency().name(),
                f.postingSeq());
    }

    static FeeAssessment toRecord(FeeAssessmentEntity e) {
        return new FeeAssessment(e.getSeq(), e.getAccountId(), e.getForDay(),
                e.getAssessedOnDay(), money(e.getPreFeeBalance(), e.getCurrency()),
                money(e.getFee(), e.getCurrency()), e.getPostingSeq());
    }

    // --------------------------------------------------------------- accruals

    static AccrualEntity toEntity(Accrual a) {
        // exact is stored as text; see AccrualEntity for why.
        return new AccrualEntity(a.seq(), a.accountId(), a.day(), a.basis().amount(),
                a.exact().toPlainString(), a.rounded().amount(),
                a.rounded().currency().name(), a.basisSource().name());
    }

    static Accrual toRecord(AccrualEntity e) {
        return new Accrual(e.getSeq(), e.getAccountId(), e.getDay(),
                money(e.getBasis(), e.getCurrency()), new BigDecimal(e.getExactAccrual()),
                money(e.getRounded(), e.getCurrency()),
                Accrual.BasisSource.valueOf(e.getBasisSource()));
    }

    // --------------------------------------------------------- capitalisations

    static CapitalisationEntity toEntity(Capitalisation c) {
        return new CapitalisationEntity(c.seq(), c.accountId(), c.day(),
                joinLongs(c.accruals().stream().map(Accrual::seq).toList()),
                c.total().amount(), c.sumOfRounded().amount(), c.roundedSumOfExact().amount(),
                c.total().currency().name(), c.postingSeq());
    }

    /**
     * Rehydrating the accrual list is a join, so the caller has to supply the
     * accruals it might reference. On the heap this relationship cannot be broken;
     * here it is a lookup that can come back short.
     */
    static Capitalisation toRecord(CapitalisationEntity e, Map<Long, Accrual> accrualsBySeq) {
        List<Accrual> accruals = splitLongs(e.getAccrualSeqs()).stream()
                .map(seq -> {
                    Accrual accrual = accrualsBySeq.get(seq);
                    if (accrual == null) {
                        throw new IllegalStateException(
                                "capitalisation #" + e.getSeq() + " references accrual #" + seq
                                        + ", which is not in the journal");
                    }
                    return accrual;
                })
                .toList();
        return new Capitalisation(e.getSeq(), e.getAccountId(), e.getDay(), accruals,
                money(e.getTotal(), e.getCurrency()), money(e.getSumOfRounded(), e.getCurrency()),
                money(e.getRoundedSumOfExact(), e.getCurrency()), e.getPostingSeq());
    }

    // ------------------------------------------------------------- day closes

    static DayCloseEntity toEntity(DayClose c) {
        return new DayCloseEntity(c.seq(), c.accountId(), c.day(),
                c.observedPreFeeBalance().amount(), c.observedClosingBalance().amount(),
                c.observedClosingBalance().currency().name(), joinInts(c.feeDaysBooked()));
    }

    static DayClose toRecord(DayCloseEntity e) {
        return new DayClose(e.getSeq(), e.getAccountId(), e.getDay(),
                money(e.getObservedPreFeeBalance(), e.getCurrency()),
                money(e.getObservedClosingBalance(), e.getCurrency()),
                splitInts(e.getFeeDaysBooked()));
    }
}
