package com.paysecure.ledger.engine;

import com.paysecure.ledger.account.Account;
import com.paysecure.ledger.config.LedgerProperties;
import com.paysecure.ledger.journal.EntryKind;
import com.paysecure.ledger.journal.FeeAssessment;
import com.paysecure.ledger.journal.Journal;
import com.paysecure.ledger.money.Money;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Assesses the overdraft fee: AED 25.00, once per day per account, when that
 * day's closing ledger balance is negative, booked with value_date equal to the
 * day assessed.
 *
 * <p>Two things make this more than a single comparison.
 *
 * <p><b>Backdating.</b> A day does not stop being assessable when it closes. E7
 * arrives on day 5 with value_date day 2 and drives days 2, 4 and 5 below zero
 * retroactively. Because the rule defines the closing balance as "all entries
 * with value_date on or before that day", the sweep re-examines every day in the
 * window at each close, not just today.
 *
 * <p><b>Cascade.</b> A fee is itself a posting with a value date, so a day-2 fee
 * lowers days 3 onward. The sweep therefore runs ascending to a fixpoint. The
 * "once per day per account" cap is what makes it terminate, and it is also what
 * stops a fee from justifying itself: the negativity test is taken on the balance
 * <em>before</em> that day's own fee.
 *
 * <p>On this event stream the cascade lands remarkably close to a cliff edge: the
 * day-2 fee leaves day 3 at AED +5.00. See NUMBERS.md.
 */
@Component
public class OverdraftFeeAssessor {

    private final LedgerProperties properties;

    public OverdraftFeeAssessor(LedgerProperties properties) {
        this.properties = properties;
    }

    /**
     * Sweep for overdrawn days at the close of {@code closingDay}.
     *
     * @return the days for which a fee was booked, in the order booked
     */
    public List<Integer> sweep(Journal journal, Account account, int closingDay) {
        List<Integer> booked = new ArrayList<>();

        int firstCandidate = properties.retroFeeAssessment() ? properties.firstDay() : closingDay;

        boolean changed = true;
        while (changed) {
            changed = false;
            for (int day = firstCandidate; day <= closingDay; day++) {
                if (journal.hasOverdraftFeeFor(account.id(), day)) {
                    continue;
                }
                Money closing = journal.closingBalance(account.id(), day);
                if (!closing.isNegative()) {
                    continue;
                }
                bookFee(journal, account, day, closingDay, closing);
                booked.add(day);
                changed = true;
            }
        }
        return List.copyOf(booked);
    }

    private void bookFee(Journal journal, Account account, int forDay, int assessedOnDay,
                         Money preFeeBalance) {
        if (account.currency() != properties.overdraftFeeCurrency()) {
            throw new FeeCurrencyUnsupportedException(account.id(), account.currency(),
                    properties.overdraftFeeCurrency(), forDay);
        }
        Money fee = properties.overdraftFeeAmount();

        // value_date is the overdrawn day, not the day the sweep happened. A
        // day-2 overdraft discovered on day 5 is a day-2 fact; dating it day 5
        // would both hide it from day 2 and double-count against day 5.
        long postingSeq = journal.append(
                "FEE-D" + forDay,
                account.id(),
                EntryKind.OVERDRAFT_FEE,
                fee.negate(),
                assessedOnDay,
                forDay,
                "overdraft:day-" + forDay,
                "overdraft fee for day " + forDay + "; closing balance before fee "
                        + preFeeBalance).seq();

        FeeAssessment assessment = journal.appendFeeAssessment(account.id(), forDay,
                assessedOnDay, preFeeBalance, fee, postingSeq);

        if (assessment.isRetroactive()) {
            journal.appendNote("day " + forDay + " overdraft fee for " + account.id()
                    + " was assessed on day " + assessedOnDay
                    + " because a backdated entry took the day-" + forDay
                    + " closing balance to " + preFeeBalance);
        }
    }
}
