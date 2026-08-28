# account-ledger-core

> **You are on branch `feat/h2-journal`.** This branch replaces the in-memory
> journal with H2 behind Spring Data JPA, so the "why not just use H2" question
> can be answered with measurements instead of opinion. It works — 73 tests pass
> and the report is identical to the heap run — and
> **[H2-VARIANT.md](H2-VARIANT.md) is the honest accounting of what it costs.**
> Short version: append-only stops being free, and one thing gets genuinely
> better. `main` is the deliverable; `git checkout main`.

An in-memory, append-only account ledger core for a six-day event window.

Java 21, Spring Boot 3.5.4. **No web layer, no persistence, no UI, no database** —
the dependency list is `spring-boot-starter` and `spring-boot-starter-test`, and
nothing else. Spring is here for dependency injection and typed configuration
binding, so every constant in the core comes from one bound properties record
rather than being scattered as literals. The ledger lives entirely in memory for
the lifetime of one replay.

---

## Running it

Nothing to install beyond a JDK 21+. The Maven wrapper fetches the rest.

**Print the six-day report:**

```bash
./mvnw spring-boot:run
```

**Run the test suite:**

```bash
./run-tests.sh
```

That runs two phases and exits 0 only if both behave:

- **Phase 1** — the green suite, 65 tests. Must pass.
- **Phase 2** — `KnownFailureTest`. Must **fail**. It is deliverable #5, a test
  written deliberately against this design's own limitation. If it ever starts
  passing, the runner fails the build, because that would mean the limitation had
  been changed without the documentation catching up.

Individual phases: `./run-tests.sh 1`, `./run-tests.sh 2`.

Plain Maven works too — `./mvnw test` runs the green suite and excludes the known
failure; `./mvnw test -Dtest=KnownFailureTest` runs just the failure.

### In a container

```bash
docker build -t account-ledger-core:1.0.0 .
docker run --rm account-ledger-core:1.0.0
```

Identical output to the host run. No port to expose, no volume to mount, no
`docker compose` — it is a batch process that replays ten events, prints a report
and exits. The green suite runs during the image build, so an image cannot be
produced from a broken ledger.

