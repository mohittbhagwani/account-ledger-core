package com.paysecure.ledger;

import com.paysecure.ledger.config.LedgerProperties;
import com.paysecure.ledger.engine.ReplayResult;
import com.paysecure.ledger.event.EventStream;
import com.paysecure.ledger.event.LedgerEvent;
import com.paysecure.ledger.journal.Capitalisation;
import com.paysecure.ledger.journal.Decision;
import com.paysecure.ledger.journal.Disposition;
import com.paysecure.ledger.journal.EntryKind;
import com.paysecure.ledger.journal.FeeAssessment;
import com.paysecure.ledger.journal.HoldAction;
import com.paysecure.ledger.journal.HoldRecord;
import com.paysecure.ledger.journal.Journal;
import com.paysecure.ledger.journal.Posting;
import com.paysecure.ledger.money.Currency;
import com.paysecure.ledger.money.Money;
import com.paysecure.ledger.support.Replays;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.paysecure.ledger.support.Replays.ACC_001;
import static com.paysecure.ledger.support.Replays.ACC_002;
import static com.paysecure.ledger.support.Replays.aed;
import static com.paysecure.ledger.support.Replays.bhd;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The eight acceptance criteria, one nested class each.
 *
 * <p>Four of the eight are wrong. Those are asserted <em>as refuted</em>: the test
 * states what the criterion claims, states what the ledger actually does, and
 * fails if the ledger ever starts agreeing with the criterion. Refusing a
 * criterion in prose alone is cheap; refusing it in an executable test means the
 * refusal keeps holding as the code changes.
 *
 * <p>Full reasoning in REJECTED.md.
 */
class AcceptanceCriteriaTest {

    private static ReplayResult replay;
    private static Journal journal;

    @BeforeAll
    static void replayOnce() {
        replay = Replays.canonical();
        journal = replay.journal();
    }

    // =====================================================================
    @Nested
    @DisplayName("Criterion 1 (ACCEPTED): day-2 closing balance at end of day 5, "
            + "before fees, is AED -370.00")
    class Criterion1 {

        @Test
        @DisplayName("the fee assessor saw exactly AED -370.00")
        void assessorSawMinus370() {
            FeeAssessment day2 = Replays.feeFor(journal, ACC_001, 2);
            assertThat(day2).isNotNull();
            assertThat(day2.preFeeBalance()).isEqualByComparingTo(aed("-370.00"));
            assertThat(day2.assessedOnDay())
                    .as("the day-2 overdraft was only discoverable once E7 arrived on day 5")
                    .isEqualTo(5);
        }

        @Test
        @DisplayName("recomputed independently from the raw posting stream")
        void recomputedFromPostings() {
            // 1200.00 - 950.00 - 620.00, being every non-fee posting value dated on
            // or before day 2 that had been presented by the end of day 5.
            Money balance = journal.query(ACC_001)
                    .asOf(2)
                    .presentedUpTo(5)
                    .excluding(EntryKind.OVERDRAFT_FEE)
                    .balance();
            assertThat(balance).isEqualByComparingTo(aed("-370.00"));
        }

        @Test
        @DisplayName("a backdated debit is what moved a closed day's balance")
        void e7IsBackdated() {
            Posting e7 = journal.postingsFor("E7").get(0);
            assertThat(e7.presentedDay()).isEqualTo(5);
            assertThat(e7.valueDate()).isEqualTo(2);
            assertThat(e7.isBackdated()).isTrue();
        }
    }

    // =====================================================================
    @Nested
    @DisplayName("Criterion 2 (REJECTED): 'E7 causes exactly one overdraft fee, on day 2'")
    class Criterion2 {

        @Test
        @DisplayName("E7 causes three fees -- days 2, 4 and 5 -- not one")
        void threeFeesNotOne() {
            assertThat(Replays.feeDays(journal, ACC_001))
                    .as("the criterion claims exactly one fee, on day 2")
                    .containsExactly(2, 4, 5)
                    .hasSize(3);

            Money total = aed("0.00");
            for (FeeAssessment fee : journal.feeAssessments()) {
                total = total.plus(fee.fee());
            }
            assertThat(total).isEqualByComparingTo(aed("75.00"));
        }

