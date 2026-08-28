package com.paysecure.ledger.journal;

import com.paysecure.ledger.money.Money;

/**
 * One step in an authorization's life.
 *
 * <p>Holds are modelled as an append-only stream of PLACE and RELEASE records
 * rather than as a mutable hold object with a status field. An authorization is
 * never "closed": a RELEASE record is appended and the active hold is derived by
 * folding the stream. That is what the append-only rule costs and what it buys --
 * the history of an authorization is reconstructable at any sequence number.
 */
public record HoldRecord(
        long seq,
        String eventId,
        String accountId,
        String authorizationId,
        HoldAction action,
        Money amount,
        int presentedDay,
        int valueDate,
        String memo) {
}
