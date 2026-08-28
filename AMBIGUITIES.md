# AMBIGUITIES.md

Every ambiguity found in the brief, how it was resolved, and what the alternative
would have cost.

Two of these are consequential enough that both readings are implemented as
configuration flags and every figure they produce is pinned by
`AmbiguityResolutionTest` — A4 and A9. The numbers quoted below come from those
tests, not from prose.

The four resolution combinations, for reference:

| | retro fees | retro interest | ACC-001 fees | ACC-001 interest | ACC-001 final | ACC-002 interest |
|---|---|---|---|---|---|---|
| **A (chosen)** | on | on | days 2, 4, 5 | 0.93 | **390.93** | 0.008 |
| B | on | off | days 2, 4, 5 | 0.81 | 390.81 | 0.004 |
| C | off | on | day 5 | 1.01 | 441.01 | 0.008 |
| D | off | off | day 5 | 0.83 | 440.83 | 0.004 |

---

## Dates and ordering

### A1 — "Day" has no wall clock

The brief gives days as ordinals 1–6 with no dates, no timezone and no day-end
cut-off time.

**Resolved:** days stay abstract integers. No calendar, no clock, no timezone
anywhere in the core. Inventing one would add a class of bugs — which side of
midnight, whose midnight, what happens to an event at 23:59:59 — for no
requirement. A real deployment would need a cut-off rule; this core would take it
as one more bound property.

### A2 — Two date axes, easily conflated

Every event carries both a day it is presented and a value date. For most events
they coincide; for E7 they do not (presented day 5, value date day 2), and for E9
they do not either.

**Resolved:** `presentedDay` and `valueDate` are separate fields on every event
and every posting, and nothing in the core computes one from the other. Closing
balances filter on value date; fee assessment records both. This is the single
most load-bearing decision in the model — collapse the two and criterion 1 becomes
unanswerable.

### A3 — The stream is not in day order

E9 is presented on day 6 and E10 on day 5, so the brief hands over a day-5 event
*after* a day-6 event. Is that a typo to tidy up, or a case to handle?

**Resolved:** handle it. The brief says "replayed in this order", so the stream is
consumed as given and E10 is treated as a **late arrival** — applied, dated as the
brief dates it (presented day 5, value date day 5), and flagged in the journal's
notes.

Sorting the stream was implemented first and abandoned (see REJECTED.md). It cost
nothing to do it properly, because the day close re-sweeps the whole window and
interest is derived from final balances: the same machinery that handles E7's
backdating handles E10's late arrival with no special repair path. It also
surfaced a real difference — see A9, where the late arrival is what decides the
question.

### A4 — Can a day that has already closed be assessed a fee? ★ consequential

The overdraft rule says a fee is assessed "when that day's closing ledger balance
(all entries with value_date ≤ that day) is negative". The parenthetical defines
the balance as a value-date sum — which, in an append-only ledger, is a function of
what has been appended so far. E7 arrives on day 5 and retroactively pushes days 2,
4 and 5 below zero. Days 2 and 4 have already closed.

**Resolved: yes, re-assess.** The closing balance is a property of the ledger, not
a snapshot taken once and forgotten. The sweep re-examines every day in the window
at each close, and a day can only ever draw one fee.

Criterion 1 forces this reading, incidentally: it asks for "the Day 2 closing
ledger balance, evaluated at end of Day 5", which is only a meaningful question if
a closed day's balance can be re-evaluated at all.

**Cost of the alternative** (`retro-fee-assessment: false`, columns C/D above): the
day-2 and day-4 overdrafts are never noticed. ACC-001 draws one fee instead of
three and ends the window AED 50.08 better off. Note that *neither* reading
produces acceptance criterion 2's "exactly one fee, on day 2" — see REJECTED.md.

### A5 — Value date of a retroactively discovered fee

"Booked with value_date equal to the day assessed." When a day-2 overdraft is
discovered on day 5, is "the day assessed" day 2 or day 5?

**Resolved:** day 2 — the day *being* assessed. Both are recorded: `valueDate` is
the overdrawn day, `presentedDay` is the day the sweep ran, and
`FeeAssessment.isRetroactive()` reports when they differ.

Dating it day 5 instead would be wrong twice: the day-2 overdraft would leave no
trace on day 2, and day 5 would carry two fees while the rule says once per day.

---

## Fees

### A6 — Does a day's fee count toward its own negativity test?

A fee is a posting with a value date, so it is part of the closing balance of the
day it is dated into. Does the test that triggers it include it?

**Resolved:** no. The test is taken on the balance **before** that day's own fee.
Otherwise a fee would help justify itself, and with the once-per-day cap removed it
would recurse.

