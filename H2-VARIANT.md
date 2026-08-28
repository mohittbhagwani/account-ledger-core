# H2-VARIANT.md

**Branch `feat/h2-journal` only.** `main` has no database and no JPA.

This branch replaces the journal's eight heap lists with H2 behind Spring Data
JPA, so that "we could use H2" stops being an argument and becomes a measurement.

It works. 73 tests pass, the same 65 that pass on `main` plus 8 new ones, and the
rendered report is identical to the heap run once the store name and sequence
numbers are normalised out. So the question is not *can it* — it is *what does it
cost*, and the answer turned out to be more specific and more interesting than I
expected.

---

## How it is put together

```
JournalStore                        interface: 8 add methods, 8 read methods,
                                    sequence allocation. No update. No delete.
├── InMemoryJournalStore            eight ArrayLists          (main's only store)
└── jpa/JpaJournalStore             8 entities, 8 repositories (this branch)
```

`Journal` was refactored to take a store; everything else about it — value-date
folding, balance queries, hold folding, the append-only discipline — is unchanged
and storage-agnostic. That refactor landed in its own commit and passed all 65
tests with **zero test changes**, which is what makes the comparison fair.

Run it:

```bash
./mvnw test -Dtest=H2JournalStoreTest
```

---

## What got better

**Exactly one thing, and it does not matter here.**

**Sequence allocation is concurrency-safe.** `select next value for journal_seq`
replaces `nextSeq++`. Two processes appending to the same journal cannot hand out
the same sequence number. On `main` they could, and `main` gets away with it only
because there is exactly one appender.

That is a genuine improvement, and it is the whole of the credit column. It
becomes valuable the moment there is a second writer — which the brief does not
have.

---

## What got worse

### 1. Append-only stopped being free

This is the important one.

On `main`, *"no event record is ever mutated or deleted"* is a property of the
types. `Journal` has no `set`, `remove`, `update` or `clear`;
`AppendOnlyJournalTest.onlyAppendMutates` asserts that by reflection. There is no
method to call, so there is no code review to get right and no discipline to
maintain.

Put the journal in tables and that evaporates twice over:

- **The framework hands out mutators.** Every `JpaRepository` ships `delete`,
  `deleteAll`, `deleteById` and a `save` that performs `UPDATE`. Eight
  repositories, eight sets of them, available to anyone who autowires one.
- **The database accepts them.** A table takes `UPDATE` and `DELETE` from anyone
  with a connection. The Java guarantee, even if perfect, protects only the paths
  that go through Java.

So the guarantee had to be rebuilt at the storage layer: an `AppendOnlyTrigger`
attached `BEFORE UPDATE` and `BEFORE DELETE` on all eight tables, throwing
SQLState 45000. Four tests confirm raw SQL and framework calls are both refused.

**And it is still a weaker guarantee than the one it replaced.** A trigger is
runtime configuration, not a type. `DROP TRIGGER` is not blocked. On `main`,
violating append-only requires editing `Journal` and defeating a reflection test.
Here it requires one DDL statement from anyone with the `sa` password — and the
credentials are in `application.yml`.

Net: sixteen triggers, a compile-scope dependency on `org.h2.api`, and a
demonstrably weaker version of a property that previously cost nothing.

### 2. A mapper appeared, and with it a class of bug that could not exist

`JournalMapper` is ~200 lines whose entire job is reconstructing invariants the
type system used to hold. Every read has to:

- **reattach a currency to an amount.** SQL has no type for "amount and its
  currency", so `Money` becomes `DECIMAL(19,3)` plus `VARCHAR(3)`. Nothing in the
  schema says a BHD row cannot carry an AED code.
- **restore canonical scale.** `DECIMAL(19,3)` returns AED 250.00 as `250.000`.
  Every read goes through `Currency.exact` to put it back. `H2JournalStoreTest.everyDayMatches`
  asserts on `scale()`, not just value, because this is exactly the kind of thing
  that passes a value comparison and corrupts a report.
- **parse lists out of strings.** `Decision.postingSeqs` is `List<Long>` and
  becomes a comma-joined `VARCHAR`. The alternatives were `@ElementCollection`
  (two more tables joined for a field nobody queries) or array columns (not
  portable). Either way a typed list became text that can be malformed.
- **rehydrate an object graph by join.** `Capitalisation` holds real `Accrual`
  objects. A table holds their sequence numbers, and `capitalisations()` has to
  read the accrual table and look each one up. On the heap that relationship
  cannot be broken because it is the same objects; here it is a join that can come
  back short, so the mapper throws if a referenced accrual is missing.

