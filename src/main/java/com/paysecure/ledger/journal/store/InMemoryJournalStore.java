package com.paysecure.ledger.journal.store;

import com.paysecure.ledger.journal.Accrual;
import com.paysecure.ledger.journal.Capitalisation;
import com.paysecure.ledger.journal.DayClose;
import com.paysecure.ledger.journal.Decision;
import com.paysecure.ledger.journal.FeeAssessment;
import com.paysecure.ledger.journal.HoldRecord;
import com.paysecure.ledger.journal.Posting;

import java.util.ArrayList;
import java.util.List;

/**
 * Eight lists on the JVM heap. The default store, and the only one on {@code main}.
 *
 * <p>Every accessor returns an unmodifiable copy, so a caller holding a read view
 * cannot reach the store even by accident.
 */
public final class InMemoryJournalStore implements JournalStore {

    private final List<Posting> postings = new ArrayList<>();
    private final List<HoldRecord> holds = new ArrayList<>();
    private final List<Decision> decisions = new ArrayList<>();
    private final List<FeeAssessment> feeAssessments = new ArrayList<>();
    private final List<Accrual> accruals = new ArrayList<>();
    private final List<Capitalisation> capitalisations = new ArrayList<>();
    private final List<DayClose> dayCloses = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();

    private long nextSeq = 1;

    @Override
    public long nextSequence() {
        return nextSeq;
    }

    @Override
    public long allocateSequence() {
        return nextSeq++;
    }

    @Override
    public void add(Posting posting) {
        postings.add(posting);
    }

    @Override
    public void add(HoldRecord hold) {
        holds.add(hold);
    }

    @Override
    public void add(Decision decision) {
        decisions.add(decision);
    }

    @Override
    public void add(FeeAssessment assessment) {
        feeAssessments.add(assessment);
    }

    @Override
    public void add(Accrual accrual) {
        accruals.add(accrual);
    }

    @Override
    public void add(Capitalisation capitalisation) {
        capitalisations.add(capitalisation);
    }

    @Override
    public void add(DayClose dayClose) {
        dayCloses.add(dayClose);
    }

    @Override
    public void addNote(String note) {
        notes.add(note);
    }

    @Override
    public List<Posting> postings() {
        return List.copyOf(postings);
    }

    @Override
    public List<HoldRecord> holds() {
        return List.copyOf(holds);
    }

    @Override
    public List<Decision> decisions() {
        return List.copyOf(decisions);
    }

    @Override
    public List<FeeAssessment> feeAssessments() {
        return List.copyOf(feeAssessments);
    }

    @Override
    public List<Accrual> accruals() {
        return List.copyOf(accruals);
    }

    @Override
    public List<Capitalisation> capitalisations() {
        return List.copyOf(capitalisations);
    }

    @Override
    public List<DayClose> dayCloses() {
        return List.copyOf(dayCloses);
    }

    @Override
    public List<String> notes() {
        return List.copyOf(notes);
    }

    @Override
    public String describe() {
        return "in-memory (heap lists)";
    }
}
