package com.paysecure.ledger.report;

import com.paysecure.ledger.config.LedgerProperties;
import com.paysecure.ledger.engine.ReplayResult;

import java.util.List;

public record LedgerReport(
        LedgerProperties properties,
        ReplayResult replay,
        List<AccountReport> accounts) {

    public LedgerReport {
        accounts = List.copyOf(accounts);
    }

    public AccountReport forAccount(String accountId) {
        return accounts.stream()
                .filter(a -> a.account().id().equals(accountId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("no report for " + accountId));
    }
}
