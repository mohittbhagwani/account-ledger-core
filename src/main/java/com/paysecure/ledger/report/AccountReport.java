package com.paysecure.ledger.report;

import com.paysecure.ledger.account.Account;
import com.paysecure.ledger.journal.Capitalisation;
import com.paysecure.ledger.money.Money;

import java.util.List;

public record AccountReport(
        Account account,
        List<DayRow> days,
        Capitalisation capitalisation,
        Money finalBalance,
        Money totalFees) {

    public AccountReport {
        days = List.copyOf(days);
    }
}
