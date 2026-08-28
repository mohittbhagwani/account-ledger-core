package com.paysecure.ledger.journal.store.jpa;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * The disposition of every replayed event, refusals included.
 *
 * <p>Like every JpaRepository it also ships {@code delete}, {@code deleteAll},
 * {@code deleteById} and a {@code save} that will perform an UPDATE. On main the
 * storage layer has no mutating method at all; here the framework hands eight of
 * them to every caller, and only the database trigger stops them succeeding.
 */
public interface DecisionRepo extends JpaRepository<DecisionEntity, Long> {

    List<DecisionEntity> findAllByOrderBySeqAsc();

}
