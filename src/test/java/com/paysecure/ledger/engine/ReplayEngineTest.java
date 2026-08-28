package com.paysecure.ledger.engine;

import com.paysecure.ledger.account.Account;
import com.paysecure.ledger.account.AccountRegistry;
import com.paysecure.ledger.config.LedgerProperties;
import com.paysecure.ledger.event.EventStream;
import com.paysecure.ledger.event.EventType;
import com.paysecure.ledger.event.LedgerEvent;
import com.paysecure.ledger.journal.Journal;
import com.paysecure.ledger.money.Currency;
import com.paysecure.ledger.money.Money;
import com.paysecure.ledger.report.AccountReport;
import com.paysecure.ledger.report.DayRow;
import com.paysecure.ledger.report.LedgerReport;
import com.paysecure.ledger.support.Replays;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.paysecure.ledger.support.Replays.ACC_001;
import static com.paysecure.ledger.support.Replays.ACC_002;
import static com.paysecure.ledger.support.Replays.aed;
import static com.paysecure.ledger.support.Replays.bhd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The full six-day golden numbers, plus the engine's edge behaviours. */
class ReplayEngineTest {

    private static LedgerReport report;
    private static Journal journal;

    @BeforeAll
    static void replayOnce() {
        report = Replays.canonicalReport();
        journal = report.replay().journal();
    }

    @Test
    @DisplayName("ACC-001 closing ledger balance, day by day, final ledger state")
    void acc001ClosingBalances() {
        assertThat(closings(ACC_001))
                .containsExactly("250.00", "225.00", "625.00", "415.00", "390.00", "390.93");
    }

    @Test
    @DisplayName("ACC-002 closing ledger balance, day by day, final ledger state")
    void acc002ClosingBalances() {
        assertThat(closings(ACC_002))
                .containsExactly("0.000", "0.000", "0.000", "0.000", "10.000", "10.008");
    }

    @Test
    @DisplayName("ACC-001 fees: 25.00 value dated on days 2, 4 and 5, all assessed on day 5")
    void acc001Fees() {
        AccountReport account = report.forAccount(ACC_001);
        assertThat(account.days()).filteredOn(d -> !d.feesValuedThisDay().isEmpty())
                .extracting(DayRow::day).containsExactly(2, 4, 5);
        account.days().stream()
                .filter(d -> !d.feesValuedThisDay().isEmpty())
                .forEach(d -> {
                    assertThat(d.feesTotal()).isEqualByComparingTo(aed("25.00"));
                    assertThat(d.feesValuedThisDay().get(0).assessedOnDay()).isEqualTo(5);
                });
        assertThat(account.totalFees()).isEqualByComparingTo(aed("75.00"));
    }

    @Test
    @DisplayName("the day-2 fee is what leaves day 3 positive by only AED 5.00 before the credit")
    void feeCascadeIsRealButDoesNotChain() {
        // The sweep runs ascending to a fixpoint because a day-2 fee lowers day 3.
        // Here day 3 survives: -370.00 - 25.00 + 400.00 = +5.00. A fee above
        // AED 30.00 would have flipped day 3 negative and produced a fourth fee.
        Money day3PreFee = report.forAccount(ACC_001).days().get(2).closingBeforeOwnFee();
        assertThat(day3PreFee).isEqualByComparingTo(aed("625.00"));

        Money day3AsSeenOnDay5 = journal.query(ACC_001).asOf(3).presentedUpTo(5).balance();
        assertThat(day3AsSeenOnDay5)
                .as("what the sweep saw for day 3 before the reversal arrived")
                .isEqualByComparingTo(aed("5.00"));
    }

    @Test
    @DisplayName("ACC-001 daily accruals sum to the capitalised AED 0.93")
    void acc001Accruals() {
        assertThat(accruals(ACC_001))
                .containsExactly("0.10", "0.09", "0.25", "0.17", "0.16", "0.16");
        assertThat(Replays.capitalised(journal, ACC_001)).isEqualByComparingTo(aed("0.93"));
    }

    @Test
    @DisplayName("ACC-002 daily accruals sum to the capitalised BHD 0.008")
    void acc002Accruals() {
        assertThat(accruals(ACC_002))
                .containsExactly("0.000", "0.000", "0.000", "0.000", "0.004", "0.004");
        assertThat(Replays.capitalised(journal, ACC_002)).isEqualByComparingTo(bhd("0.008"));
    }

