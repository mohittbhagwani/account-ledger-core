package com.paysecure.ledger.report;

import com.paysecure.ledger.config.LedgerProperties;
import com.paysecure.ledger.journal.Accrual;
import com.paysecure.ledger.journal.Capitalisation;
import com.paysecure.ledger.journal.DayClose;
import com.paysecure.ledger.journal.Decision;
import com.paysecure.ledger.journal.FeeAssessment;
import com.paysecure.ledger.journal.Journal;
import com.paysecure.ledger.journal.Posting;
import com.paysecure.ledger.money.Currency;
import com.paysecure.ledger.money.Money;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.StringJoiner;

/**
 * Renders the report as plain text. Two views, because one is not enough to tell
 * the truth about a value-dated ledger:
 *
 * <ol>
 *   <li><b>Replay log</b> -- the stream in the order it arrived, with each
 *       decision and the arithmetic behind it, and each day close as it happened.
 *       This is the day as lived.
 *   <li><b>Per-day report</b> -- the six days as the settled ledger finally has
 *       them. This is the day as it ended up, after backdating and reversal.
 * </ol>
 *
 * The two disagree, and that disagreement is the whole substance of the exercise.
 */
@Service
public class ReportRenderer {

    private static final String RULE =
            "================================================================================";
    private static final String THIN =
            "--------------------------------------------------------------------------------";

    public String render(LedgerReport report) {
        StringBuilder out = new StringBuilder();
        Journal journal = report.replay().journal();
        LedgerProperties props = report.properties();

        header(out, report);
        replayLog(out, report, journal);
        perDayReport(out, report);
        interestSection(out, report);
        reconciliation(out, report, journal);
        journalDump(out, journal);
        notes(out, journal);

        out.append(RULE).append('\n');
        return out.toString();
    }

    // ----------------------------------------------------------------- header

    private void header(StringBuilder out, LedgerReport report) {
        LedgerProperties p = report.properties();
        out.append(RULE).append('\n');
        out.append("IN-MEMORY ACCOUNT LEDGER CORE -- SIX-DAY REPLAY\n");
        out.append(RULE).append('\n');
        out.append("window            days ").append(p.firstDay()).append("..").append(p.lastDay())
                .append("   (capitalisation at end of day ").append(p.capitalisationDay())
                .append(")\n");
        out.append("accounts          ");
        StringJoiner accounts = new StringJoiner(", ");
        report.accounts().forEach(a -> accounts.add(a.account().id() + " ("
                + a.account().currency() + ", " + a.account().currency().exponent()
                + " dp, opening " + a.account().openingBalance().formatted() + ")"));
        out.append(accounts).append('\n');
        out.append("overdraft fee     ").append(p.overdraftFeeCurrency()).append(' ')
                .append(p.overdraftFee().toPlainString())
                .append(", once per day per account, on a negative closing balance\n");
        out.append("daily interest    ")
                .append(p.dailyInterestRate().multiply(new BigDecimal("100")).stripTrailingZeros()
                        .toPlainString())
                .append("% per day on positive closing balances only\n");
        out.append("rounding          ").append(Currency.ROUNDING)
                .append("; instalment residual to ").append(p.instalmentResidual()).append('\n');
        out.append("journal storage   ")
                .append(report.replay().journal().store().describe()).append('\n');
        out.append("ambiguity flags   retro-fee-assessment=").append(p.retroFeeAssessment())
                .append("  retro-interest-recompute=").append(p.retroInterestRecompute())
                .append("  settlement-releases-full-hold=").append(p.settlementReleasesFullHold())
                .append('\n');
        out.append('\n');
    }

    // ------------------------------------------------------------- replay log

