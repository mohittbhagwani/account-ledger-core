package com.paysecure.ledger.journal;

import com.paysecure.ledger.money.Money;

/**
 * One money movement. Immutable by construction: a record with only final
 * components, holding a Money that is itself immutable. There is no setter to
 * call and no field to reach, which is how "no event record is ever mutated"
 * stops being a policy and becomes a fact about the type.
 *
 * @param seq          monotonic journal sequence, the only ordering that exists
 * @param eventId      the event that caused this posting (or a synthetic id for
 *                     fees and interest, which the core originates itself)
 * @param amount       signed: credits positive, debits and fees negative
 * @param presentedDay the day this posting was appended to the journal
 * @param valueDate    the day it is effective for balance purposes
 * @param reference    authorization id, reversed posting seq, instalment tag
 */
public record Posting(
        long seq,
        String eventId,
        String accountId,
        EntryKind kind,
        Money amount,
        int presentedDay,
        int valueDate,
        String reference,
        String memo) {

    public boolean isBackdated() {
        return valueDate < presentedDay;
    }
}