    @Test
    @DisplayName("a zero balance is neither positive nor negative: no accrual and no fee")
    void zeroIsNeitherPositiveNorNegative() {
        // ACC-002 sits at exactly zero for days 1-4.
        AccountReport account = report.forAccount(ACC_002);
        for (int day = 1; day <= 4; day++) {
            DayRow row = account.days().get(day - 1);
            assertThat(row.closingBalance()).isEqualByComparingTo(bhd("0.000"));
            assertThat(row.feesValuedThisDay()).isEmpty();
            assertThat(row.accrual().rounded()).isEqualByComparingTo(bhd("0.000"));
        }
    }

    @Test
    @DisplayName("holds and available balance track the authorization's life")
    void holdsAndAvailable() {
        assertThat(journal.activeHolds(ACC_001, 1)).isEqualByComparingTo(aed("0.00"));
        assertThat(journal.activeHolds(ACC_001, 2)).isEqualByComparingTo(aed("200.00"));
        assertThat(journal.activeHolds(ACC_001, 3)).isEqualByComparingTo(aed("200.00"));
        assertThat(journal.activeHolds(ACC_001, 4)).isEqualByComparingTo(aed("0.00"));
        assertThat(journal.activeHolds(ACC_001, 5))
                .as("Auth-B was declined, so it holds nothing")
                .isEqualByComparingTo(aed("0.00"));
    }

    @Test
    @DisplayName("E10 arrives after day 6 events and is still credited to day 5")
    void lateArrivalIsDatedByTheEventNotByArrival() {
        // The stream hands us a day-5 event after a day-6 event. Sorting the stream
        // would have hidden this; we replay in the given order and treat E10 as a
        // late arrival, dated as the brief dates it.
        LedgerEvent e10 = EventStream.canonical().get(9);
        assertThat(e10.id()).isEqualTo("E10");
        assertThat(e10.presentedDay()).isEqualTo(5);

        assertThat(journal.postingsFor("E10")).allMatch(p -> p.valueDate() == 5);
        assertThat(journal.closingBalance(ACC_002, 5)).isEqualByComparingTo(bhd("10.000"));
        assertThat(journal.notes()).anyMatch(n -> n.contains("late arrival: E10"));

        // And the day-5 accrual still picks it up, because interest is derived from
        // the settled ledger rather than from what day 5 happened to see.
        assertThat(accruals(ACC_002).get(4)).isEqualTo("0.004");
    }

    @Test
    @DisplayName("a booked debit is not gated on available balance -- that is why fees exist")
    void bookedDebitsCanOverdraw() {
        assertThat(journal.decisionFor("E7").disposition())
                .isEqualTo(com.paysecure.ledger.journal.Disposition.APPLIED);
        assertThat(journal.query(ACC_001).asOf(5).presentedUpTo(5)
                .excluding(com.paysecure.ledger.journal.EntryKind.OVERDRAFT_FEE).balance())
                .isEqualByComparingTo(aed("-155.00"));
    }

    @Test
    @DisplayName("an authorization landing exactly on zero is approved")
    void exactlyZeroIsApproved() {
        // "remains at or above zero" -- the boundary is inclusive. Not exercised by
        // the canonical stream, so it is pinned here.
        AccountRegistry registry = new AccountRegistry(List.of(
                Account.of("ACC-EDGE", Currency.AED, "0.00")));
        List<LedgerEvent> events = List.of(
                new LedgerEvent("C1", 1, EventType.CREDIT, "ACC-EDGE", aed("100.00"), 1,
                        null, null, 1, ""),
                new LedgerEvent("A1", 1, EventType.AUTHORIZATION, "ACC-EDGE", aed("100.00"), 1,
                        "Auth-Edge", null, 1, ""));
        ReplayResult result = Replays.with(LedgerProperties.defaults(), registry, events);
        assertThat(result.journal().decisionFor("A1").disposition())
                .isEqualTo(com.paysecure.ledger.journal.Disposition.APPROVED);
        assertThat(result.journal().availableBalance("ACC-EDGE", 1))
                .isEqualByComparingTo(aed("0.00"));
    }