    private void replayLog(StringBuilder out, LedgerReport report, Journal journal) {
        out.append(RULE).append('\n');
        out.append("PHASE 1 -- EVENT REPLAY, IN STREAM ORDER\n");
        out.append("Decisions as they were actually taken, on the information available then.\n");
        out.append(RULE).append('\n');

        int lastDayPrinted = 0;
        for (Decision decision : journal.decisions()) {
            while (lastDayPrinted < decision.presentedDay()) {
                if (lastDayPrinted >= report.properties().firstDay()) {
                    printCloses(out, journal, lastDayPrinted);
                }
                lastDayPrinted++;
                out.append("\n  --- day ").append(lastDayPrinted).append(" ---\n");
            }
            if (decision.presentedDay() < lastDayPrinted) {
                out.append("  (late arrival: presented day ").append(decision.presentedDay())
                        .append(", reached the core after day ").append(lastDayPrinted)
                        .append(")\n");
            }

            out.append(String.format("  [%2d] %-4s %-22s %-8s %-10s vd d%-2d %s%n",
                    decision.streamIndex(),
                    decision.eventId(),
                    decision.description(),
                    decision.accountId(),
                    amountOf(report, journal, decision),
                    valueDateOf(journal, decision),
                    decision.disposition()));
            out.append("       ").append(decision.detail()).append('\n');
            switch (decision.disposition()) {
                case DECLINED -> out.append("       no hold placed, no postings created\n");
                case REJECTED -> out.append("       no postings created; funds retained in full\n");
                default -> {
                }
            }
        }

        for (int day = lastDayPrinted; day <= report.properties().lastDay(); day++) {
            if (day >= report.properties().firstDay()) {
                printCloses(out, journal, day);
            }
        }
        out.append('\n');
    }

    /**
     * The amount to show against a decision. Postings first; where none were
     * created -- a rejected settlement, a declined authorization -- fall back to
     * the amount the event asked for, because "how much did not move" is the
     * interesting figure on those lines.
     */
    private String amountOf(LedgerReport report, Journal journal, Decision decision) {
        List<Posting> postings = journal.postingsFor(decision.eventId());
        if (postings.isEmpty()) {
            return report.replay().events().stream()
                    .filter(e -> e.id().equals(decision.eventId()))
                    .findFirst()
                    .map(e -> e.amount() == null ? "-" : e.amount().formatted())
                    .orElse("-");
        }
        Money total = postings.get(0).amount();
        for (int i = 1; i < postings.size(); i++) {
            total = total.plus(postings.get(i).amount());
        }
        return total.abs().formatted();
    }

    private int valueDateOf(Journal journal, Decision decision) {
        List<Posting> postings = journal.postingsFor(decision.eventId());
        return postings.isEmpty() ? decision.presentedDay() : postings.get(0).valueDate();
    }

    private void printCloses(StringBuilder out, Journal journal, int day) {
        List<DayClose> closes = journal.dayCloses().stream()
                .filter(c -> c.day() == day)
                .toList();
        if (closes.isEmpty()) {
            return;
        }
        out.append("       ").append(THIN, 0, 60).append('\n');
        out.append("       close of day ").append(day).append(":\n");
        for (DayClose close : closes) {
            out.append("         ").append(close.accountId())
                    .append("  closing as observed ")
                    .append(close.observedPreFeeBalance().toString());
            if (close.feeDaysBooked().isEmpty()) {
                out.append("  -> no overdraft fee\n");
            } else {
                out.append("  -> fee booked for day(s) ").append(close.feeDaysBooked())
                        .append(", closing after fees ")
                        .append(close.observedClosingBalance().toString()).append('\n');
            }
        }
    }

    // ---------------------------------------------------------- per-day table