The **cross-day** cascade is real and is applied: a day-2 fee genuinely lowers day
3, which is why the sweep runs ascending to a fixpoint. On this stream day 3 lands
at AED +5.00 — see NUMBERS.md §1 for how close that is to changing the answer.

### A7 — Does a reversal claw back a fee already assessed?

E9 reverses E7, and the days E7 made negative become solvent again. The fees have
already been booked.

**Resolved:** no claw-back. The ledger is append-only, the brief defines no
fee-reversal event, and no rule says a reversal should unwind a fee. The AED 75.00
stands.

This is the resolution the deliberately failing test measures, and it is the one
I am least comfortable with — which is exactly why it is a failing test rather
than a paragraph. Full reasoning in `KnownFailureTest` and REJECTED.md.

### A8 — Fee before or after interest at the day close?

Both are booked at a day close. Which order?

**Resolved:** fees first, then interest, because a fee is part of the closing
balance an accrual runs on. The order turns out to be **provably immaterial**: a
fee exists only on a negative day, interest accrues only on a positive one, so the
two can never touch the same day. Chosen deliberately rather than left to
accident — the proof depends on "positive balances only", and if that rule ever
changed the order would start to matter.

---

## Interest

### A9 — Are earlier days' accruals recomputed when a backdated entry changes them? ★ consequential

Day 2's closing balance changes twice after day 2 has closed — once when E7 lands,
once when E9 reverses it. Is day 2's accrual recomputed, or fixed at its close?

**Resolved: recomputed from the settled ledger.** Consistent with A4: if the fee
rule reads a day's closing balance as a live property of the ledger, the interest
rule cannot read it as a snapshot.

**The number that decided it:** E10 reaches the core after day 5 has closed. Under
the observed-basis reading, day 5's ACC-002 basis is BHD 0.000 — the credit had not
arrived yet — so the account is credited BHD 0.004 instead of BHD 0.008. **A full
day of a customer's interest disappears, and nothing flags it.** A rule that loses
money on late arrival is not a rule, it is a bug with documentation.

**Cost of the alternative** (`retro-interest-recompute: false`, columns B/D): ACC-001
capitalises AED 0.81 instead of AED 0.93; ACC-002 BHD 0.004 instead of BHD 0.008.

### A10 — What is day 6's accrual basis, before or after capitalisation?

Day 6's accrual is computed on day 6's closing balance, and the capitalisation
credit is itself value dated day 6.

**Resolved:** the basis is the day-6 closing balance **before** capitalisation.
Otherwise the figure defines itself. All accruals for all accounts are computed
first, then all capitalisations are booked, so no account's accrual can see
another's credit either.

### A11 — Simple or compounding within the window?

**Resolved:** simple. "Accruals capitalize as a single credit at end of Day 6"
settles it — un-capitalised accruals are not part of any day's balance, so they
cannot compound. Accruals are derived records; only the capitalisation is a posting.

### A12 — Does a zero balance accrue, or attract a fee?

"Positive balances only" for interest; "negative" for the fee. Zero is neither.

**Resolved explicitly:** zero accrues nothing and draws no fee. ACC-002 sits at
exactly BHD 0.000 for four days, so this is not hypothetical — it is asserted in
`ReplayEngineTest.zeroIsNeitherPositiveNorNegative`.

### A13 — What *is* the capitalised total?

Two natural definitions: the sum of the rounded daily accruals, or the rounded sum
of the exact ones. On this stream they differ — AED 0.93 against AED 0.92.

**Resolved:** the total **is** the sum of the rounded daily accruals. The brief
makes "the rounded daily accruals must sum exactly to the capitalized total"
non-negotiable, and that identity holds by construction only under this
definition. `round(Σ exact)` is still computed and reported beside the total
whenever they disagree, so the divergence is visible rather than hidden.

Acceptance criterion 8 proposes discarding the difference. Refused — see
REJECTED.md.

### A14 — Rounding mode

Never stated. **Resolved:** HALF_UP, pinned as one constant. Immaterial on this
run (no figure is a tie) but pinned rather than defaulted. NUMBERS.md §5 shows the
case that would expose the difference.

---

## Amounts and precision

### A15 — "Three equal instalments" is unsatisfiable

BHD 10.000 is 10 000 fils and 10 000 is not divisible by three. No three equal BHD
amounts sum to 10.000.

**Resolved:** the total is preserved and the equality is sacrificed, because
preserving the total is the only non-negotiable. Largest-remainder split with the
residual fils to the earliest instalment: 3.334 / 3.333 / 3.333. Three separate
postings, one credit event.

Acceptance criterion 7 sacrifices the total instead. Refused — see REJECTED.md.

### A16 — Does a booked debit face the available-balance test?

