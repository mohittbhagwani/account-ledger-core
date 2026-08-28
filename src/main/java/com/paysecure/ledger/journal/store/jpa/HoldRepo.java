package com.paysecure.ledger.journal.store.jpa;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Authorization PLACE and RELEASE records.
 *
 * <p>Like every JpaRepository it also ships {@code delete}, {@code deleteAll},
 * {@code deleteById} and a {@code save} that will perform an UPDATE. On main the
 * storage layer has no mutating method at all; here the framework hands eight of
 * them to every caller, and only the database trigger stops them succeeding.
 */
public interface HoldRepo extends JpaRepository<HoldEntity, Long> {

    List<HoldEntity> findAllByOrderBySeqAsc();

}