        @Test
        @DisplayName("all three are consequences of E7: without it there are no fees at all")
        void noFeesWithoutE7() {
            List<LedgerEvent> withoutE7 = EventStream.canonical().stream()
                    .filter(e -> !e.id().equals("E7") && !e.id().equals("E9"))
                    .toList();
            ReplayResult counterfactual = Replays.with(LedgerProperties.defaults(),
                    com.paysecure.ledger.account.StandardAccounts.registry(), withoutE7);
            assertThat(counterfactual.journal().feeAssessments()).isEmpty();
        }

        @Test
        @DisplayName("the criterion is false under the other reading of the fee rule too")
        void falseUnderBothReadings() {
            // Reading A (ours): a day is re-assessed when a backdated entry pushes
            // its closing balance below zero -> fees for days 2, 4 and 5.
            // Reading B: a day is assessed once, at its own close, and never
            // revisited -> a single fee, but on day 5, never on day 2.
            //
            // "Exactly one fee, on day 2" is not produced by either reading. The
            // criterion is not merely a disputable interpretation; it is wrong.
            ReplayResult readingB = Replays.with(
                    LedgerProperties.defaults().withRetroFeeAssessment(false));
            assertThat(Replays.feeDays(readingB.journal(), ACC_001))
                    .containsExactly(5)
                    .doesNotContain(2);
        }
    }

    // =====================================================================
    @Nested
    @DisplayName("Criterion 3 (ACCEPTED): the day-4 settlement of Auth-A must be accepted")
    class Criterion3 {

        @Test
        @DisplayName("E5 is applied, posts AED 185.00 value dated day 4, and discharges the hold")
        void authASettles() {
            Decision decision = journal.decisionFor("E5");
            assertThat(decision.disposition()).isEqualTo(Disposition.APPLIED);

            List<Posting> postings = journal.postingsFor("E5");
            assertThat(postings).hasSize(1);
            assertThat(postings.get(0).amount()).isEqualByComparingTo(aed("-185.00"));
            assertThat(postings.get(0).valueDate()).isEqualTo(4);
            assertThat(postings.get(0).kind()).isEqualTo(EntryKind.SETTLEMENT);

            assertThat(journal.authorizationFullyReleased("Auth-A")).isTrue();
            assertThat(journal.activeHolds(ACC_001, 4)).isEqualByComparingTo(aed("0.00"));
        }

        @Test
        @DisplayName("settlement is not re-tested against available balance")
        void settlementIsNotReTested() {
            // A settlement of an approved authorization posts unconditionally. The
            // funds were committed when the hold was placed; re-testing here would
            // let an account refuse money it had already promised.
            assertThat(journal.decisionFor("E5").reasonCode()).isEqualTo("OK");
        }
    }

    // =====================================================================
    @Nested
    @DisplayName("Criterion 4 (ACCEPTED): a settlement naming an unknown authorization is "
            + "rejected and no funds leave the account")
    class Criterion4 {

        @Test
        @DisplayName("E6 is rejected for UNKNOWN_AUTHORIZATION")
        void e6Rejected() {
            Decision decision = journal.decisionFor("E6");
            assertThat(decision.disposition()).isEqualTo(Disposition.REJECTED);
            assertThat(decision.reasonCode()).isEqualTo("UNKNOWN_AUTHORIZATION");
        }

