package com.paysecure.ledger.journal;

import com.paysecure.ledger.money.Money;

import java.util.List;

/**
 * The single interest credit at the end of day 6.
 *
 * <p>{@code total} is defined as the sum of the rounded daily accruals, not as
 * the rounded sum of the exact ones. That is forced by the rule "the rounded
 * daily accruals must sum exactly to the capitalized total" -- see AMBIGUITIES.md
 * A13 and REJECTED.md criterion 8, where the two definitions differ by AED 0.01.
 */
public record Capitalisation(
        long seq,
        String accountId,
        int day,
        List<Accrual> accruals,
        Money total,
        Money sumOfRounded,
        Money roundedSumOfExact,
        long postingSeq) {

    public Capitalisation {
        accruals = List.copyOf(accruals);
    }

    /** The identity the brief makes non-negotiable. */
    public boolean reconciles() {
        return total.compareTo(sumOfRounded) == 0;
    }

    /** True when the two candidate definitions of the total disagree. */
    public boolean definitionsDiverge() {
        return sumOfRounded.compareTo(roundedSumOfExact) != 0;
    }
}