The brief states the available-balance rule for authorizations. E7 is a booked
debit of AED 620.00 against an account holding AED 465.00.

**Resolved:** no test. The gate is specified for authorizations only, and booked
movements post unconditionally. E7 therefore overdraws the account — which is
precisely why an overdraft fee exists as a concept. Had debits been gated, E7
would have been declined, no fee would ever be assessed, and half the brief would
be unreachable.

### A17 — Which ledger balance does the availability test use?

"Available balance — ledger balance minus active holds." As of when?

**Resolved:** as of the day the authorization is presented — today's ledger
balance, not a sum over all future value dates. Available balance is a statement
about now. Immaterial on this stream (nothing is forward-dated), so the choice is
recorded rather than demonstrated.

Related: the test is applied to the balance **after** the hold ("remains at or
above zero after the hold is applied"), and the boundary is inclusive. See
NUMBERS.md §8.

---

## Authorizations, settlements, reversals

### A18 — Does a partial settlement release the whole hold?

Auth-A holds AED 200.00 and settles for AED 185.00. Discharge the authorization
entirely, or release only AED 185.00 and keep AED 15.00 held?

**Resolved:** full discharge, as the single-settlement default. Shown immaterial
rather than assumed so: with the flag off, AED 15.00 stays held to the end of the
window and not one balance, fee or accrual changes, and Auth-B is declined either
way. `AmbiguityResolutionTest.partialHoldReleaseIsImmaterialHere`.

### A19 — Is a settlement re-tested against available balance?

**Resolved:** no. The funds were committed when the authorization was approved.
Re-testing at settlement would let an account whose balance has since moved refuse
money it had already promised — which is the whole point of a hold.

### A20 — The fee is AED but ACC-002 is BHD

The overdraft fee is fixed in AED; ACC-002 is a BHD account; no FX rate exists
anywhere in the brief.

**Resolved:** refuse. `FeeCurrencyUnsupportedException` rather than an invented
rate, an AED posting into a BHD account, or a silently skipped fee. ACC-002 never
closes negative in the six-day window, so this never fires — but the gap is real,
and a test drives a BHD account negative to prove the refusal happens.

### A21 — Reversal value date

E9 states value date day 2, which matches E7's. What if a reversal's stated value
date disagreed with the original's?

**Resolved:** the stated value date wins and the discrepancy is recorded as a
note, rather than being silently corrected to the original's. Not exercised by
this stream.

### A22 — Auth-B is "never settled" — but is it ever approved?

The brief notes Auth-B is never settled inside the window, which reads as though
it were an approved authorization awaiting settlement.

**Resolved:** it is never approved. Available balance on day 5 is already AED
−155.00 before any hold is considered, so no hold of any size passes the test.
Auth-B does not exist as an authorization at all — no hold record, nothing to
expire, nothing to settle. Consistent with the brief's note, but for a stronger
reason than the note implies.

No authorization-expiry rule is given, incidentally. Since Auth-B holds nothing,
the question never arises here; a real system needs the rule.

---

## The record itself

### A23 — Are refused events part of "the ledger"?

The append-only rule says no event record is ever mutated or deleted. A rejected
settlement creates no posting — is it a record at all?

**Resolved:** yes. Every replayed event gets a `Decision` record in the
append-only stream, including the refusals, with a reason code and an explicitly
empty list of postings. That is what makes criterion 4's "the funds must not leave
the account" **checkable** rather than merely asserted: the refusal is in the
record, and the absence of movement is a fact about it.

### A24 — Is a declined authorization an error?

**Resolved:** no. A decline is a correct outcome of a correctly applied rule, so
it is reported under authorization states with the arithmetic that produced it. An
*error* is an event the core could not process at all — E6 is the only one.

### A25 — Opening balances: posting or field?

**Resolved:** explicit day-0 postings of AED 0.00 and BHD 0.000. Both are zero and
therefore invisible in every total, but they exist so that "closing balance = sum
of postings with value_date ≤ D" needs no special case for day 1. Day 0 sits
outside the reported window.

### A26 — Should a zero capitalisation credit be booked?

If an account accrued nothing, book a zero credit or none?

**Resolved:** always book it, one per account. Keeps "exactly one capitalisation
posting per account, value dated day 6" a testable invariant instead of a
conditional one. Does not arise on this stream — both accounts accrue something.

### A27 — Where does the sequence number come from?

**Resolved:** one counter shared across all seven record streams, so postings,
holds, decisions and assessments interleave in a single total order. This is why
sequence numbers in the journal dump have gaps — the missing numbers are hold and
decision records. It is what lets a query ask "what did the ledger look like at
sequence N" across every kind of record at once, which is how the point-in-time
assertions in `AcceptanceCriteriaTest` are written.