        @Test
        @DisplayName("no posting and no hold record exists for E6, and AED 180.00 never appears")
        void noFundsMoved() {
            assertThat(journal.postingsFor("E6")).isEmpty();
            assertThat(journal.decisionFor("E6").movedMoney()).isFalse();
            assertThat(journal.holds().stream()
                    .filter(h -> h.eventId().equals("E6")).toList()).isEmpty();
            assertThat(journal.postings().stream()
                    .filter(p -> p.accountId().equals(ACC_001))
                    .anyMatch(p -> p.amount().abs().compareTo(aed("180.00")) == 0))
                    .as("AED 180.00 must not appear anywhere in ACC-001's journal")
                    .isFalse();
        }

        @Test
        @DisplayName("the rejection is itself recorded -- refused, not dropped")
        void rejectionIsRecorded() {
            // The append-only record contains the refusal, which is what makes
            // "the funds must not leave the account" auditable rather than a claim.
            assertThat(journal.decisions()).extracting(Decision::eventId).contains("E6");
        }
    }

    // =====================================================================
    @Nested
    @DisplayName("Criterion 5 (ACCEPTED as an invariant; its premise never holds): "
            + "a hold reduces available balance but not ledger balance")
    class Criterion5 {

        @Test
        @DisplayName("Auth-A's hold moved available balance and left ledger balance alone")
        void holdTouchesAvailableOnly() {
            HoldRecord placed = journal.holds().stream()
                    .filter(h -> h.authorizationId().equals("Auth-A")
                            && h.action() == HoldAction.PLACE)
                    .findFirst()
                    .orElseThrow();

            // Evaluated at the moment the hold was placed.
            Money ledgerAtHold = journal.query(ACC_001).asOf(2).upToSeq(placed.seq()).balance();
            Money availableAtHold = journal.availableBalance(ACC_001, 2, placed.seq());

            assertThat(ledgerAtHold)
                    .as("a hold is not a posting: the ledger balance is untouched")
                    .isEqualByComparingTo(aed("250.00"));
            assertThat(availableAtHold).isEqualByComparingTo(aed("50.00"));
        }

        @Test
        @DisplayName("no hold record is ever a posting")
        void holdsAreNotPostings() {
            assertThat(journal.postings())
                    .as("holds live in their own stream and cannot affect a balance sum")
                    .noneMatch(p -> p.reference() != null && p.reference().startsWith("hold"));
            assertThat(journal.holds()).hasSize(2); // one PLACE, one RELEASE, both Auth-A
        }

        @Test
        @DisplayName("the criterion's premise is false: Auth-B is declined, never approved")
        void authBIsDeclined() {
            // The criterion is phrased "if Auth-B is approved...". It never is.
            // Available balance on day 5 is already AED -155.00 before any hold,
            // so no hold of any size can leave it at or above zero.
            Decision decision = journal.decisionFor("E8");
            assertThat(decision.disposition()).isEqualTo(Disposition.DECLINED);
            assertThat(decision.reasonCode()).isEqualTo("INSUFFICIENT_AVAILABLE_BALANCE");
            assertThat(journal.authorizationExists("Auth-B")).isFalse();

            // Evaluated at the decision's own point in the sequence. Asking the
            // FINAL ledger would give +390.00, because E9's reversal has since
            // landed -- the decline was correct on day 5's information and stays
            // correct; it is not retrospectively wrong because the ledger moved.
            Money atDecision = journal.availableBalance(ACC_001, 5, decision.seq());
            assertThat(atDecision).isEqualByComparingTo(aed("-155.00"));
            assertThat(atDecision.isNegative()).isTrue();
            assertThat(atDecision.minus(aed("90.00")))
                    .as("no hold of any size could have left this at or above zero")
                    .isEqualByComparingTo(aed("-245.00"));
        }

        @Test
        @DisplayName("Auth-B would have been approved but for E7 -- the decline is E7's doing")
        void authBWouldHavePassedWithoutE7() {
            List<LedgerEvent> withoutE7 = EventStream.canonical().stream()
                    .filter(e -> !e.id().equals("E7") && !e.id().equals("E9"))
                    .toList();
            ReplayResult counterfactual = Replays.with(LedgerProperties.defaults(),
                    com.paysecure.ledger.account.StandardAccounts.registry(), withoutE7);
            assertThat(counterfactual.journal().decisionFor("E8").disposition())
                    .isEqualTo(Disposition.APPROVED);
        }
    }