The container is packaging, not architecture. It adds no database, no web layer
and no persistence unit, and it is not a route around the brief's constraints —
see [Why there is no database](#why-there-is-no-database).

---

## Reading the output

The report has six sections. The first two are the ones that matter, and they
**disagree with each other on purpose** — that disagreement is the substance of
the exercise.

### Phase 1 — Event replay, in stream order

The stream as it arrived, with each decision and the arithmetic behind it. This is
the ledger **as lived**: every figure is what was actually known at that moment.

```
  [ 8] E8   AUTHORIZATION Auth-B   ACC-001  90.00      vd d5  DECLINED
       ledger -155.00 - holds 0.00 - hold 90.00 = -245.00 < 0
       no hold placed, no postings created
```

Day closes are interleaved, showing what each close saw and what it booked:

```
       close of day 5:
         ACC-001  closing as observed AED -155.00  -> fee booked for day(s) [2, 4, 5], ...
```

Note `[2, 4, 5]` — a single close booking fees for two days that had already
closed. That is E7's backdated debit being discovered.

### Phase 2 — Per-day report, final ledger state

The same six days as the **settled** ledger has them: every posting with
`value_date ≤ that day`, after backdating and reversal have moved the figures.

```
ACC-001 -- AED (2 dp)
  day      closing         fee       holds   available     accrual
  d1        250.00          --        0.00      250.00        0.10
  d2        225.00       25.00      200.00       25.00        0.09
  d3        625.00          --      200.00      425.00        0.25
  d4        415.00       25.00        0.00      415.00        0.17
  d5        390.00       25.00        0.00      390.00        0.16
  d6        390.93          --        0.00      390.93        0.16
```

Read the two phases together. Day 2's closing balance is **AED 250.00** as day 2
was lived, **AED −370.00** when the fee sweep looked at it on day 5, and **AED
225.00** in the settled ledger — three different correct answers to "what was day
2's closing balance", depending on when you ask. A ledger with value dates has no
single answer, and the report refuses to pretend otherwise.

Below each table, the fees, authorization states and errors for each day:

```
  day 4
    fee    AED 25.00 value dated day 4, assessed on day 5 (RETROACTIVE)
           against a day-4 closing balance of AED -180.00 as the ledger stood on day 5
    auth   SETTLEMENT Auth-A SETTLED   (settled AED 185.00 against a AED 200.00 hold)
    ERROR  E6 SETTLEMENT Auth-Z REJECTED  UNKNOWN_AUTHORIZATION -- ...  [postings created: 0]
```

`[postings created: 0]` is the auditable form of "the funds must not leave the
account".

### Phase 3 — Interest accrual and capitalisation

Each day's basis, the exact product, and the rounded accrual — so what was rounded
away is visible rather than implied. Then the identity the brief makes
non-negotiable:

```
  sum of rounded daily accruals   0.10 + 0.09 + 0.25 + 0.17 + 0.16 + 0.16 = AED 0.93
  capitalised as a single credit   AED 0.93  value dated day 6
  identity check                   sum of rounded == capitalised total: PASS
  for comparison only              round(sum of exact accruals) = AED 0.92  <-- DIFFERS by AED 0.01
```

That divergence is why the capitalised total is *defined* as the sum of the rounded
accruals. See AMBIGUITIES.md A13 and REJECTED.md criterion 8.

### Phases 4–6

**Reconciliation** — the sum of every posting equals the closing balance, and the
record counts. **The journal** — every posting in sequence order; the gaps in the
sequence are hold and decision records sharing one counter. **Notes** — everything
the replay wanted to flag: retroactive assessments, the late arrival, the interest
definition divergence.

---

## What the six days do

| Event | Day | What it is | Outcome |
|-------|-----|------------|---------|
| E1, E2 | 1 | credit 1200.00, debit 950.00 | applied → AED 250.00 |
| E3 | 2 | Auth-A, hold 200.00 | **approved**, available 250.00 → 50.00 |
| E4 | 3 | credit 400.00 | applied → AED 650.00 |
| E5 | 4 | Auth-A settles 185.00 | **applied**, hold discharged |
| E6 | 4 | Auth-Z settles 180.00 | **rejected** — no such authorization, nothing moves |
| E7 | 5 | debit 620.00, **value dated day 2** | applied; overdraws days 2, 4 and 5 retroactively |
| E8 | 5 | Auth-B, hold 90.00 | **declined** — available already −155.00 |
| E9 | 6 | reverses E7 | applied as a mirroring posting; **the fees stay** |
| E10 | *5* | BHD 10.000 in three instalments | applied as 3.334 / 3.333 / 3.333 |

E10 is presented on day 5 but appears in the stream after day-6 event E9. That
inversion is in the brief and is handled as a late arrival, not sorted away.

Final positions: **ACC-001 AED 390.93**, **ACC-002 BHD 10.008**.

---

## Design in one page

**The journal is the system.** Seven append-only record streams — postings, holds,
decisions, fee assessments, accruals, capitalisations, day closes — sharing one
sequence counter. Every record is an immutable Java record. `Journal` has no
`set`, `remove`, `update` or `clear`; the only mutating verb is `append`, and every
read hands back an unmodifiable copy. `AppendOnlyJournalTest` checks this
structurally by reflection, because a behavioural test could only show that today's
code happens not to mutate anything.

**Balances are never stored.** They are folded from the posting stream through a
value-date filter, which is what makes a backdated ledger tractable: "day 2's
closing balance as the ledger stood at sequence N" is a query, not a stored
history.

**Nothing is edited, only added.** An authorization is not closed — a RELEASE
record is appended. A debit is not cancelled — a mirroring posting is appended and
the original stays, untouched, with its own sequence number. A fee is not
recalculated — it is assessed once and left standing. That last one has a cost,
and the cost is the failing test.

**Money cannot be got wrong quietly.** `Currency` carries its own precision (AED 2
dp, BHD 3 dp) and `Money` refuses any amount not exact at that precision rather
than rounding it. Rounding happens at exactly two places, both explicit at the
call site: interest accrual and instalment allocation. Currencies cannot be added.
No `double` anywhere.

**Configuration is one record.** Every constant is in `application.yml`, bound to
`LedgerProperties`. Two of those "constants" are ambiguity resolutions exposed as
switches, so the alternative reading is a number rather than an argument.

### Layout

```
src/main/java/com/paysecure/ledger/
  money/      Currency, Money, Allocator      -- precision and value-preserving splits
  account/    Account, AccountRegistry
  event/      LedgerEvent, EventStream         -- the canonical ten events
  journal/    Journal + seven record types     -- the append-only store
  engine/     ReplayEngine                     -- day advance, apply, close
              OverdraftFeeAssessor             -- once-per-day fixpoint sweep
              InterestAccountant               -- accrual and capitalisation
  report/     ReportBuilder, ReportRenderer    -- purely derived, stores nothing
  ReplayRunner                                 -- CommandLineRunner: replay and print
```

---

## Why there is no database

The brief forbids persistence and databases, and the reasonable next thought is
that an in-memory database like H2 would satisfy the spirit of that — it forgets
on shutdown, after all. It would not, for a reason that matters more than the
rule.

The central rule here is *"the ledger is append-only, no event record is ever
mutated or deleted."* Right now that is **structurally impossible to violate**:
`Journal` exposes no `set`, `remove`, `update` or `clear` method, every record is
an immutable Java record with final fields, and every read hands back an
unmodifiable copy. `AppendOnlyJournalTest.onlyAppendMutates` asserts this by
reflection, so the guarantee survives future edits by people who have not read
this file.

Put the journal in a table and that guarantee downgrades to a promise. A table
supports `UPDATE` and `DELETE`; append-only becomes "nobody has written that SQL
yet". Recovering a fraction of what the type system currently gives away for free
would take `REVOKE UPDATE, DELETE` grants or insert-only triggers.

H2 in-memory is also still a database — JDBC, a connection pool, a SQL dialect,
transaction boundaries, a schema. The brief says no database, not no durable
database. And it would buy nothing here: no concurrency, no durability
requirement, no query surface beyond folding value dates over sixteen postings.

**When a database would genuinely earn its place** — worth stating so this is not
just a defence of the status quo:

- the window stops being six days and becomes years of postings, at which point
  folding a list is no longer viable and you want indexed value-date range scans
  plus periodic balance snapshots;
- more than one process replays or appends concurrently;
- the journal has to survive restart, i.e. become an actual system of record;
- auditors need ad-hoc queries over history.

At that point the right shape is an insert-only table with `UPDATE` and `DELETE`
revoked, or a purpose-built event store — not an embedded database standing in for
a list.

---

## The rest of the documents

- **[NUMBERS.md](NUMBERS.md)** — every constant, why that value, and what halving
  or doubling it would do. The overdraft fee sits AED 5.00 from a cliff edge.
- **[AMBIGUITIES.md](AMBIGUITIES.md)** — 27 ambiguities and their resolutions. The
  two consequential ones are implemented both ways with all four outcomes costed.
- **[REJECTED.md](REJECTED.md)** — the four acceptance criteria refused, with
  reasoning, plus eight approaches abandoned mid-build and why.
- **[WORKLOG.md](WORKLOG.md)** — what happened, when, including the mistakes.

Four of the eight acceptance criteria are wrong: **2, 6, 7 and 8**. Criterion 5 is
a true invariant whose premise never holds. Each refusal is backed by a test that
fails if the ledger ever starts agreeing with the criterion.
