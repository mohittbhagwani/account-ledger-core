package com.paysecure.ledger.engine;

import com.paysecure.ledger.money.Currency;

/**
 * Thrown when an overdraft fee would have to be charged to an account in a
 * currency other than the fee's own, and no FX rate exists to convert it.
 *
 * <p>The brief fixes the overdraft fee at AED 25.00 while ACC-002 is a BHD
 * account, and supplies no rate. Rather than invent one, or book AED into a BHD
 * account, or quietly skip the fee, the core refuses. ACC-002 never goes negative
 * in the six-day window so this never fires -- but the gap is real and is
 * reported rather than papered over. See AMBIGUITIES.md A20.
 */
public class FeeCurrencyUnsupportedException extends RuntimeException {

    public FeeCurrencyUnsupportedException(String accountId, Currency accountCurrency,
                                           Currency feeCurrency, int day) {
        super("account " + accountId + " is denominated in " + accountCurrency
                + " but the overdraft fee is " + feeCurrency
                + "; no FX rate is defined, so the day-" + day
                + " overdraft fee cannot be assessed. Refusing rather than guessing a rate.");
    }
}
