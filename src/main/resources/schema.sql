-- Runs AFTER Hibernate has created the tables
-- (spring.jpa.defer-datasource-initialization=true).
--
-- Two jobs, both of which exist only because the journal moved into a database.

-- 1. Sequence allocation belongs to the database now, not to a JVM field, so two
--    processes appending concurrently cannot hand out the same number. This is
--    the one thing the H2 variant does strictly better than the heap.
CREATE SEQUENCE IF NOT EXISTS journal_seq START WITH 1 INCREMENT BY 1;

-- 2. Rebuild append-only at the storage layer.
--
--    On main, "no event record is ever mutated or deleted" is a property of the
--    types: there is no mutating method to call. A table has no such property --
--    it accepts UPDATE and DELETE from anyone with a connection, and every
--    JpaRepository above ships delete(), deleteAll(), deleteById() and a save()
--    that will happily UPDATE.
--
--    These triggers make the refusal true again, including for raw SQL. It is a
--    weaker guarantee than the one it replaces: a trigger can be dropped, and
--    DROP TRIGGER is not itself blocked. See H2-VARIANT.md.
CREATE TRIGGER IF NOT EXISTS trg_posting_no_update BEFORE UPDATE ON journal_posting
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';
CREATE TRIGGER IF NOT EXISTS trg_posting_no_delete BEFORE DELETE ON journal_posting
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';

CREATE TRIGGER IF NOT EXISTS trg_hold_no_update BEFORE UPDATE ON journal_hold
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';
CREATE TRIGGER IF NOT EXISTS trg_hold_no_delete BEFORE DELETE ON journal_hold
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';

CREATE TRIGGER IF NOT EXISTS trg_decision_no_update BEFORE UPDATE ON journal_decision
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';
CREATE TRIGGER IF NOT EXISTS trg_decision_no_delete BEFORE DELETE ON journal_decision
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';

CREATE TRIGGER IF NOT EXISTS trg_fee_no_update BEFORE UPDATE ON journal_fee_assessment
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';
CREATE TRIGGER IF NOT EXISTS trg_fee_no_delete BEFORE DELETE ON journal_fee_assessment
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';

CREATE TRIGGER IF NOT EXISTS trg_accrual_no_update BEFORE UPDATE ON journal_accrual
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';
CREATE TRIGGER IF NOT EXISTS trg_accrual_no_delete BEFORE DELETE ON journal_accrual
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';

CREATE TRIGGER IF NOT EXISTS trg_cap_no_update BEFORE UPDATE ON journal_capitalisation
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';
CREATE TRIGGER IF NOT EXISTS trg_cap_no_delete BEFORE DELETE ON journal_capitalisation
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';

CREATE TRIGGER IF NOT EXISTS trg_close_no_update BEFORE UPDATE ON journal_day_close
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';
CREATE TRIGGER IF NOT EXISTS trg_close_no_delete BEFORE DELETE ON journal_day_close
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';

CREATE TRIGGER IF NOT EXISTS trg_note_no_update BEFORE UPDATE ON journal_note
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';
CREATE TRIGGER IF NOT EXISTS trg_note_no_delete BEFORE DELETE ON journal_note
    FOR EACH ROW CALL 'com.paysecure.ledger.journal.store.jpa.AppendOnlyTrigger';
