package com.paysecure.ledger.journal;

import com.paysecure.ledger.money.Money;

import java.util.List;

/**
 * What one account's day-close actually saw and did.
 *
 * <p>Recorded because the closing balance observed on the day is not always the
 * closing balance the ledger ends up with: backdated and late-arriving events
 * change earlier days after they have closed. Keeping both lets the report tell
 * the truth about the day as lived and the day as finally settled.
 */
public record DayClose(
        long seq,
        String accountId,
        int day,
        Money observedPreFeeBalance,
        Money observedClosingBalance,
        List<Integer> feeDaysBooked) {

    public DayClose {
        feeDaysBooked = List.copyOf(feeDaysBooked);
    }
}
