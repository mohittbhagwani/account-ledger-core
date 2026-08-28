package com.paysecure.ledger.journal;

public enum Disposition {
    /** Postings were created as instructed. */
    APPLIED,
    /** An authorization passed the available-balance test; a hold was placed. */
    APPROVED,
    /** An authorization failed the available-balance test; no hold was placed. */
    DECLINED,
    /** The event was refused as invalid; no postings and no holds were created. */
    REJECTED
}
