package com.paysecure.ledger.event;

import com.paysecure.ledger.account.StandardAccounts;
import com.paysecure.ledger.money.Currency;
import com.paysecure.ledger.money.Money;

import java.util.List;

/**
 * The canonical event stream from the brief, in the brief's order.
 *
 * <p>The order matters and is not sorted. E9 is presented on day 6 and E10 on
 * day 5, so the stream hands us a day-5 event <em>after</em> a day-6 event. That
 * inversion is not a typo to tidy up -- it is the late-arrival case, and the
 * engine handles it as such. See AMBIGUITIES.md A3.
 */
public final class EventStream {

    private EventStream() {
    }

    private static Money aed(String amount) {
        return Money.of(Currency.AED, amount);
    }

    public static List<LedgerEvent> canonical() {
        String a1 = StandardAccounts.ACC_001;
        String a2 = StandardAccounts.ACC_002;
        return List.of(
                new LedgerEvent("E1", 1, EventType.CREDIT, a1, aed("1200.00"), 1,
                        null, null, 1, ""),
                new LedgerEvent("E2", 1, EventType.DEBIT, a1, aed("950.00"), 1,
                        null, null, 1, ""),
                new LedgerEvent("E3", 2, EventType.AUTHORIZATION, a1, aed("200.00"), 2,
                        "Auth-A", null, 1, ""),
                new LedgerEvent("E4", 3, EventType.CREDIT, a1, aed("400.00"), 3,
                        null, null, 1, ""),
                new LedgerEvent("E5", 4, EventType.SETTLEMENT, a1, aed("185.00"), 4,
                        "Auth-A", null, 1, ""),
                new LedgerEvent("E6", 4, EventType.SETTLEMENT, a1, aed("180.00"), 4,
                        "Auth-Z", null, 1,
                        "Auth-Z has no preceding authorization event"),
                new LedgerEvent("E7", 5, EventType.DEBIT, a1, aed("620.00"), 2,
                        null, null, 1, "backdated to day 2"),
                new LedgerEvent("E8", 5, EventType.AUTHORIZATION, a1, aed("90.00"), 5,
                        "Auth-B", null, 1, "never settled inside the window"),
                new LedgerEvent("E9", 6, EventType.REVERSAL, a1, null, 2,
                        null, "E7", 1, "reverses E7"),
                new LedgerEvent("E10", 5, EventType.CREDIT, a2, Money.of(Currency.BHD, "10.000"), 5,
                        null, null, 3,
                        "brief says \"posted as three equal instalments\""));
    }
}
