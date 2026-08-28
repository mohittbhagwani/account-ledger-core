package com.paysecure.ledger.journal.store.jpa;

import org.h2.api.Trigger;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Refuses UPDATE and DELETE inside the database.
 *
 * <p>On {@code main}, "no event record is ever mutated or deleted" is a fact about
 * the types: {@code Journal} has no mutator, records are immutable, read views are
 * copies. A table has no such property -- it accepts {@code UPDATE} and
 * {@code DELETE} from anyone with a connection, and the Java guarantee protects
 * only the paths that go through Java.
 *
 * <p>So the guarantee has to be rebuilt at the storage layer. This trigger is
 * attached BEFORE UPDATE and BEFORE DELETE on every journal table (see
 * schema.sql) and throws, which makes the refusal true for raw SQL as well as for
 * the application.
 *
 * <p>It is worth being clear that this is a <em>reconstruction</em> of something
 * that was free before, and a weaker one: a trigger can be dropped, and
 * {@code DROP TRIGGER} is not itself blocked. See H2-VARIANT.md.
 */
public class AppendOnlyTrigger implements Trigger {

    private String tableName;

    @Override
    public void init(Connection conn, String schemaName, String triggerName, String tableName,
                     boolean before, int type) {
        this.tableName = tableName;
    }

    @Override
    public void fire(Connection conn, Object[] oldRow, Object[] newRow) throws SQLException {
        String operation = newRow == null ? "DELETE" : "UPDATE";
        throw new SQLException(
                operation + " is not permitted on " + tableName
                        + ": the journal is append-only. Append a reversing or "
                        + "superseding record instead.",
                "45000");
    }

    @Override
    public void close() {
    }

    @Override
    public void remove() {
    }
}
