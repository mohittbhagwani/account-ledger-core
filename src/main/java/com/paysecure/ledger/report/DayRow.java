package com.paysecure.ledger.report;

import com.paysecure.ledger.journal.Accrual;
import com.paysecure.ledger.journal.FeeAssessment;
import com.paysecure.ledger.money.Money;

import java.util.List;

/**
 * One day of one account, as the ledger finally stands.
 *
 * @param closingBalance     all postings with value_date on or before this day
 * @param closingBeforeOwnFee the same, less any overdraft fee value-dated this
 *                            day -- the figure the negativity test is taken on
 * @param feesValuedThisDay  fees whose value date is this day, whenever assessed
 */
public record DayRow(
        int day,
        Money closingBalance,
        Money closingBeforeOwnFee,
        List<FeeAssessment> feesValuedThisDay,
        Money activeHolds,
        Money availableBalance,
        Accrual accrual,
        List<String> authorizationStates,
        List<String> errors) {

    public DayRow {
        feesValuedThisDay = List.copyOf(feesValuedThisDay);
        authorizationStates = List.copyOf(authorizationStates);
        errors = List.copyOf(errors);
    }

    public Money feesTotal() {
        Money total = Money.zero(closingBalance.currency());
        for (FeeAssessment fee : feesValuedThisDay) {
            total = total.plus(fee.fee());
        }
        return total;
    }
}
