package com.paysecure.ledger.config;

import com.paysecure.ledger.money.Currency;
import com.paysecure.ledger.money.Money;
import com.paysecure.ledger.money.ResidualPolicy;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

/**
 * Every tunable constant in the core, bound from application.yml.
 *
 * <p>Two of these are not really constants but resolutions of genuine ambiguities
 * in the brief, exposed as switches so the alternative reading can be tested
 * rather than argued about:
 *
 * <ul>
 *   <li>{@code retroFeeAssessment} -- when a backdated entry pushes an already
 *       closed day below zero, is that day assessed a fee? Default true.
 *   <li>{@code retroInterestRecompute} -- is an earlier day's accrual recomputed
 *       when a backdated entry changes that day's closing balance? Default true.
 * </ul>
 *
 * AmbiguityResolutionTest pins the numbers produced by every combination, so
 * AMBIGUITIES.md quotes machine-checked figures rather than prose.
 */
@ConfigurationProperties(prefix = "ledger")
public record LedgerProperties(
        BigDecimal overdraftFee,
        Currency overdraftFeeCurrency,
        BigDecimal dailyInterestRate,
        int firstDay,
        int lastDay,
        int capitalisationDay,
        boolean retroFeeAssessment,
        boolean retroInterestRecompute,
        boolean settlementReleasesFullHold,
        ResidualPolicy instalmentResidual) {

    /**
     * Mirrors application.yml. SpringWiringTest asserts the bound instance equals
     * this, so the yml and the documented defaults cannot drift apart.
     */
    public static LedgerProperties defaults() {
        return new LedgerProperties(
                new BigDecimal("25.00"),
                Currency.AED,
                new BigDecimal("0.0004"),
                1,
                6,
                6,
                true,
                true,
                true,
                ResidualPolicy.EARLIEST);
    }

    public Money overdraftFeeAmount() {
        return Money.of(overdraftFeeCurrency, overdraftFee);
    }

    public LedgerProperties withRetroFeeAssessment(boolean value) {
        return new LedgerProperties(overdraftFee, overdraftFeeCurrency, dailyInterestRate,
                firstDay, lastDay, capitalisationDay, value, retroInterestRecompute,
                settlementReleasesFullHold, instalmentResidual);
    }

    public LedgerProperties withRetroInterestRecompute(boolean value) {
        return new LedgerProperties(overdraftFee, overdraftFeeCurrency, dailyInterestRate,
                firstDay, lastDay, capitalisationDay, retroFeeAssessment, value,
                settlementReleasesFullHold, instalmentResidual);
    }

    public LedgerProperties withOverdraftFee(String value) {
        return new LedgerProperties(new BigDecimal(value), overdraftFeeCurrency, dailyInterestRate,
                firstDay, lastDay, capitalisationDay, retroFeeAssessment, retroInterestRecompute,
                settlementReleasesFullHold, instalmentResidual);
    }

    public LedgerProperties withDailyInterestRate(String value) {
        return new LedgerProperties(overdraftFee, overdraftFeeCurrency, new BigDecimal(value),
                firstDay, lastDay, capitalisationDay, retroFeeAssessment, retroInterestRecompute,
                settlementReleasesFullHold, instalmentResidual);
    }

    public LedgerProperties withSettlementReleasesFullHold(boolean value) {
        return new LedgerProperties(overdraftFee, overdraftFeeCurrency, dailyInterestRate,
                firstDay, lastDay, capitalisationDay, retroFeeAssessment, retroInterestRecompute,
                value, instalmentResidual);
    }
}