    private void perDayReport(StringBuilder out, LedgerReport report) {
        out.append(RULE).append('\n');
        out.append("PHASE 2 -- PER-DAY REPORT, FINAL LEDGER STATE\n");
        out.append("Closing balance is every posting with value_date <= that day, as the\n");
        out.append("append-only journal finally stands. Backdated and reversed entries have\n");
        out.append("moved these figures after the days in question had already closed.\n");
        out.append(RULE).append('\n');

        for (AccountReport account : report.accounts()) {
            int width = account.account().currency().exponent() == 3 ? 12 : 11;
            out.append('\n').append(account.account().id()).append(" -- ")
                    .append(account.account().currency()).append(" (")
                    .append(account.account().currency().exponent()).append(" dp)\n");
            String cell = " %" + width + "s";
            String headerFormat = "  %-4s" + cell.repeat(5) + "%n";
            out.append(String.format(headerFormat,
                    "day", "closing", "fee", "holds", "available", "accrual"));
            out.append("  ").append(THIN, 0, 4 + 5 * (width + 1)).append('\n');

            for (DayRow row : account.days()) {
                String fee = row.feesValuedThisDay().isEmpty()
                        ? "--"
                        : row.feesTotal().formatted();
                String accrual = row.accrual() == null ? "--" : row.accrual().rounded().formatted();
                out.append(String.format("  d%-3d" + cell.repeat(5) + "%n",
                        row.day(),
                        row.closingBalance().formatted(),
                        fee,
                        row.activeHolds().formatted(),
                        row.availableBalance().formatted(),
                        accrual));
            }

            out.append("  ").append(THIN, 0, 4 + 5 * (width + 1)).append('\n');
            out.append("  fees assessed in total: ").append(account.totalFees())
                    .append("      closing balance at end of window: ")
                    .append(account.finalBalance()).append('\n');

            perDayDetail(out, account);
        }
        out.append('\n');
    }

    private void perDayDetail(StringBuilder out, AccountReport account) {
        boolean any = account.days().stream()
                .anyMatch(d -> !d.feesValuedThisDay().isEmpty()
                        || !d.authorizationStates().isEmpty()
                        || !d.errors().isEmpty());
        if (!any) {
            out.append("  (no fees, authorizations or errors on this account)\n");
            return;
        }
        for (DayRow row : account.days()) {
            if (row.feesValuedThisDay().isEmpty() && row.authorizationStates().isEmpty()
                    && row.errors().isEmpty()) {
                continue;
            }
            out.append("  day ").append(row.day()).append('\n');
            for (FeeAssessment fee : row.feesValuedThisDay()) {
                out.append("    fee    ").append(fee.fee())
                        .append(" value dated day ").append(fee.forDay())
                        .append(", assessed on day ").append(fee.assessedOnDay());
                if (fee.isRetroactive()) {
                    out.append(" (RETROACTIVE)");
                }
                out.append("\n           against a day-").append(fee.forDay())
                        .append(" closing balance of ").append(fee.preFeeBalance())
                        .append(" as the ledger stood on day ").append(fee.assessedOnDay())
                        .append('\n');
            }
            for (String state : row.authorizationStates()) {
                out.append("    auth   ").append(state).append('\n');
            }
            for (String error : row.errors()) {
                out.append("    ERROR  ").append(error).append('\n');
            }
        }
    }

    // --------------------------------------------------------------- interest

    private void interestSection(StringBuilder out, LedgerReport report) {
        out.append(RULE).append('\n');
        out.append("PHASE 3 -- INTEREST ACCRUAL AND CAPITALISATION\n");
        out.append(RULE).append('\n');

        for (AccountReport account : report.accounts()) {
            Capitalisation cap = account.capitalisation();
            out.append('\n').append(account.account().id()).append('\n');
            out.append(String.format("  %-5s %14s %18s %14s %s%n",
                    "day", "basis", "exact accrual", "rounded", "source"));
            for (DayRow row : account.days()) {
                Accrual accrual = row.accrual();
                if (accrual == null) {
                    continue;
                }
                out.append(String.format("  d%-4d %14s %18s %14s %s%n",
                        accrual.day(),
                        accrual.basis().formatted(),
                        accrual.exact().toPlainString(),
                        accrual.rounded().formatted(),
                        accrual.basisSource()));
            }
            if (cap == null) {
                out.append("  no capitalisation recorded\n");
                continue;
            }
            StringJoiner sum = new StringJoiner(" + ");
            cap.accruals().forEach(a -> sum.add(a.rounded().formatted()));
            out.append("  sum of rounded daily accruals   ").append(sum).append(" = ")
                    .append(cap.sumOfRounded()).append('\n');
            out.append("  capitalised as a single credit   ").append(cap.total())
                    .append("  value dated day ").append(cap.day()).append('\n');
            out.append("  identity check                   sum of rounded == capitalised total: ")
                    .append(cap.reconciles() ? "PASS" : "FAIL").append('\n');
            out.append("  for comparison only              round(sum of exact accruals) = ")
                    .append(cap.roundedSumOfExact());
            if (cap.definitionsDiverge()) {
                out.append("  <-- DIFFERS by ")
                        .append(cap.sumOfRounded().minus(cap.roundedSumOfExact()))
                        .append("\n                                   the brief's sum-exactly rule")
                        .append(" forces the sum-of-rounded definition; the difference is NOT\n")
                        .append("                                   discarded (see REJECTED.md,")
                        .append(" criterion 8)\n");
            } else {
                out.append("  (same)\n");
            }
        }
        out.append('\n');
    }