    // =====================================================================
    @Nested
    @DisplayName("Criterion 6 (REJECTED): 'after E9, all balances and fees return to "
            + "their pre-E7 values'")
    class Criterion6 {

        @Test
        @DisplayName("the fees do not return: AED 75.00 is still booked after the reversal")
        void feesSurviveTheReversal() {
            assertThat(journal.feeAssessments()).hasSize(3);
            Money fees = aed("0.00");
            for (FeeAssessment fee : journal.feeAssessments()) {
                fees = fees.plus(fee.fee());
            }
            assertThat(fees)
                    .as("an append-only ledger has no mechanism to un-assess a fee, and "
                            + "the brief supplies no fee-reversal rule")
                    .isEqualByComparingTo(aed("75.00"));
        }

        @Test
        @DisplayName("the balances do not return either: day 2 ends at 225.00, not 250.00")
        void balancesDoNotReturn() {
            assertThat(journal.closingBalance(ACC_001, 2)).isEqualByComparingTo(aed("225.00"));
            assertThat(journal.closingBalance(ACC_001, 2)).isNotEqualByComparingTo(aed("250.00"));
        }

        @Test
        @DisplayName("measured against an actual pre-E7 world, the gap is AED 75.10")
        void comparedToTheCounterfactual() {
            List<LedgerEvent> withoutE7 = EventStream.canonical().stream()
                    .filter(e -> !e.id().equals("E7") && !e.id().equals("E9"))
                    .toList();
            ReplayResult pre = Replays.with(LedgerProperties.defaults(),
                    com.paysecure.ledger.account.StandardAccounts.registry(), withoutE7);

            Money preE7 = pre.journal().closingBalance(ACC_001, 6);
            Money actual = journal.closingBalance(ACC_001, 6);

            assertThat(preE7).isEqualByComparingTo(aed("466.03"));
            assertThat(actual).isEqualByComparingTo(aed("390.93"));
            assertThat(preE7.minus(actual))
                    .as("AED 75.00 of fees plus AED 0.10 of interest the fees suppressed")
                    .isEqualByComparingTo(aed("75.10"));
        }

        @Test
        @DisplayName("E7's own posting is untouched -- the reversal added, it did not edit")
        void originalPostingIsIntact() {
            Posting e7 = journal.postingsFor("E7").get(0);
            assertThat(e7.amount()).isEqualByComparingTo(aed("-620.00"));
            assertThat(e7.kind()).isEqualTo(EntryKind.DEBIT);

            List<Posting> reversal = journal.postingsFor("E9");
            assertThat(reversal).hasSize(1);
            assertThat(reversal.get(0).amount()).isEqualByComparingTo(aed("620.00"));
            assertThat(reversal.get(0).seq())
                    .as("the mirror is appended after the original, never over it")
                    .isGreaterThan(e7.seq());
        }
    }

    // =====================================================================
    @Nested
    @DisplayName("Criterion 7 (REJECTED): 'the three BHD instalments must each be BHD 3.334'")
    class Criterion7 {

        @Test
        @DisplayName("three times 3.334 is 10.002, which is not the 10.000 that was credited")
        void threeTimes3334Overshoots() {
            Money each = bhd("3.334");
            Money total = each.plus(each).plus(each);
            assertThat(total).isEqualByComparingTo(bhd("10.002"));
            assertThat(total)
                    .as("the criterion would fabricate BHD 0.002 out of nothing")
                    .isNotEqualByComparingTo(bhd("10.000"));
            assertThat(total.minus(bhd("10.000"))).isEqualByComparingTo(bhd("0.002"));
        }

