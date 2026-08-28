package com.paysecure.ledger.journal.store.jpa;

import com.paysecure.ledger.journal.Accrual;
import com.paysecure.ledger.journal.Capitalisation;
import com.paysecure.ledger.journal.DayClose;
import com.paysecure.ledger.journal.Decision;
import com.paysecure.ledger.journal.FeeAssessment;
import com.paysecure.ledger.journal.HoldRecord;
import com.paysecure.ledger.journal.Posting;
import com.paysecure.ledger.journal.store.JournalStore;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * H2-backed journal storage, on this branch only.
 *
 * <p>Semantically equivalent to {@link com.paysecure.ledger.journal.store.InMemoryJournalStore}:
 * the same 65 tests pass against both, and the replay produces byte-identical
 * output. What differs is everything around it, and H2-VARIANT.md is the honest
 * accounting of that.
 *
 * <p>Two things to notice in the code below.
 *
 * <p><b>Every read is a query.</b> The fee sweep folds value dates repeatedly and
 * the report folds them again, so a replay that touched eight heap lists now issues
 * hundreds of SELECTs over sixteen rows. Irrelevant at this size, and the reason a
 * real deployment would need balance snapshots rather than folding from zero.
 *
 * <p><b>Sequence allocation moved into the database.</b> {@code select next value
 * for journal_seq} rather than {@code nextSeq++}, so two processes appending
 * concurrently cannot collide. This is the one thing the H2 variant does strictly
 * better than the heap, and it only matters once there is more than one appender --
 * which the brief does not have.
 */
@Component
@Transactional
public class JpaJournalStore implements JournalStore {

    private final PostingRepo postings;
    private final HoldRepo holds;
    private final DecisionRepo decisions;
    private final FeeAssessmentRepo feeAssessments;
    private final AccrualRepo accruals;
    private final CapitalisationRepo capitalisations;
    private final DayCloseRepo dayCloses;
    private final NoteRepo notes;

    private long lastAllocated = 0;

    public JpaJournalStore(PostingRepo postings,
                           HoldRepo holds,
                           DecisionRepo decisions,
                           FeeAssessmentRepo feeAssessments,
                           AccrualRepo accruals,
                           CapitalisationRepo capitalisations,
                           DayCloseRepo dayCloses,
                           NoteRepo notes) {
        this.postings = postings;
        this.holds = holds;
        this.decisions = decisions;
        this.feeAssessments = feeAssessments;
        this.accruals = accruals;
        this.capitalisations = capitalisations;
        this.dayCloses = dayCloses;
        this.notes = notes;
    }

    @Override
    public long nextSequence() {
        // A peek, not an allocation. Reflects what this store has handed out; it
        // does not consume a sequence value, because doing so would leave gaps.
        return lastAllocated + 1;
    }

    @Override
    public long allocateSequence() {
        long seq = postings.nextSeq();
        lastAllocated = seq;
        return seq;
    }

    @Override
    public void add(Posting posting) {
        postings.save(JournalMapper.toEntity(posting));
    }

    @Override
    public void add(HoldRecord hold) {
        holds.save(JournalMapper.toEntity(hold));
    }

    @Override
    public void add(Decision decision) {
        decisions.save(JournalMapper.toEntity(decision));
    }

    @Override
    public void add(FeeAssessment assessment) {
        feeAssessments.save(JournalMapper.toEntity(assessment));
    }

    @Override
    public void add(Accrual accrual) {
        accruals.save(JournalMapper.toEntity(accrual));
    }

    @Override
    public void add(Capitalisation capitalisation) {
        capitalisations.save(JournalMapper.toEntity(capitalisation));
    }

    @Override
    public void add(DayClose dayClose) {
        dayCloses.save(JournalMapper.toEntity(dayClose));
    }

    @Override
    public void addNote(String note) {
        notes.save(new NoteEntity(allocateSequence(), note));
    }

    @Override
    public List<Posting> postings() {
        return map(postings.findAllByOrderBySeqAsc(), JournalMapper::toRecord);
    }

    @Override
    public List<HoldRecord> holds() {
        return map(holds.findAllByOrderBySeqAsc(), JournalMapper::toRecord);
    }

    @Override
    public List<Decision> decisions() {
        return map(decisions.findAllByOrderBySeqAsc(), JournalMapper::toRecord);
    }

    @Override
    public List<FeeAssessment> feeAssessments() {
        return map(feeAssessments.findAllByOrderBySeqAsc(), JournalMapper::toRecord);
    }

    @Override
    public List<Accrual> accruals() {
        return map(accruals.findAllByOrderBySeqAsc(), JournalMapper::toRecord);
    }

    @Override
    public List<Capitalisation> capitalisations() {
        // Needs the accrual table too, because Capitalisation holds real Accrual
        // objects rather than their ids. This join is what replaced a field.
        Map<Long, Accrual> bySeq = new LinkedHashMap<>();
        for (Accrual accrual : accruals()) {
            bySeq.put(accrual.seq(), accrual);
        }
        return capitalisations.findAllByOrderBySeqAsc().stream()
                .map(entity -> JournalMapper.toRecord(entity, bySeq))
                .toList();
    }

    @Override
    public List<DayClose> dayCloses() {
        return map(dayCloses.findAllByOrderBySeqAsc(), JournalMapper::toRecord);
    }

    @Override
    public List<String> notes() {
        return notes.findAllByOrderBySeqAsc().stream().map(NoteEntity::getText).toList();
    }

    @Override
    public String describe() {
        return "H2 in-memory database via Spring Data JPA (branch feat/h2-journal)";
    }

    private static <E, R> List<R> map(List<E> entities, Function<E, R> mapper) {
        return entities.stream().map(mapper).toList();
    }
}
