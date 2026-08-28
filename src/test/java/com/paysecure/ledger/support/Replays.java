package com.paysecure.ledger.support;

import com.paysecure.ledger.account.AccountRegistry;
import com.paysecure.ledger.account.StandardAccounts;
import com.paysecure.ledger.config.LedgerProperties;
import com.paysecure.ledger.engine.InterestAccountant;
import com.paysecure.ledger.engine.OverdraftFeeAssessor;
import com.paysecure.ledger.engine.ReplayEngine;
import com.paysecure.ledger.engine.ReplayResult;
import com.paysecure.ledger.event.EventStream;
import com.paysecure.ledger.event.LedgerEvent;
import com.paysecure.ledger.journal.FeeAssessment;
import com.paysecure.ledger.journal.Journal;
import com.paysecure.ledger.money.Currency;
import com.paysecure.ledger.money.Money;
import com.paysecure.ledger.report.LedgerReport;
import com.paysecure.ledger.report.ReportBuilder;

import java.util.List;

/**
 * Wires the core by hand.
 *
 * <p>Deliberately without a Spring context: the domain has no framework
 * dependency beyond two stereotype annotations, and the tests prove it by
 * constructing everything directly. SpringWiringTest is the one place that boots
 * a context, and its job is only to check that the wiring and the property
 * binding agree with these hand-built defaults.
 */
public final class Replays {

    public static final Currency AED = Currency.AED;
    public static final Currency BHD = Currency.BHD;
    public static final String ACC_001 = StandardAccounts.ACC_001;
    public static final String ACC_002 = StandardAccounts.ACC_002;

    private Replays() {
    }

    public static ReplayResult canonical() {
        return with(LedgerProperties.defaults());
    }

    public static ReplayResult with(LedgerProperties properties) {
        return with(properties, StandardAccounts.registry(), EventStream.canonical());
    }

    public static ReplayResult with(LedgerProperties properties, AccountRegistry registry,
                                    List<LedgerEvent> events) {
        ReplayEngine engine = new ReplayEngine(
                properties,
                new OverdraftFeeAssessor(properties),
                new InterestAccountant(properties));
        return engine.replay(registry, events);
    }

    public static LedgerReport report(ReplayResult result, LedgerProperties properties) {
        return new ReportBuilder(properties).build(result);
    }

    public static LedgerReport canonicalReport() {
        LedgerProperties properties = LedgerProperties.defaults();
        return report(with(properties), properties);
    }

    public static Money aed(String amount) {
        return Money.of(AED, amount);
    }

    public static Money bhd(String amount) {
        return Money.of(BHD, amount);
    }

    /** The fee assessment for one account and day, or null if none exists. */
    public static FeeAssessment feeFor(Journal journal, String accountId, int day) {
        return journal.feeAssessments().stream()
                .filter(f -> f.accountId().equals(accountId) && f.forDay() == day)
                .findFirst()
                .orElse(null);
    }

    public static List<Integer> feeDays(Journal journal, String accountId) {
        return journal.feeAssessments().stream()
                .filter(f -> f.accountId().equals(accountId))
                .map(FeeAssessment::forDay)
                .sorted()
                .toList();
    }

    /** Total capitalised interest for an account. */
    public static Money capitalised(Journal journal, String accountId) {
        return journal.capitalisations().stream()
                .filter(c -> c.accountId().equals(accountId))
                .findFirst()
                .orElseThrow()
                .total();
    }
}