        @Test
        @DisplayName("what was actually posted: 3.334 / 3.333 / 3.333, summing to 10.000")
        void actualSplit() {
            List<Posting> instalments = journal.postingsFor("E10");
            assertThat(instalments).hasSize(3);
            assertThat(instalments).extracting(p -> p.amount().formatted())
                    .containsExactly("3.334", "3.333", "3.333");

            Money sum = bhd("0.000");
            for (Posting posting : instalments) {
                sum = sum.plus(posting.amount());
            }
            assertThat(sum).isEqualByComparingTo(bhd("10.000"));
            assertThat(journal.closingBalance(ACC_002, 5)).isEqualByComparingTo(bhd("10.000"));
        }

        @Test
        @DisplayName("no three equal BHD amounts sum to 10.000 -- exhaustively")
        void noEqualSplitExists() {
            // 10.000 BHD is 10000 fils. Three equal integer parts would need
            // 10000 % 3 == 0. Checked by brute force over every candidate.
            long units = Currency.BHD.minorUnits(bhd("10.000").amount());
            for (long each = 0; each * 3 <= units + 3; each++) {
                assertThat(each * 3)
                        .as("candidate instalment of %d fils", each)
                        .isNotEqualTo(units);
            }
        }
    }

    // =====================================================================
    @Nested
    @DisplayName("Criterion 8 (REJECTED): 'if the rounded accruals do not sum to the "
            + "capitalized total, the remainder is discarded'")
    class Criterion8 {

        @Test
        @DisplayName("nothing is discarded: the rounded accruals sum exactly to what was credited")
        void nothingIsDiscarded() {
            for (String accountId : List.of(ACC_001, ACC_002)) {
                Capitalisation cap = journal.capitalisations().stream()
                        .filter(c -> c.accountId().equals(accountId))
                        .findFirst()
                        .orElseThrow();
                assertThat(cap.reconciles())
                        .as("%s: sum of rounded dailies == capitalised total", accountId)
                        .isTrue();

                Money credited = journal.postings().stream()
                        .filter(p -> p.accountId().equals(accountId)
                                && p.kind() == EntryKind.INTEREST_CAPITALISATION)
                        .map(Posting::amount)
                        .reduce(Money::plus)
                        .orElseThrow();
                assertThat(credited).isEqualByComparingTo(cap.sumOfRounded());
            }
        }

        @Test
        @DisplayName("the premise is reachable, and discarding would have cost AED 0.01")
        void thePremiseIsReachableAndDiscardingWouldLose() {
            // The criterion's own premise occurs here: the two candidate
            // definitions of the capitalised total differ. Sum of rounded dailies
            // is 0.93; rounding the sum of the exact accruals gives 0.92.
            //
            // The brief makes "the rounded daily accruals must sum exactly to the
            // capitalized total" non-negotiable. Discarding the difference would
            // break that identity AND destroy a fils of the customer's interest.
            // So the total is DEFINED as the sum of the rounded accruals.
            Capitalisation cap = journal.capitalisations().stream()
                    .filter(c -> c.accountId().equals(ACC_001))
                    .findFirst()
                    .orElseThrow();

            assertThat(cap.definitionsDiverge()).isTrue();
            assertThat(cap.sumOfRounded()).isEqualByComparingTo(aed("0.93"));
            assertThat(cap.roundedSumOfExact()).isEqualByComparingTo(aed("0.92"));
            assertThat(cap.total())
                    .as("we credit the customer 0.93, not 0.92 with 0.01 discarded")
                    .isEqualByComparingTo(aed("0.93"));
        }

        @Test
        @DisplayName("exactly one capitalisation credit per account, value dated day 6")
        void oneCreditPerAccount() {
            List<Posting> credits = journal.postings().stream()
                    .filter(p -> p.kind() == EntryKind.INTEREST_CAPITALISATION)
                    .toList();
            assertThat(credits).hasSize(2);
            assertThat(credits).allMatch(p -> p.valueDate() == 6);
            assertThat(credits).extracting(p -> p.amount().formatted())
                    .containsExactly("0.93", "0.008");
        }
    }
}
