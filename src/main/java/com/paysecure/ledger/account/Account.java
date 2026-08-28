package com.paysecure.ledger.account;

import com.paysecure.ledger.money.Currency;
import com.paysecure.ledger.money.Money;

/**
 * An account and its opening balance.
 *
 * <p>The opening balance is booked as a real day-0 posting rather than held as a
 * separate field, so that "balance equals the sum of postings with value_date on
 * or before day D" holds with no special case for day 1.
 */
public record Account(String id, Currency currency, Money openingBalance) {

    public Account {
        if (openingBalance.currency() != currency) {
            throw new IllegalArgumentException(
                    "opening balance currency " + openingBalance.currency()
                            + " does not match account currency " + currency);
        }
    }

    public static Account of(String id, Currency currency, String openingBalance) {
        return new Account(id, currency, Money.of(currency, openingBalance));
    }
}
