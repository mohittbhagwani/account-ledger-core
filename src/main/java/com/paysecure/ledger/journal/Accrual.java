package com.paysecure.ledger.journal;

import com.paysecure.ledger.money.Money;

import java.math.BigDecimal;

/**
 * One day's interest accrual.
 *
 * @param basis       the closing ledger balance the accrual was computed on
 * @param exact       the unrounded product, kept so the report can show what was
 *                    rounded away and prove nothing was silently discarded
 * @param rounded     the accrual at currency precision -- this is what is summed
 * @param basisSource FINAL if recomputed from the settled ledger, OBSERVED if
 *                    snapshotted at that day's close
 */
public record Accrual(
        long seq,
        String accountId,
        int day,
        Money basis,
        BigDecimal exact,
        Money rounded,
        BasisSource basisSource) {

    public enum BasisSource {
        FINAL,
        OBSERVED
    }
}
