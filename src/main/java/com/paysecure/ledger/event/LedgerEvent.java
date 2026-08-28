package com.paysecure.ledger.event;

import com.paysecure.ledger.money.Money;

/**
 * One inbound event.
 *
 * <p>Two independent date axes, both of which the brief supplies for every event
 * and which this model refuses to conflate:
 *
 * <ul>
 *   <li>{@code presentedDay} -- the day the event reaches the core. E7 is
 *       presented on day 5.
 *   <li>{@code valueDate} -- the day the money is effective for balance
 *       purposes. E7's value date is day 2.
 * </ul>
 *
 * @param instalments how many postings the amount is split across (E10 is 3)
 */
public record LedgerEvent(
        String id,
        int presentedDay,
        EventType type,
        String accountId,
        Money amount,
        int valueDate,
        String authorizationId,
        String reversesEventId,
        int instalments,
        String note) {

    public LedgerEvent {
        if (instalments < 1) {
            throw new IllegalArgumentException("instalments must be >= 1");
        }
    }

    public boolean isBackdated() {
        return valueDate < presentedDay;
    }

    public boolean isForwardDated() {
        return valueDate > presentedDay;
    }
}
