package com.paysecure.ledger.engine;

import com.paysecure.ledger.account.AccountRegistry;
import com.paysecure.ledger.event.LedgerEvent;
import com.paysecure.ledger.journal.Journal;

import java.util.List;

/** The journal and the stream that produced it. */
public record ReplayResult(AccountRegistry registry, List<LedgerEvent> events, Journal journal) {

    public ReplayResult {
        events = List.copyOf(events);
    }
}
