package com.paysecure.ledger.money;

/** Thrown when two amounts in different currencies are combined. */
public class CurrencyMismatchException extends RuntimeException {
    public CurrencyMismatchException(Currency left, Currency right) {
        super("cannot combine " + left + " and " + right + " without an FX rate");
    }
}
