package com.paysecure.ledger.money;

/**
 * Where the leftover minor units go when a total will not divide evenly.
 *
 * <p>Both policies preserve the total exactly; they differ only in which
 * instalment is a fils larger. EARLIEST is the default -- see NUMBERS.md.
 */
public enum ResidualPolicy {
    EARLIEST,
    LATEST
}
