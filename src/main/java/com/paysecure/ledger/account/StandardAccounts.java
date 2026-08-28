package com.paysecure.ledger.account;

import com.paysecure.ledger.money.Currency;

import java.util.List;

/** The two accounts named in the brief. */
public final class StandardAccounts {

    public static final String ACC_001 = "ACC-001";
    public static final String ACC_002 = "ACC-002";

    private StandardAccounts() {
    }

    public static AccountRegistry registry() {
        return new AccountRegistry(List.of(
                Account.of(ACC_001, Currency.AED, "0.00"),
                Account.of(ACC_002, Currency.BHD, "0.000")));
    }
}
