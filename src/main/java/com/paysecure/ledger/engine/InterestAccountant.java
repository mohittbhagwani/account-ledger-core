package com.paysecure.ledger.engine;

import com.paysecure.ledger.account.Account;
import com.paysecure.ledger.config.LedgerProperties;
import com.paysecure.ledger.journal.Accrual;
import com.paysecure.ledger.journal.Capitalisation;
import com.paysecure.ledger.journal.DayClose;
import com.paysecure.ledger.journal.EntryKind;
import com.paysecure.ledger.journal.Journal;
import com.paysecure.ledger.money.Currency;
import com.paysecure.ledger.money.Money;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Daily interest: 0.04% per day on the closing ledger balance, positive balances
 * only, accrued daily and capitalised as a single credit at the end of day 6.
 *
 * <p>The load-bearing decision is the definition of the capitalised total. The
 * brief says the rounded daily accruals must sum exactly to it, which rules out
 * the otherwise natural {@code round(sum of exact accruals)}: on this stream the
 * two differ by a fils. So the total <em>is</em> the sum of the rounded accruals,
 * and the alternative is computed alongside it purely so the divergence can be
 * reported instead of hidden. Nothing is discarded -- see REJECTED.md criterion 8.
 *
 * <p>Two further points worth naming:
 *
 * <ul>
 *   <li>Day 6's accrual basis is the day-6 closing balance <em>before</em>
 *       capitalisation. Using the post-capitalisation balance would make the
 *       figure define itself.
 *   <li>"Positive balances only" excludes zero. A zero-balance day accrues
 *       nothing, and equally is not overdrawn, so it attracts no fee either.
 * </ul>
 */
@Component
public class InterestAccountant {

    private final LedgerProperties properties;

    public InterestAccountant(LedgerProperties properties) {
        this.properties = properties;
    }

    /**
     * Compute every day's accrual for one account. Called once, at the close of
     * the capitalisation day, before any capitalisation posting exists.
     */
    public List<Accrual> accrue(Journal journal, Account account) {
        List<Accrual> result = new ArrayList<>();
        Currency currency = account.currency();
        BigDecimal rate = properties.dailyInterestRate();

        for (int day = properties.firstDay(); day <= properties.lastDay(); day++) {
            Money basis = basisFor(journal, account, day);

            // "positive balances only": zero and negative accrue nothing, and the
            // exact figure is recorded as zero rather than as a negative accrual.
            BigDecimal exact = basis.isPositive()
                    ? basis.timesExact(rate)
                    : BigDecimal.ZERO.setScale(currency.exponent() + 6);
            Money rounded = basis.isPositive()
                    ? basis.timesRounded(rate)
                    : Money.zero(currency);

            result.add(journal.appendAccrual(account.id(), day, basis, exact, rounded,
                    properties.retroInterestRecompute()
                            ? Accrual.BasisSource.FINAL
                            : Accrual.BasisSource.OBSERVED));
        }
        return List.copyOf(result);
    }

    /**
     * Book the single capitalisation credit.
     *
     * @return the capitalisation audit record
     */
    public Capitalisation capitalise(Journal journal, Account account, List<Accrual> accruals,
                                     int day) {
        Currency currency = account.currency();

        Money sumOfRounded = Money.zero(currency);
        BigDecimal sumOfExact = BigDecimal.ZERO;
        for (Accrual accrual : accruals) {
            sumOfRounded = sumOfRounded.plus(accrual.rounded());
            sumOfExact = sumOfExact.add(accrual.exact());
        }
        Money roundedSumOfExact = Money.of(currency, currency.round(sumOfExact));

        // The definition the brief forces. Not round(sum of exact).
        Money total = sumOfRounded;

        long postingSeq = journal.append(
                "INT-CAP",
                account.id(),
                EntryKind.INTEREST_CAPITALISATION,
                total,
                day,
                day,
                "interest:capitalisation",
                "capitalised interest for days " + properties.firstDay() + "-"
                        + properties.lastDay()).seq();

        if (roundedSumOfExact.compareTo(sumOfRounded) != 0) {
            journal.appendNote(account.id() + " capitalised " + total
                    + " (sum of the rounded daily accruals). Rounding the sum of the exact"
                    + " accruals instead would have given " + roundedSumOfExact
                    + ", which would break the rule that the rounded dailies sum exactly to"
                    + " the capitalised total. The difference is not discarded; the sum of"
                    + " rounded accruals is definitive.");
        }

        return journal.appendCapitalisation(account.id(), day, accruals, total, sumOfRounded,
                roundedSumOfExact, postingSeq);
    }

    /**
     * The balance a day's accrual is computed on.
     *
     * <p>FINAL (default): recomputed from the settled ledger, so a backdated entry
     * corrects the accrual of the day it was value-dated into. This is the same
     * value-date-true reading the fee sweep uses, and it is the only one that
     * survives late arrival -- E10 reaches the core after day 5 has closed, and an
     * observed-basis run silently loses that day's BHD interest.
     *
     * <p>OBSERVED: whatever the balance was when that day closed, never revisited.
     */
    private Money basisFor(Journal journal, Account account, int day) {
        if (properties.retroInterestRecompute()) {
            return journal.closingBalance(account.id(), day);
        }
        Optional<DayClose> close = journal.dayCloses().stream()
                .filter(c -> c.accountId().equals(account.id()) && c.day() == day)
                .reduce((first, second) -> second);
        return close.map(DayClose::observedClosingBalance).orElse(Money.zero(account.currency()));
    }
}
