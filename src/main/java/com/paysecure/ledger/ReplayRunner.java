package com.paysecure.ledger;

import com.paysecure.ledger.account.StandardAccounts;
import com.paysecure.ledger.engine.ReplayEngine;
import com.paysecure.ledger.engine.ReplayResult;
import com.paysecure.ledger.event.EventStream;
import com.paysecure.ledger.report.LedgerReport;
import com.paysecure.ledger.report.ReportBuilder;
import com.paysecure.ledger.report.ReportRenderer;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/**
 * Replays the canonical six-day stream and prints the report. This is the
 * runnable script the brief asks for; it is also exactly what the acceptance
 * tests exercise, so the printed numbers and the asserted numbers cannot diverge.
 */
@Component
public class ReplayRunner implements CommandLineRunner {

    private final ReplayEngine engine;
    private final ReportBuilder builder;
    private final ReportRenderer renderer;

    public ReplayRunner(ReplayEngine engine, ReportBuilder builder, ReportRenderer renderer) {
        this.engine = engine;
        this.builder = builder;
        this.renderer = renderer;
    }

    @Override
    public void run(String... args) {
        ReplayResult result = engine.replay(StandardAccounts.registry(), EventStream.canonical());
        LedgerReport report = builder.build(result);
        System.out.println(renderer.render(report));
    }
}
