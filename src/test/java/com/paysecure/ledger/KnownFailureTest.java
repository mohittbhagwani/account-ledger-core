package com.paysecure.ledger;

import com.paysecure.ledger.journal.FeeAssessment;
import com.paysecure.ledger.journal.Journal;
import com.paysecure.ledger.money.Money;
import com.paysecure.ledger.report.AccountReport;
import com.paysecure.ledger.report.DayRow;
import com.paysecure.ledger.report.LedgerReport;
import com.paysecure.ledger.support.Replays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ============================================================================
 * DELIVERABLE #5 -- ONE TEST THAT FAILS AGAINST OUR OWN DESIGN, ON PURPOSE.
 * ============================================================================
 *
 * <p>This test is excluded from {@code mvn test} and run by {@code ./run-tests.sh}
 * as phase 2, which asserts that it still fails. If it ever starts passing, the
 * runner fails the build instead -- because that would mean the limitation
 * documented below had been changed without the documentation being updated.
 *
 * <p>Everything below the assertion is annotation. Read it before deciding whether
 * the failure is a bug.
 */
@Tag("known-failure")
class KnownFailureTest {

    @Test
    @DisplayName("KNOWN FAILURE: no account is charged an overdraft fee for a day that, "
            + "in the settled ledger, does not close negative")
    void noFeeSurvivesADayThatEndsSolvent() {
        LedgerReport report = Replays.canonicalReport();
        Journal journal = report.replay().journal();

        List<String> violations = new ArrayList<>();

        for (AccountReport account : report.accounts()) {
            for (DayRow row : account.days()) {
                if (row.feesValuedThisDay().isEmpty()) {
                    continue;
                }
                // The balance the day would have closed at, in the FINAL ledger,
                // with that day's own fee taken back out. If this is not negative,
                // the fee is charging the customer for an overdraft that -- as the
                // ledger now stands -- never happened.
                Money settled = row.closingBeforeOwnFee();
                if (settled.isAtOrAboveZero()) {
                    FeeAssessment fee = row.feesValuedThisDay().get(0);
                    violations.add(String.format(
                            "%s day %d: fee %s stands, but the settled day-%d closing balance "
                                    + "before that fee is %s (assessed on day %d against %s)",
                            account.account().id(), row.day(), fee.fee(), row.day(),
                            settled, fee.assessedOnDay(), fee.preFeeBalance()));
                }
            }
        }

        assertThat(violations)
                .as("every overdraft fee should be justified by the ledger's settled state")
                .isEmpty();

        // Unreachable while the failure stands; kept so the test is a complete
        // statement of the property, not just a violation counter.
        assertThat(journal.feeAssessments()).isNotNull();
    }

    /*
     * ========================================================================
     * WHAT THIS FAILURE REVEALS
     * ========================================================================
     *
     * It fails with three violations:
     *
     *   ACC-001 day 2: fee AED 25.00 stands, settled pre-fee balance AED  250.00
     *   ACC-001 day 4: fee AED 25.00 stands, settled pre-fee balance AED  440.00
     *   ACC-001 day 5: fee AED 25.00 stands, settled pre-fee balance AED  415.00
     *
     * All three fees were correctly assessed. On day 5, E7's backdated debit of
     * AED 620.00 genuinely put days 2, 4 and 5 below zero, and the rule says a
     * negative closing balance draws a fee once per day per account. Then on day 6
     * E9 reversed E7, and every one of those days became solvent again -- while the
     * fees stayed booked. The customer ends the window AED 75.00 down for
     * overdrafts that, in the ledger's final state, do not exist.
     *
     * THE TENSION, PLAINLY: two of the brief's own rules pull apart, and no third
     * rule reconciles them.
     *
     *   (a) "The ledger is append-only. No event record is ever mutated or
     *       deleted."  ->  an assessed fee is a posting; it stays.
     *   (b) "Overdraft fee ... assessed once per day per account when that day's
     *       closing ledger balance is negative."  ->  read as a property of the
     *       settled ledger, a solvent day must carry no fee.
     *
     * Our design honours (a) and treats (b) as a statement about what was true
     * when the day was assessed. The alternative -- deriving fees from the final
     * state at report time -- would satisfy (b) and quietly break the ledger:
     * a fee is a dated posting that changes later days' closing balances, so
     * "recomputing" fees means recomputing the balances that justified them, and
     * the day-3 figure sits AED 5.00 from flipping sign. Fees have to be facts in
     * the journal, not a view over it.
     *
     * WHY WE DID NOT JUST FIX IT: the honest fix is a fee-reversal event -- an
     * append-only credit that reverses a fee whose basis has been withdrawn,
     * carrying its own reason code and its own value date. That is a business
     * policy decision. The brief lists no such event, gives no rule for when a
     * reversal should unwind a fee, and says nothing about whether interest
     * forgone on the fee (AED 0.10 across the window) is also restored. Inventing
     * that policy and silently applying it would have been the worse failure: it
     * would have moved AED 75.00 of a customer's money on an assumption nobody
     * asked for and nobody could see.
     *
     * SO THE FAILURE IS LEFT VISIBLE. It is not a defect we missed; it is the
     * exact seam where the brief runs out, priced at AED 75.10 (AED 75.00 of fees
     * plus AED 0.10 of interest those fees suppressed) and attached to a failing
     * test so nobody can ship past it without noticing.
     *
     * WHAT WOULD MAKE IT PASS, in order of how much we would trust it:
     *   1. A FEE_REVERSAL event type, emitted when a reversal removes the basis
     *      for a fee, with a stated policy on interest -- needs a rule from the
     *      business.
     *   2. Assessing fees only at a day-end cut-off that backdated entries cannot
     *      reopen -- cheap, but then E7 draws no day-2 fee at all and acceptance
     *      criterion 1 loses its point.
     *   3. Deriving fees from the settled ledger at report time -- satisfies the
     *      test and breaks the append-only journal. Rejected; see REJECTED.md,
     *      "Approaches abandoned mid-build".
     *
     * See also: REJECTED.md criterion 6, which claims that after E9 all balances
     * and fees return to their pre-E7 values. They do not, and this test is the
     * measurement of exactly how far they do not.
     */
}
