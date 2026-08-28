package com.paysecure.ledger.journal.store.jpa;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/**
 * The posting stream, and the owner of the shared sequence.
 *
 * <p>Like every JpaRepository it also ships {@code delete}, {@code deleteAll},
 * {@code deleteById} and a {@code save} that will perform an UPDATE. On main the
 * storage layer has no mutating method at all; here the framework hands eight of
 * them to every caller, and only the database trigger stops them succeeding.
 */
public interface PostingRepo extends JpaRepository<PostingEntity, Long> {

    List<PostingEntity> findAllByOrderBySeqAsc();

    /**
     * Sequence allocation moved into the database, so two processes appending
     * concurrently cannot hand out the same number. This is the one thing the H2
     * variant does strictly better than a JVM counter.
     */
    @Query(value = "select next value for journal_seq", nativeQuery = true)
    long nextSeq();
}