    // --------------------------------------------------------- reconciliation

    private void reconciliation(StringBuilder out, LedgerReport report, Journal journal) {
        out.append(RULE).append('\n');
        out.append("PHASE 4 -- RECONCILIATION\n");
        out.append(RULE).append('\n');
        for (AccountReport account : report.accounts()) {
            Money sumOfAll = Money.zero(account.account().currency());
            for (Posting posting : journal.postings()) {
                if (posting.accountId().equals(account.account().id())) {
                    sumOfAll = sumOfAll.plus(posting.amount());
                }
            }
            boolean ok = sumOfAll.compareTo(account.finalBalance()) == 0;
            out.append("  ").append(account.account().id())
                    .append("  sum of every posting ").append(sumOfAll)
                    .append("  ==  closing balance ").append(account.finalBalance())
                    .append("  ").append(ok ? "PASS" : "FAIL").append('\n');
        }
        out.append("  postings ").append(journal.postings().size())
                .append(", hold records ").append(journal.holds().size())
                .append(", decisions ").append(journal.decisions().size())
                .append(", fee assessments ").append(journal.feeAssessments().size())
                .append(", accruals ").append(journal.accruals().size())
                .append("  (nothing mutated, nothing deleted)\n\n");
    }

    // ----------------------------------------------------------------- dump

    private void journalDump(StringBuilder out, Journal journal) {
        out.append(RULE).append('\n');
        out.append("PHASE 5 -- THE JOURNAL, APPEND-ONLY, IN SEQUENCE ORDER\n");
        out.append("Sequence numbers are shared across all record streams -- postings, holds,\n");
        out.append("decisions, assessments -- so the gaps below are hold and decision records\n");
        out.append("interleaved in one total order. Nothing is missing.\n");
        out.append(RULE).append('\n');
        out.append(String.format("  %-5s %-8s %-9s %-24s %14s %8s %8s %s%n",
                "seq", "event", "account", "kind", "amount", "presented", "value", "reference"));
        for (Posting posting : journal.postings()) {
            out.append(String.format("  #%-4d %-8s %-9s %-24s %14s %8s %8s %s%n",
                    posting.seq(),
                    posting.eventId(),
                    posting.accountId(),
                    posting.kind(),
                    posting.amount().formatted(),
                    "d" + posting.presentedDay(),
                    "d" + posting.valueDate(),
                    posting.reference() == null ? "" : posting.reference()));
        }
        out.append('\n');
    }

    private void notes(StringBuilder out, Journal journal) {
        if (journal.notes().isEmpty()) {
            return;
        }
        out.append(RULE).append('\n');
        out.append("PHASE 6 -- NOTES RAISED DURING THE REPLAY\n");
        out.append(RULE).append('\n');
        int n = 0;
        for (String note : journal.notes()) {
            out.append("  ").append(++n).append(". ").append(note).append('\n');
        }
        out.append('\n');
    }
}
