package com.paysecure.ledger.journal;

public enum EntryKind {
    OPENING,
    CREDIT,
    DEBIT,
    SETTLEMENT,
    REVERSAL,
    OVERDRAFT_FEE,
    INTEREST_CAPITALISATION
}
