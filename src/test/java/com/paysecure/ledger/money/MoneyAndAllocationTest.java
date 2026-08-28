package com.paysecure.ledger.money;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyAndAllocationTest {

    @Test
    @DisplayName("each currency stores amounts at its own precision")
    void precisionIsPerCurrency() {
        assertThat(Currency.AED.exponent()).isEqualTo(2);
        assertThat(Currency.BHD.exponent()).isEqualTo(3);
        assertThat(Money.of(Currency.AED, "1.5").amount()).isEqualByComparingTo("1.50");
        assertThat(Money.of(Currency.AED, "1.5").amount().scale()).isEqualTo(2);
        assertThat(Money.of(Currency.BHD, "1.5").amount().scale()).isEqualTo(3);
    }

    @Test
    @DisplayName("an amount finer than the currency's precision is refused, not rounded")
    void inexactAmountsAreRefused() {
        assertThatThrownBy(() -> Money.of(Currency.AED, "1.005"))
                .isInstanceOf(PrecisionException.class)
                .hasMessageContaining("not representable in AED");
        assertThatThrownBy(() -> Money.of(Currency.BHD, "1.0005"))
                .isInstanceOf(PrecisionException.class)
                .hasMessageContaining("not representable in BHD");
        // The point of refusing: rounding here would silently lose a fils, and the
        // ledger's sum-of-postings invariant would still "hold" over wrong numbers.
    }

    @Test
    @DisplayName("mixing currencies without an FX rate is impossible, not merely discouraged")
    void currenciesDoNotMix() {
        assertThatThrownBy(() ->
                Money.of(Currency.AED, "1.00").plus(Money.of(Currency.BHD, "1.000")))
                .isInstanceOf(CurrencyMismatchException.class);
    }

    @Test
    @DisplayName("BHD 10.000 cannot be divided into three equal parts at 3 dp")
    void tenBhdIsIndivisibleByThree() {
        // The arithmetic fact underneath acceptance criterion 7: 10.000 BHD is
        // 10000 fils, and 10000 is not divisible by 3.
        assertThat(Currency.BHD.minorUnits(new BigDecimal("10.000")) % 3).isEqualTo(1L);
    }

    @Test
    @DisplayName("largest-remainder allocation preserves the total exactly")
    void allocationPreservesTheTotal() {
        List<Money> parts = Allocator.allocate(Money.of(Currency.BHD, "10.000"), 3,
                ResidualPolicy.EARLIEST);
        assertThat(parts).extracting(Money::formatted).containsExactly("3.334", "3.333", "3.333");
        assertThat(parts.stream().reduce(Money.zero(Currency.BHD), Money::plus))
                .isEqualByComparingTo(Money.of(Currency.BHD, "10.000"));
    }

    @Test
    @DisplayName("the residual policy moves which part is larger, never the total")
    void residualPolicyDoesNotChangeTheTotal() {
        Money total = Money.of(Currency.BHD, "10.000");
        List<Money> earliest = Allocator.allocate(total, 3, ResidualPolicy.EARLIEST);
        List<Money> latest = Allocator.allocate(total, 3, ResidualPolicy.LATEST);
        assertThat(latest).extracting(Money::formatted).containsExactly("3.333", "3.333", "3.334");
        assertThat(earliest.stream().reduce(Money.zero(Currency.BHD), Money::plus))
                .isEqualByComparingTo(
                        latest.stream().reduce(Money.zero(Currency.BHD), Money::plus));
    }

    @Test
    @DisplayName("allocation preserves the total for every part count and both currencies")
    void allocationIsValuePreservingGenerally() {
        for (Currency currency : Currency.values()) {
            for (String amount : List.of("0", "0.001", "10", "10.007", "999.999", "1234.56")) {
                BigDecimal value;
                try {
                    value = currency.exact(new BigDecimal(amount));
                } catch (PrecisionException notRepresentable) {
                    continue;
                }
                Money total = Money.of(currency, value);
                for (int parts = 1; parts <= 7; parts++) {
                    for (ResidualPolicy policy : ResidualPolicy.values()) {
                        List<Money> split = Allocator.allocate(total, parts, policy);
                        assertThat(split).hasSize(parts);
                        assertThat(split.stream().reduce(Money.zero(currency), Money::plus))
                                .as("%s split %d ways (%s)", total, parts, policy)
                                .isEqualByComparingTo(total);
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("negative totals split without creating value")
    void negativeTotalsSplitCleanly() {
        List<Money> parts = Allocator.allocate(Money.of(Currency.AED, "-10.00"), 3,
                ResidualPolicy.EARLIEST);
        assertThat(parts).extracting(Money::formatted).containsExactly("-3.34", "-3.33", "-3.33");
        assertThat(parts.stream().reduce(Money.zero(Currency.AED), Money::plus))
                .isEqualByComparingTo(Money.of(Currency.AED, "-10.00"));
    }

    @Test
    @DisplayName("rounding happens only where it is asked for, and half-up")
    void roundingIsExplicitAndHalfUp() {
        // 415.00 * 0.0004 = 0.1660 exactly, which rounds up to 0.17.
        Money basis = Money.of(Currency.AED, "415.00");
        assertThat(basis.timesExact(new BigDecimal("0.0004"))).isEqualByComparingTo("0.1660");
        assertThat(basis.timesRounded(new BigDecimal("0.0004")).formatted()).isEqualTo("0.17");

        // The tie that would expose the rounding mode. It does not occur in the
        // six-day window at 0.04%/day; it does occur at 0.02%/day. See NUMBERS.md.
        Money tie = Money.of(Currency.AED, "225.00");
        assertThat(tie.timesExact(new BigDecimal("0.0002"))).isEqualByComparingTo("0.045");
        assertThat(tie.timesRounded(new BigDecimal("0.0002")).formatted()).isEqualTo("0.05");
    }
}
