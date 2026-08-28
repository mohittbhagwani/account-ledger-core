package com.paysecure.ledger.money;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * An amount in a currency, exact at that currency's precision, immutable.
 *
 * <p>Signed: a debit is a negative Money. Keeping the sign in the amount rather
 * than in a separate direction field means a balance is just a sum, and the
 * ledger invariant "balance equals the sum of its postings" needs no special
 * cases for entry type.
 */
public record Money(Currency currency, BigDecimal amount) implements Comparable<Money> {

    public Money {
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(amount, "amount");
        amount = currency.exact(amount);
    }

    public static Money of(Currency currency, String amount) {
        return new Money(currency, new BigDecimal(amount));
    }

    public static Money of(Currency currency, BigDecimal amount) {
        return new Money(currency, amount);
    }

    public static Money zero(Currency currency) {
        return new Money(currency, currency.zero());
    }

    public Money plus(Money other) {
        requireSameCurrency(other);
        return new Money(currency, amount.add(other.amount));
    }

    public Money minus(Money other) {
        requireSameCurrency(other);
        return new Money(currency, amount.subtract(other.amount));
    }

    public Money negate() {
        return new Money(currency, amount.negate());
    }

    public Money abs() {
        return new Money(currency, amount.abs());
    }

    /**
     * Multiply by a dimensionless rate and round to currency precision. This is an
     * explicit rounding point -- the only one interest accrual uses -- so that the
     * place where precision is lost is visible at the call site.
     */
    public Money timesRounded(BigDecimal rate) {
        return new Money(currency, currency.round(amount.multiply(rate)));
    }

    /** The unrounded product, for reporting the accrual before rounding. */
    public BigDecimal timesExact(BigDecimal rate) {
        return amount.multiply(rate);
    }

    public boolean isNegative() {
        return amount.signum() < 0;
    }

    public boolean isPositive() {
        return amount.signum() > 0;
    }

    public boolean isZero() {
        return amount.signum() == 0;
    }

    public boolean isAtOrAboveZero() {
        return amount.signum() >= 0;
    }

    @Override
    public int compareTo(Money other) {
        requireSameCurrency(other);
        return amount.compareTo(other.amount);
    }

    @Override
    public String toString() {
        return currency.name() + " " + currency.format(amount);
    }

    public String formatted() {
        return currency.format(amount);
    }

    private void requireSameCurrency(Money other) {
        if (currency != other.currency) {
            throw new CurrencyMismatchException(currency, other.currency);
        }
    }
}
