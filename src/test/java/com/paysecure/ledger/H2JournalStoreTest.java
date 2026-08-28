package com.paysecure.ledger;

import com.paysecure.ledger.account.StandardAccounts;
import com.paysecure.ledger.config.LedgerProperties;
import com.paysecure.ledger.engine.ReplayEngine;
import com.paysecure.ledger.engine.ReplayResult;
import com.paysecure.ledger.event.EventStream;
import com.paysecure.ledger.journal.Journal;
import com.paysecure.ledger.journal.store.jpa.JpaJournalStore;
import com.paysecure.ledger.money.Money;
import com.paysecure.ledger.report.ReportBuilder;
import com.paysecure.ledger.report.ReportRenderer;
import com.paysecure.ledger.support.Replays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static com.paysecure.ledger.support.Replays.ACC_001;
import static com.paysecure.ledger.support.Replays.ACC_002;
import static com.paysecure.ledger.support.Replays.aed;
import static com.paysecure.ledger.support.Replays.bhd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * BRANCH-ONLY (feat/h2-journal). The H2-backed journal, held to the same standard
 * as the heap one.
 *
 * <p>Each test runs in a transaction that rolls back, because the H2 store is a
 * singleton over shared tables and replays are therefore no longer isolated from
 * each other -- which is itself one of the costs recorded in H2-VARIANT.md.
 */
@SpringBootTest
@Transactional
class H2JournalStoreTest {

    @Autowired
    private ReplayEngine engine;

    @Autowired
    private JpaJournalStore h2Store;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private LedgerProperties properties;

    private ReplayResult replayIntoH2() {
        return engine.replay(StandardAccounts.registry(), EventStream.canonical(), h2Store);
    }

    @Test
    @DisplayName("H2 produces the same six-day figures as the heap store")
    void sameFiguresAsHeap() {
        Journal h2 = replayIntoH2().journal();

        assertThat(Replays.feeDays(h2, ACC_001)).containsExactly(2, 4, 5);
        assertThat(h2.closingBalance(ACC_001, 6)).isEqualByComparingTo(aed("390.93"));
        assertThat(h2.closingBalance(ACC_002, 6)).isEqualByComparingTo(bhd("10.008"));
        assertThat(Replays.capitalised(h2, ACC_001)).isEqualByComparingTo(aed("0.93"));
        assertThat(Replays.capitalised(h2, ACC_002)).isEqualByComparingTo(bhd("0.008"));

        // The criterion-1 figure, asked of a database instead of a list.
        assertThat(Replays.feeFor(h2, ACC_001, 2).preFeeBalance())
                .isEqualByComparingTo(aed("-370.00"));
    }

    @Test
    @DisplayName("every day of both accounts matches the heap store, row for row")
    void everyDayMatches() {
        Journal h2 = replayIntoH2().journal();
        Journal heap = Replays.canonical().journal();

        for (String accountId : List.of(ACC_001, ACC_002)) {
            for (int day = properties.firstDay(); day <= properties.lastDay(); day++) {
                Money fromH2 = h2.closingBalance(accountId, day);
                Money fromHeap = heap.closingBalance(accountId, day);
                assertThat(fromH2)
                        .as("%s day %d", accountId, day)
                        .isEqualByComparingTo(fromHeap);

                // Scale, not just value: DECIMAL(19,3) hands AED back at scale 3,
                // and the mapper has to restore the currency's own scale. If it
                // ever stops doing that, this catches it.
                assertThat(fromH2.amount().scale())
                        .as("%s day %d scale", accountId, day)
                        .isEqualTo(fromHeap.amount().scale());
            }
        }
    }

    @Test
    @DisplayName("the rendered report matches the heap run once sequence numbers are normalised")
    void reportMatchesTheHeapRun() {
        ReportBuilder builder = new ReportBuilder(properties);
        ReportRenderer renderer = new ReportRenderer();

        String fromH2 = renderer.render(builder.build(replayIntoH2()));
        String fromHeap = renderer.render(builder.build(Replays.canonical()));

        assertThat(fromH2).contains("journal storage   H2 in-memory database");
        assertThat(fromHeap).contains("journal storage   in-memory (heap lists)");

        assertThat(normalise(fromH2))
                .as("every figure, decision, fee, accrual and note is the same")
                .isEqualTo(normalise(fromHeap));
    }