None of these bugs are possible on `main`. The thing that is stored *is* the thing
the domain uses.

### 3. BigDecimal scale does not survive a DECIMAL column

The one I did not see coming.

The unrounded accruals have *different scales by design* — AED 250.00 × 0.0004 is
`0.100000` at scale 6, BHD 10.000 × 0.0004 is `0.0040000` at scale 7, and a zero
BHD basis produces scale 9. That scale is not decoration; it records how precise
the figure actually was.

A `DECIMAL` column has one fixed scale. Stored in `DECIMAL(38,12)` every accrual
returns at scale 12 and the report's "exact accrual" column silently changes on
every row.

So `AccrualEntity.exactAccrual` is a **`VARCHAR`**. A money system defeating its
own database's numeric type in order to keep a number intact is worth sitting
with for a moment.

### 4. Replays stopped being reproducible

Found by trying to assert the two reports were byte-identical, and failing.

The heap store counts from 1 on every replay, so a replay is perfectly
reproducible: same events in, same journal out, same sequence numbers, diffable
against a stored expectation.

A database `SEQUENCE` is global and monotonic for the life of the database. Two
replays of the same ten events produce journals identical in every figure and
different in every sequence number. And sequence numbers are not internal — they
appear in the report and inside posting memos (`"reverses posting #23"`).

Reproducibility was traded for concurrency-safe allocation. Pinned in
`H2JournalStoreTest.sequenceNumbersStopBeingReproducible`.

### 5. Replays stopped being isolated from each other

`JpaJournalStore` is a singleton over shared tables. On `main`, `new Journal(...)`
per replay makes two replays structurally incapable of contaminating each other —
which is what lets `AmbiguityResolutionTest` run four different configurations
side by side in one JVM and compare them.

Here every replay appends to the same tables. `H2JournalStoreTest` is
`@Transactional` so each test rolls back, and that is a test-harness workaround
for a property the heap store has for free. Worse: the obvious cleanup —
`DELETE FROM journal_posting` — is now blocked by our own trigger. Correct, and
inconvenient in a way that tells you the abstraction is fighting itself.

### 6. Smaller costs

- **A reserved word broke the schema.** `day` is reserved in SQL, so
  `AccrualEntity`, `CapitalisationEntity` and `DayCloseEntity` need
  `@Column(name = "accrual_day")` and friends. The storage layer began dictating
  vocabulary to the domain.
- **Nested repository interfaces are invisible to Spring Data.** Eight
  repositories had to become eight top-level files.
- **Every read is a query.** The fee sweep folds value dates repeatedly and the
  report folds them again, so a replay that touched eight lists now issues
  hundreds of SELECTs over sixteen rows. Irrelevant at this size, and precisely
  why a real deployment would need balance snapshots rather than folding from
  zero.
- **The brief's constraint is no longer machine-checked.** On `main`,
  `SpringWiringTest` asserts `getBeanNamesForType(DataSource.class)` is **empty** —
  a stray starter dependency fails the build. On this branch that assertion is
  inverted. That single flipped line is the most honest thing in the diff.

---

## Verdict

For the brief as written, `main` is the better engineering, and not because the
brief forbids a database. It is better because the central rule — append-only — is
*structurally impossible to violate* on `main` and merely *defended* here, and
because ~250 lines of entities and mapper exist to store sixteen rows that a
`List` held correctly for free.

H2 in-memory is also still a database: JDBC, a pool, a SQL dialect, transactions,
a schema. "No database" is not the same constraint as "no durable database".

**When this branch becomes the right answer:**

- **years of postings instead of six days** — folding a list from zero stops being
  viable; you want indexed value-date range scans plus periodic balance snapshots,
  and the fee sweep needs rewriting as a query rather than a loop;
- **more than one appender** — the DB sequence stops being a curiosity and becomes
  the reason to be there at all;
- **the journal must survive restart** — i.e. become an actual system of record,
  which is the honest reason to adopt persistence and is not what "in-memory H2"
  gives you;
- **auditors need ad-hoc queries over history** — SQL beats a Java API.

At that point the right shape is not this branch either. It is an insert-only
table with `UPDATE` and `DELETE` **revoked at the grant level** rather than
defended by a droppable trigger, `Money` as a domain-typed column pair with a
check constraint tying currency to account, and balance snapshots so folding is
bounded. That is a different design, not this one with the flags flipped.

**What this branch is for:** so the choice on `main` is a measured one. The
argument for keeping the journal in memory is stronger for having built the
alternative and counted what it costs.
