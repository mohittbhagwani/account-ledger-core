package com.paysecure.ledger.money;

/**
 * Thrown when an amount is offered that cannot be stored at a currency's own
 * precision. We refuse rather than round: silently rounding an inbound amount is
 * how value goes missing without anybody noticing.
 */
public class PrecisionException extends RuntimeException {
    public PrecisionException(String message) {
        super(message);
    }
}
