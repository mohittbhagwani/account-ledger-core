package com.paysecure.ledger.report;

import com.paysecure.ledger.account.Account;
import com.paysecure.ledger.config.LedgerProperties;
import com.paysecure.ledger.engine.ReplayResult;
import com.paysecure.ledger.journal.Accrual;
import com.paysecure.ledger.journal.Capitalisation;
import com.paysecure.ledger.journal.Decision;
import com.paysecure.ledger.journal.Disposition;
import com.paysecure.ledger.journal.EntryKind;
import com.paysecure.ledger.journal.FeeAssessment;
import com.paysecure.ledger.journal.HoldAction;
import com.paysecure.ledger.journal.HoldRecord;
import com.paysecure.ledger.journal.Journal;
import com.paysecure.ledger.money.Money;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns a replayed journal into the per-day view.
 *
 * <p>Everything here is derived. The builder stores no numbers of its own, so the
 * report cannot disagree with the journal.
 */
@Service
public class ReportBuilder {

    private final LedgerProperties properties;

    public ReportBuilder(LedgerProperties properties) {
        this.properties = properties;
    }

    public LedgerReport build(ReplayResult replay) {
        Journal journal = replay.journal();
        List<AccountReport> accounts = new ArrayList<>();

        for (Account account : replay.registry().all()) {
            List<DayRow> rows = new ArrayList<>();
            for (int day = properties.firstDay(); day <= properties.lastDay(); day++) {
                rows.add(buildDay(journal, account, day));
            }

            Capitalisation capitalisation = journal.capitalisations().stream()
                    .filter(c -> c.accountId().equals(account.id()))
                    .findFirst()
                    .orElse(null);

            Money finalBalance = journal.closingBalance(account.id(), properties.lastDay());

            Money totalFees = Money.zero(account.currency());
            for (FeeAssessment fee : journal.feeAssessments()) {
                if (fee.accountId().equals(account.id())) {
                    totalFees = totalFees.plus(fee.fee());
                }
            }

            accounts.add(new AccountReport(account, rows, capitalisation, finalBalance, totalFees));
        }

        return new LedgerReport(properties, replay, accounts);
    }

    private DayRow buildDay(Journal journal, Account account, int day) {
        Money closing = journal.closingBalance(account.id(), day);

        List<FeeAssessment> fees = journal.feeAssessments().stream()
                .filter(f -> f.accountId().equals(account.id()) && f.forDay() == day)
                .toList();

        Money feeTotal = Money.zero(account.currency());
        for (FeeAssessment fee : fees) {
            feeTotal = feeTotal.plus(fee.fee());
        }
        Money beforeOwnFee = closing.plus(feeTotal);

        Money holds = journal.activeHolds(account.id(), day);
        Money available = closing.minus(holds);

        Accrual accrual = journal.accruals().stream()
                .filter(a -> a.accountId().equals(account.id()) && a.day() == day)
                .findFirst()
                .orElse(null);

        return new DayRow(day, closing, beforeOwnFee, fees, holds, available, accrual,
                authorizationStates(journal, account, day), errors(journal, account, day));
    }

    /**
     * What each authorization looked like on this day: the decision if one was
     * taken, plus any hold still standing at the end of the day.
     */
    private List<String> authorizationStates(Journal journal, Account account, int day) {
        List<String> lines = new ArrayList<>();

        for (Decision decision : journal.decisions()) {
            if (!decision.accountId().equals(account.id()) || decision.presentedDay() != day) {
                continue;
            }
            switch (decision.disposition()) {
                case APPROVED -> lines.add(decision.description() + " APPROVED  ("
                        + decision.detail() + ")");
                case DECLINED -> lines.add(decision.description() + " DECLINED  ("
                        + decision.detail() + ")");
                case APPLIED -> {
                    if (decision.description().startsWith("SETTLEMENT")) {
                        lines.add(decision.description() + " SETTLED   ("
                                + decision.detail() + ")");
                    }
                }
                case REJECTED -> {
                    // reported under errors
                }
            }
        }

        for (HoldRecord record : journal.holds()) {
            if (!record.accountId().equals(account.id())
                    || record.action() != HoldAction.PLACE
                    || record.presentedDay() > day) {
                continue;
            }
            Money still = journal.activeHolds(account.id(), day);
            if (still.isPositive()) {
                boolean released = journal.holds().stream()
                        .anyMatch(h -> h.authorizationId().equals(record.authorizationId())
                                && h.action() == HoldAction.RELEASE
                                && h.presentedDay() <= day);
                if (!released) {
                    lines.add(record.authorizationId() + " ACTIVE    (hold "
                            + record.amount() + " still standing at end of day " + day + ")");
                }
            }
        }

        return lines;
    }

    private List<String> errors(Journal journal, Account account, int day) {
        List<String> lines = new ArrayList<>();
        for (Decision decision : journal.decisions()) {
            if (!decision.accountId().equals(account.id())
                    || decision.presentedDay() != day
                    || decision.disposition() != Disposition.REJECTED) {
                continue;
            }
            long moved = journal.postingsFor(decision.eventId()).stream()
                    .filter(p -> p.kind() != EntryKind.OPENING)
                    .count();
            lines.add(decision.eventId() + " " + decision.description() + " REJECTED  "
                    + decision.reasonCode() + " -- " + decision.detail()
                    + "  [postings created: " + moved + "]");
        }
        return lines;
    }
}
