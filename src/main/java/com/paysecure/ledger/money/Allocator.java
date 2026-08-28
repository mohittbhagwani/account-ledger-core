package com.paysecure.ledger.money;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a total into parts at the currency's own precision.
 *
 * <p>Largest-remainder: each part is base or base+1 minor units, the residual
 * units are handed to one end of the list, and the parts sum to the total
 * exactly. Nothing is created and nothing is discarded.
 *
 * <p>This is the mechanism behind "BHD 10.000, posted as three equal
 * instalments". Three <em>equal</em> amounts do not exist at 3 dp, so the split
 * is 3.334 / 3.333 / 3.333. See REJECTED.md, criterion 7.
 */
public final class Allocator {

    private Allocator() {
    }

    public static List<Money> allocate(Money total, int parts, ResidualPolicy policy) {
        if (parts < 1) {
            throw new IllegalArgumentException("parts must be >= 1, got " + parts);
        }
        Currency currency = total.currency();
        long units = currency.minorUnits(total.amount());
        long sign = units < 0 ? -1 : 1;
        long magnitude = Math.abs(units);

        long base = magnitude / parts;
        long residual = magnitude % parts;

        List<Money> out = new ArrayList<>(parts);
        for (int i = 0; i < parts; i++) {
            boolean getsExtra = switch (policy) {
                case EARLIEST -> i < residual;
                case LATEST -> i >= parts - residual;
            };
            long size = base + (getsExtra ? 1 : 0);
            out.add(new Money(currency, currency.fromMinorUnits(sign * size)));
        }

        Money check = out.stream().reduce(Money.zero(currency), Money::plus);
        if (check.compareTo(total) != 0) {
            throw new IllegalStateException("allocation lost value: " + check + " != " + total);
        }
        return List.copyOf(out);
    }
}