    @Test
    @DisplayName("a fee that cannot be denominated in the account's currency is refused loudly")
    void feeCurrencyMismatchIsRefused() {
        // The brief fixes the fee at AED 25.00 and gives ACC-002 a BHD balance, with
        // no FX rate anywhere. ACC-002 never goes negative in the six-day window so
        // the gap never bites -- but it is a real gap, and the core will not paper
        // over it by inventing a rate or by quietly skipping the fee.
        AccountRegistry registry = new AccountRegistry(List.of(
                Account.of("ACC-BHD", Currency.BHD, "0.000")));
        List<LedgerEvent> events = List.of(
                new LedgerEvent("D1", 1, EventType.DEBIT, "ACC-BHD", bhd("5.000"), 1,
                        null, null, 1, ""));
        assertThatThrownBy(() ->
                Replays.with(LedgerProperties.defaults(), registry, events))
                .isInstanceOf(FeeCurrencyUnsupportedException.class)
                .hasMessageContaining("no FX rate is defined");
    }

    @Test
    @DisplayName("a duplicate authorization id is rejected")
    void duplicateAuthorizationIsRejected() {
        AccountRegistry registry = new AccountRegistry(List.of(
                Account.of("ACC-DUP", Currency.AED, "0.00")));
        List<LedgerEvent> events = List.of(
                new LedgerEvent("C1", 1, EventType.CREDIT, "ACC-DUP", aed("500.00"), 1,
                        null, null, 1, ""),
                new LedgerEvent("A1", 1, EventType.AUTHORIZATION, "ACC-DUP", aed("100.00"), 1,
                        "Auth-Dup", null, 1, ""),
                new LedgerEvent("A2", 1, EventType.AUTHORIZATION, "ACC-DUP", aed("100.00"), 1,
                        "Auth-Dup", null, 1, ""));
        ReplayResult result = Replays.with(LedgerProperties.defaults(), registry, events);
        assertThat(result.journal().decisionFor("A2").reasonCode())
                .isEqualTo("DUPLICATE_AUTHORIZATION_ID");
        assertThat(result.journal().activeHolds("ACC-DUP", 1)).isEqualByComparingTo(aed("100.00"));
    }

    @Test
    @DisplayName("reversing an unknown event is rejected, and re-reversing is too")
    void reversalGuards() {
        AccountRegistry registry = new AccountRegistry(List.of(
                Account.of("ACC-REV", Currency.AED, "0.00")));
        List<LedgerEvent> events = List.of(
                new LedgerEvent("C1", 1, EventType.CREDIT, "ACC-REV", aed("100.00"), 1,
                        null, null, 1, ""),
                new LedgerEvent("R1", 1, EventType.REVERSAL, "ACC-REV", null, 1,
                        null, "NOPE", 1, ""),
                new LedgerEvent("R2", 1, EventType.REVERSAL, "ACC-REV", null, 1,
                        null, "C1", 1, ""),
                new LedgerEvent("R3", 1, EventType.REVERSAL, "ACC-REV", null, 1,
                        null, "C1", 1, ""));
        Journal j = Replays.with(LedgerProperties.defaults(), registry, events).journal();
        assertThat(j.decisionFor("R1").reasonCode()).isEqualTo("UNKNOWN_EVENT");
        assertThat(j.decisionFor("R2").reasonCode()).isEqualTo("OK");
        assertThat(j.decisionFor("R3").reasonCode()).isEqualTo("ALREADY_REVERSED");
        assertThat(j.closingBalance("ACC-REV", 1)).isEqualByComparingTo(aed("0.00"));
    }

    @Test
    @DisplayName("the report never disagrees with the journal")
    void reportIsPurelyDerived() {
        for (AccountReport account : report.accounts()) {
            for (DayRow row : account.days()) {
                assertThat(row.closingBalance()).isEqualByComparingTo(
                        journal.closingBalance(account.account().id(), row.day()));
            }
            Money sum = Money.zero(account.account().currency());
            for (var posting : journal.postings()) {
                if (posting.accountId().equals(account.account().id())) {
                    sum = sum.plus(posting.amount());
                }
            }
            assertThat(account.finalBalance()).isEqualByComparingTo(sum);
        }
    }

    private static List<String> closings(String accountId) {
        List<String> out = new ArrayList<>();
        for (DayRow row : report.forAccount(accountId).days()) {
            out.add(row.closingBalance().formatted());
        }
        return out;
    }

    private static List<String> accruals(String accountId) {
        List<String> out = new ArrayList<>();
        for (DayRow row : report.forAccount(accountId).days()) {
            out.add(row.accrual().rounded().formatted());
        }
        return out;
    }
}
