package com.paysecure.ledger.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * A currency and its own precision.
 *
 * <p>The brief says "AED is 2 decimal places, BHD is 3. Amounts stored and
 * rounded to their own precision." Encoding the exponent on the currency, and
 * routing every scale decision through {@link #exact} or {@link #round}, makes
 * that a property of the type rather than a rule people have to remember.
 */
public enum Currency {

    AED(2),
    BHD(3);

    /**
     * Pinned deliberately. See NUMBERS.md: no figure in the six-day window lands
     * on a half-quantum tie, so this run is rounding-mode independent -- but the
     * mode must still be chosen explicitly and not inherited from a default.
     */
    public static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private final int exponent;

    Currency(int exponent) {
        this.exponent = exponent;
    }

    public int exponent() {
        return exponent;
    }

    /** Smallest representable amount: 0.01 for AED, 0.001 for BHD. */
    public BigDecimal quantum() {
        return BigDecimal.ONE.movePointLeft(exponent);
    }

    public BigDecimal zero() {
        return BigDecimal.ZERO.setScale(exponent);
    }

    /**
     * Reduce an arbitrary-precision result to currency precision. Called only at
     * the points the rules actually call for rounding: daily interest accrual and
     * instalment allocation.
     */
    public BigDecimal round(BigDecimal value) {
        return value.setScale(exponent, ROUNDING);
    }

    /**
     * Accept an amount only if it is already exact at this precision, and return
     * it in canonical scale. AED 1.005 is refused; AED 1.00 and AED 1.0 both come
     * back as 1.00 so that stored amounts compare equal by value and by scale.
     */
    public BigDecimal exact(BigDecimal value) {
        BigDecimal canonical = value.setScale(exponent, ROUNDING);
        if (canonical.compareTo(value) != 0) {
            throw new PrecisionException(
                    value.toPlainString() + " is not representable in " + name()
                            + " (" + exponent + " dp); nearest is " + canonical.toPlainString());
        }
        return canonical;
    }

    /** Exact integer minor-unit value (fils for BHD, halalas for AED). */
    public long minorUnits(BigDecimal amount) {
        return exact(amount).movePointRight(exponent).longValueExact();
    }

    public BigDecimal fromMinorUnits(long units) {
        return BigDecimal.valueOf(units).movePointLeft(exponent).setScale(exponent);
    }

    public String format(BigDecimal value) {
        return String.format("%,." + exponent + "f", round(value));
    }
}