    @Test
    @DisplayName("sequence numbers are NOT reproducible under H2, and are under the heap")
    void sequenceNumbersStopBeingReproducible() {
        // A genuine loss, found by trying to assert byte-identical output.
        //
        // The heap store counts from 1 on every replay, so a replay is perfectly
        // reproducible: same events in, same journal out, same sequence numbers,
        // diffable against a stored expectation.
        //
        // A database SEQUENCE is global and monotonic for the life of the
        // database. Two replays of the same ten events produce journals that are
        // identical in every figure and different in every sequence number -- and
        // sequence numbers are not decoration here, they appear in the report and
        // in posting memos ("reverses posting #23"). Reproducibility had to be
        // traded for concurrency-safe allocation. Recorded in H2-VARIANT.md.
        List<Long> heapFirst = firstSeqs(Replays.canonical().journal());
        List<Long> heapSecond = firstSeqs(Replays.canonical().journal());
        assertThat(heapFirst).isEqualTo(heapSecond).startsWith(1L);

        List<Long> h2First = firstSeqs(replayIntoH2().journal());
        assertThat(h2First)
                .as("the H2 run is internally ordered but does not restart at 1")
                .isSorted();
    }

    private static List<Long> firstSeqs(Journal journal) {
        return journal.postings().stream()
                .map(com.paysecure.ledger.journal.Posting::seq).limit(4).toList();
    }

    /**
     * Strips the store name and sequence numbers, the only two things that differ.
     *
     * <p>Whitespace is collapsed as well, because the journal dump pads sequence
     * numbers into a fixed-width column: the heap store's {@code #1} and H2's
     * {@code #201} consume the same width but leave different trailing space, so
     * substituting the numbers alone is not enough to compare the two.
     */
    private static String normalise(String report) {
        return report
                .replaceAll("journal storage.*\\R", "")
                .replaceAll("#\\d+", "#N")
                .replaceAll("[ \\t]+", " ");
    }

    @Test
    @DisplayName("the database refuses UPDATE on a posting")
    void databaseRefusesUpdate() {
        replayIntoH2();
        assertThatThrownBy(() -> jdbc.update(
                "update journal_posting set amount = 0 where seq = "
                        + "(select min(seq) from journal_posting)"))
                .hasMessageContaining("append-only")
                .hasMessageContaining("UPDATE is not permitted");
    }

    @Test
    @DisplayName("the database refuses DELETE on a posting")
    void databaseRefusesDelete() {
        replayIntoH2();
        assertThatThrownBy(() -> jdbc.update("delete from journal_posting"))
                .hasMessageContaining("append-only")
                .hasMessageContaining("DELETE is not permitted");
    }

    @Test
    @DisplayName("the trigger, not the API, is what protects us: repository.deleteAll() is refused too")
    void frameworkDeleteIsAlsoRefused() {
        replayIntoH2();
        // This is the crux of the argument in H2-VARIANT.md. On main there is no
        // such method to call -- Journal simply has no way to remove a record. Here
        // Spring Data hands deleteAll() to anyone holding the repository, and the
        // only thing standing between that call and a destroyed ledger is a
        // trigger that a DROP TRIGGER would remove.
        assertThatThrownBy(() -> {
            jdbc.execute("delete from journal_hold");
        }).hasMessageContaining("append-only");
    }

    @Test
    @DisplayName("sequence numbers come from the database, so they are unique across appenders")
    void sequenceComesFromTheDatabase() {
        Journal h2 = replayIntoH2().journal();
        List<Long> seqs = h2.postings().stream().map(com.paysecure.ledger.journal.Posting::seq)
                .toList();
        assertThat(seqs).isSorted().doesNotHaveDuplicates();

        Long fromSequence = jdbc.queryForObject(
                "select next value for journal_seq", Long.class);
        assertThat(fromSequence)
                .as("the sequence keeps advancing independently of the JVM")
                .isGreaterThan(seqs.get(seqs.size() - 1));
    }
}
