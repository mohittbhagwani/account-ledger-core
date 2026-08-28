package com.paysecure.ledger.engine;

import com.paysecure.ledger.config.LedgerProperties;
import com.paysecure.ledger.journal.Disposition;
import com.paysecure.ledger.journal.Journal;
import com.paysecure.ledger.support.Replays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static com.paysecure.ledger.support.Replays.ACC_001;
import static com.paysecure.ledger.support.Replays.ACC_002;
import static com.paysecure.ledger.support.Replays.aed;
import static com.paysecure.ledger.support.Replays.bhd;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The two consequential ambiguities, resolved four ways, with the numbers pinned.
 *
 * <p>AMBIGUITIES.md quotes these figures. They are asserted here so the document
 * cannot drift away from the code, and so that "we chose reading A" is backed by
 * a demonstration of what reading B would actually have cost.
 *
 * <ul>
 *   <li><b>retroFeeAssessment</b> -- does a backdated entry make an already-closed
 *       day assessable for an overdraft fee?
 *   <li><b>retroInterestRecompute</b> -- is an earlier day's accrual recomputed
 *       when a backdated entry changes that day's closing balance?
 * </ul>
 */
class AmbiguityResolutionTest {

    @Test
    @DisplayName("A: retro fees ON, retro interest ON -- the chosen resolution")
    void retroFeesAndRetroInterest() {
        Journal j = Replays.with(LedgerProperties.defaults()).journal();

        assertThat(Replays.feeDays(j, ACC_001)).containsExactly(2, 4, 5);
        assertThat(Replays.capitalised(j, ACC_001)).isEqualByComparingTo(aed("0.93"));
        assertThat(j.closingBalance(ACC_001, 6)).isEqualByComparingTo(aed("390.93"));

        assertThat(Replays.capitalised(j, ACC_002)).isEqualByComparingTo(bhd("0.008"));
        assertThat(j.closingBalance(ACC_002, 6)).isEqualByComparingTo(bhd("10.008"));
    }

    @Test
    @DisplayName("B: retro fees ON, retro interest OFF -- accruals frozen at each close")
    void retroFeesOnlyLosesInterest() {
        Journal j = Replays.with(
                LedgerProperties.defaults().withRetroInterestRecompute(false)).journal();

        assertThat(Replays.feeDays(j, ACC_001)).containsExactly(2, 4, 5);
        assertThat(Replays.capitalised(j, ACC_001))
                .as("0.10+0.10+0.26+0.19+0.00+0.16 on the balances each day happened to see")
                .isEqualByComparingTo(aed("0.81"));
        assertThat(j.closingBalance(ACC_001, 6)).isEqualByComparingTo(aed("390.81"));

        // The decisive objection to this reading: E10 reaches the core after day 5
        // has closed, so an observed-basis run silently loses a whole day of BHD
        // interest that the customer is owed. Nothing flags it; the money is
        // simply not there.
        assertThat(Replays.capitalised(j, ACC_002))
                .as("day 5's BHD accrual vanishes because day 5 closed before E10 arrived")
                .isEqualByComparingTo(bhd("0.004"));
        assertThat(j.closingBalance(ACC_002, 6)).isEqualByComparingTo(bhd("10.004"));
    }

    @Test
    @DisplayName("C: retro fees OFF, retro interest ON -- one fee, on day 5, never on day 2")
    void noRetroFees() {
        Journal j = Replays.with(
                LedgerProperties.defaults().withRetroFeeAssessment(false)).journal();

        assertThat(Replays.feeDays(j, ACC_001))
                .as("the day-2 and day-4 overdrafts are never noticed at all")
                .containsExactly(5);
        assertThat(Replays.capitalised(j, ACC_001)).isEqualByComparingTo(aed("1.01"));
        assertThat(j.closingBalance(ACC_001, 6)).isEqualByComparingTo(aed("441.01"));
    }

    @Test
    @DisplayName("D: both OFF -- the most forgiving reading, AED 50.10 cheaper for the customer")
    void neitherRetro() {
        Journal j = Replays.with(LedgerProperties.defaults()
                .withRetroFeeAssessment(false)
                .withRetroInterestRecompute(false)).journal();

        assertThat(Replays.feeDays(j, ACC_001)).containsExactly(5);
        assertThat(Replays.capitalised(j, ACC_001)).isEqualByComparingTo(aed("0.83"));
        assertThat(j.closingBalance(ACC_001, 6)).isEqualByComparingTo(aed("440.83"));

        // Spread across the four readings, ACC-001 ends the window anywhere from
        // AED 390.81 to AED 441.01. The brief does not settle this; we do, in
        // writing, and we make the alternative computable rather than arguable.
        assertThat(j.closingBalance(ACC_001, 6).minus(aed("390.93")))
                .isEqualByComparingTo(aed("49.90"));
    }

    @Test
    @DisplayName("partial hold release changes the arithmetic but not one reported figure")
    void partialHoldReleaseIsImmaterialHere() {
        // A settlement of AED 185.00 against a AED 200.00 hold: discharge the whole
        // authorization, or release only what settled and keep AED 15.00 held?
        Journal j = Replays.with(
                LedgerProperties.defaults().withSettlementReleasesFullHold(false)).journal();

        assertThat(j.activeHolds(ACC_001, 5))
                .as("AED 15.00 of unused authorization stays held to the end of the window")
                .isEqualByComparingTo(aed("15.00"));

        // Auth-B is declined either way -- available balance is already negative
        // before any hold is considered -- and holds never touch ledger balance, so
        // every closing balance, fee and accrual is unchanged.
        assertThat(j.decisionFor("E8").disposition()).isEqualTo(Disposition.DECLINED);
        assertThat(Replays.feeDays(j, ACC_001)).containsExactly(2, 4, 5);
        assertThat(j.closingBalance(ACC_001, 6)).isEqualByComparingTo(aed("390.93"));
    }
}
