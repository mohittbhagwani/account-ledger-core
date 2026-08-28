package com.paysecure.ledger.journal.store;

import com.paysecure.ledger.journal.Accrual;
import com.paysecure.ledger.journal.Capitalisation;
import com.paysecure.ledger.journal.DayClose;
import com.paysecure.ledger.journal.Decision;
import com.paysecure.ledger.journal.FeeAssessment;
import com.paysecure.ledger.journal.HoldRecord;
import com.paysecure.ledger.journal.Posting;

import java.util.List;

/**
 * Where the journal's records physically live.
 *
 * <p>Extracted so that the append-only discipline, the value-date folding and
 * every balance query stay in {@link com.paysecure.ledger.journal.Journal},
 * independent of storage. Two implementations exist:
 *
 * <ul>
 *   <li>{@link InMemoryJournalStore} -- eight lists on the heap. The default, and
 *       what {@code main} uses exclusively.
 *   <li>{@code JpaJournalStore} -- H2 behind Spring Data JPA, on this branch only.
 * </ul>
 *
 * <p><b>Note what the interface does not have.</b> There is no {@code update},
 * no {@code remove}, no {@code delete} and no {@code clear}. A store cannot offer
 * mutation because the interface gives it nowhere to put it. That is the whole
 * point of the abstraction, and it is the property the H2 variant has to work to
 * keep -- see H2-VARIANT.md.
 */
public interface JournalStore {

    /** The sequence number the next appended record will receive. */
    long nextSequence();

    /** Take the next sequence number. Monotonic, shared across every stream. */
    long allocateSequence();

    void add(Posting posting);

    void add(HoldRecord hold);

    void add(Decision decision);

    void add(FeeAssessment assessment);

    void add(Accrual accrual);

    void add(Capitalisation capitalisation);

    void add(DayClose dayClose);

    void addNote(String note);

    List<Posting> postings();

    List<HoldRecord> holds();

    List<Decision> decisions();

    List<FeeAssessment> feeAssessments();

    List<Accrual> accruals();

    List<Capitalisation> capitalisations();

    List<DayClose> dayCloses();

    List<String> notes();

    /** Human-readable name, for the report header. */
    String describe();
}
