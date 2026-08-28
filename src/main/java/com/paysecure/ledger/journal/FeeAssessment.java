package com.paysecure.ledger.journal;

import com.paysecure.ledger.money.Money;

/**
 * The audit record of one overdraft fee.
 *
 * <p>{@code forDay} and {@code assessedOnDay} differ whenever a backdated entry
 * pushed an earlier day's closing balance below zero after that day had already
 * closed. E7 produces three of these, all assessed on day 5, for days 2, 4 and 5.
 *
 * <p>{@code preFeeBalance} is the closing balance the assessor actually saw. For
 * day 2 that is AED -370.00, which is what acceptance criterion 1 asks about.
 */
public record FeeAssessment(
        long seq,
        String accountId,
        int forDay,
        int assessedOnDay,
        Money preFeeBalance,
        Money fee,
        long postingSeq) {

    public boolean isRetroactive() {
        return assessedOnDay != forDay;
    }
}
