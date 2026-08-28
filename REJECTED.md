# REJECTED.md

Criteria refused, with reasons, and approaches abandoned mid-build.

Every claim below is backed by an executable test. `AcceptanceCriteriaTest` gives
each criterion its own nested class; the four refused criteria are asserted **as
refuted** — the test states the claim, states what the ledger actually does, and
fails if the ledger ever starts agreeing with the criterion.

---

## Summary

| # | Criterion | Verdict |
|---|-----------|---------|
| 1 | Day-2 closing balance at end of day 5, before fees, is AED −370.00 | **Accepted** |
| 2 | E7 causes exactly one overdraft fee, on day 2 | **Rejected** |
| 3 | The day-4 settlement of Auth-A must be accepted | **Accepted** |
| 4 | A settlement naming an unknown authorization is rejected, funds stay | **Accepted** |
| 5 | If Auth-B is approved, its hold reduces available but not ledger balance | **Accepted as an invariant; its premise is false** |
| 6 | After E9, all balances and fees return to their pre-E7 values | **Rejected** |
| 7 | The three BHD instalments must each be BHD 3.334 | **Rejected** |
| 8 | If the rounded accruals do not sum to the capitalised total, the remainder is discarded | **Rejected** |

---

## Criterion 2 — REJECTED

> "E7 causes exactly one overdraft fee to be assessed, on Day 2."

**E7 causes three fees: days 2, 4 and 5, AED 75.00 in total.**

E7 is a debit of AED 620.00 presented on day 5 but value dated day 2. The
overdraft rule defines a day's closing balance as *all entries with value_date ≤
that day*, so a backdated debit does not only affect day 2 — it lowers every
subsequent day's closing balance too. Walking the window as the ledger stood at
the close of day 5, and remembering that a fee is itself a dated posting:

| Day | Closing balance seen by the sweep | Fee? |
|-----|-----------------------------------|------|
| 1 | 1200.00 − 950.00 = **+250.00** | no |
| 2 | 250.00 − 620.00 = **−370.00** | **yes** |
| 3 | −370.00 − 25.00 + 400.00 = **+5.00** | no |
| 4 | 5.00 − 185.00 = **−180.00** | **yes** |
| 5 | −180.00 − 25.00 = **−205.00** | **yes** |

Day 3 escapes by AED 5.00. See NUMBERS.md — an overdraft fee above AED 30.00
would have flipped it and produced a fourth fee.

**The criterion is not merely a debatable reading. It is wrong under both
readings of the fee rule.** The genuine ambiguity here is whether a day that has
already closed can be re-assessed when a backdated entry arrives (AMBIGUITIES.md
A4). Both answers refute the criterion:

- **Re-assess (our resolution):** fees on days 2, 4 and 5 → *three* fees.
- **Never revisit a closed day:** day 2 is never re-examined, so it never draws a
  fee at all; the only fee lands on day 5 → *one* fee, but **not on day 2**.

There is no interpretation of the stated rules under which E7 produces exactly
one fee dated day 2. Asserted in `Criterion2.falseUnderBothReadings`.

---

## Criterion 6 — REJECTED

> "After E9, all balances and fees return to their pre-E7 values."

**Neither the fees nor the balances return.** After E9 the account is AED 75.10
worse off than a world in which E7 had never happened.

**The fees do not return.** Three fees were assessed on day 5 and booked as
postings. The brief's own rule — "the ledger is append-only, no event record is
ever mutated or deleted" — leaves no mechanism to un-assess them, and the brief
supplies no fee-reversal event and no rule that a reversal should unwind a fee.
The AED 75.00 stands.

**The balances therefore do not return either.** Because the fees remain as dated
postings, every affected day settles below its pre-E7 level:

| Day | Pre-E7 world | After E7 and E9 | Difference |
|-----|--------------|-----------------|------------|
| 2 | 250.00 | **225.00** | −25.00 |
| 3 | 650.00 | **625.00** | −25.00 |
| 4 | 465.00 | **415.00** | −50.00 |
| 5 | 465.00 | **390.00** | −75.00 |
| 6 (with interest) | 466.03 | **390.93** | **−75.10** |

The pre-E7 column is not asserted from arithmetic — `Criterion6.comparedToTheCounterfactual`
replays the actual stream with E7 and E9 removed and compares. The AED 0.10 on
top of the AED 75.00 of fees is interest the fees suppressed: the fees lowered
the balances that days 2–6 accrued on, so capitalised interest came out at AED
0.93 instead of AED 1.03.

**A weaker version of the criterion would have been true**: *the ledger-balance
effect of E7 itself* is fully undone, because E9 appends a mirroring +620.00 at
the same value date. What is not undone is everything the system did in between
on the strength of E7. A reversal is a new event, not time travel.

This is also the subject of the deliberately failing test — see
`src/test/java/com/paysecure/ledger/KnownFailureTest.java` and the section at the
end of this document.

---

## Criterion 7 — REJECTED

> "The three BHD instalments in E10 must each be BHD 3.334."

**Three instalments of BHD 3.334 sum to BHD 10.002, not the BHD 10.000 that was
credited. The criterion fabricates BHD 0.002 out of nothing.**

BHD has three decimal places, so BHD 10.000 is 10 000 fils and 10 000 is not
divisible by three. *No* three equal BHD amounts sum to 10.000 — asserted by
brute force over every candidate in `Criterion7.noEqualSplitExists`. "Three equal
instalments" is unsatisfiable as written; something has to give, and the only
thing that must not give is the total.

What the core posts instead, by largest-remainder allocation with the residual
fils to the earliest instalment:

```
3.334 + 3.333 + 3.333 = 10.000
```

Three postings, one credit event, no value created and none lost. The residual
policy is configurable (`ledger.instalment-residual`) because which instalment
carries the extra fils is a real choice; the total is not.

---

## Criterion 8 — REJECTED

> "If the rounded daily interest accruals do not sum to the capitalized total,
> the remainder is discarded."

**Refused on two independent grounds.**

**First, it contradicts a rule the brief declares non-negotiable:** "the rounded
daily accruals must sum exactly to the capitalized total." A procedure that
discards a remainder is precisely a procedure under which they do not sum exactly.
The criterion describes a violation of the requirement it sits beneath.

**Second, discarding destroys customer money.** The premise is reachable on this
very stream. ACC-001's six daily accruals, rounded at AED 2 dp:

```
0.10 + 0.09 + 0.25 + 0.17 + 0.16 + 0.16  =  0.93     <- sum of rounded
0.1000 + 0.0900 + 0.2500 + 0.1660 + 0.1560 + 0.1560 = 0.9180
round(0.9180)                            =  0.92     <- rounded sum of exact
```

The two candidate definitions of the capitalised total differ by AED 0.01.
Discarding the difference would credit AED 0.92 and quietly keep a fils that
belongs to the account holder.

**The resolution:** the capitalised total is *defined* as the sum of the rounded
daily accruals. Then the mandated identity holds by construction, there is never a
remainder, and nothing can be discarded. `round(Σ exact)` is still computed, and
reported next to the total whenever the two disagree, so the divergence is
visible instead of hidden. See AMBIGUITIES.md A13.

Had the capitalised total been fixed independently, the correct handling would
still not be discarding: the residual quanta would be distributed back over the
accrual days by largest remainder — the same mechanism `Allocator` already uses
for instalments.

---

## Criterion 5 — ACCEPTED as an invariant, but its premise never holds

> "If Auth-B is approved, its hold reduces available balance but not ledger
> balance."

The invariant is **true and implemented**: a hold is not a posting. Holds live in
their own record stream and cannot enter a balance sum. Auth-A demonstrates it —
at the instant its hold was placed, ACC-001's ledger balance was AED 250.00 and
its available balance was AED 50.00.

But **Auth-B is never approved**, so the criterion is satisfied vacuously and
cannot serve as a test of anything. When E8 arrives on day 5, ACC-001's available
balance is already AED −155.00 *before* any hold is considered, because E7 posted
earlier that same day. The rule is "approved only if available balance remains at
or above zero after the hold is applied": −155.00 − 90.00 = −245.00. Declined. No
hold of any size could have been approved.

Worth stating because it is easy to misread: the brief's note that "Auth-B is
never settled inside the window" is consistent with this, but the reason is
stronger than the note suggests. Auth-B is not an approved authorization awaiting
settlement — it does not exist as an authorization at all.

`Criterion5.authBWouldHavePassedWithoutE7` shows the decline is E7's doing: with
E7 removed, available balance is AED 465.00 and Auth-B is approved.

---

## Approaches abandoned mid-build

**A mutable `Hold` object with a `status` field.** The obvious model: place a
hold, then set `status = SETTLED`. Abandoned on the first pass over the
append-only rule — an authorization's status *is* an event record, and mutating it
in place destroys the ability to reconstruct what available balance was at any
point in the sequence. Replaced by PLACE/RELEASE records folded on read, which is
what makes `Criterion5.holdTouchesAvailableOnly` able to ask "what was available
at sequence N" at all.

**Sorting the event stream by presented day before replay.** E9 is presented on
day 6 and E10 on day 5, so the stream hands over a day-5 event *after* a day-6
event. Sorting would have tidied that away. Abandoned: the brief says "replayed in
this order", and the inversion is not a typo — it is the late-arrival case, and it
is there to be handled. Replaying in the given order turned out to cost nothing,
because the day close re-sweeps the whole window and interest is derived from
final balances; the same machinery that handles E7's backdating handles E10's late
arrival with no special path. It also exposed a real difference: under an
observed-basis interest reading, E10's late arrival silently loses a full day of
BHD interest (AMBIGUITIES.md A9).

**Booking interest daily as six postings per account.** Abandoned twice over. The
brief says a single credit at end of day 6. And daily postings would compound into
the fee logic — each accrual would raise the following day's closing balance, and
every backdated entry would require reversing and reposting the accruals of the
days it touched. Accruals are now derived records; only the capitalisation is a
posting.

**Deriving overdraft fees at report time instead of booking them.** Tempting,
because it would make the known failing test pass: recompute fees from the settled
ledger and a reversed overdraft simply never appears. Abandoned because it is
circular. A fee is a dated posting that lowers subsequent days' closing balances,
so "recomputing fees from the balances" means recomputing the balances that the
fees changed. Day 3 sits AED 5.00 from flipping sign under exactly that recursion.
Fees have to be facts in the journal, not a view over it.

**Defining the capitalised total as `round(Σ exact accruals)`.** The natural
reading, and the first one implemented. Abandoned when the numbers came out: AED
0.92 against AED 0.93, breaking the brief's sum-exactly rule. Kept in the code as
`Capitalisation.roundedSumOfExact` purely so the divergence can be reported.

**`double` for money.** Never seriously entertained, but worth recording why:
0.0004 and 0.166 are not representable in binary floating point, and day 4's
accrual sits exactly on a rounding boundary at AED 0.1660. A float run is a
coin-flip on that figure. Every amount is `BigDecimal` behind a `Money` type that
refuses any value not exact at its currency's precision.

**A single hardcoded resolution for the two retro-assessment ambiguities.** The
first implementation just picked the value-date-true reading and moved on.
Abandoned in favour of configuration flags — not for runtime flexibility, but so
that `AmbiguityResolutionTest` can execute all four combinations and pin what each
one costs. "We chose reading A" is worth more when reading B is a number rather
than a paragraph.

---

## The deliberately failing test

`KnownFailureTest.noFeeSurvivesADayThatEndsSolvent` asserts a property most
reviewers would call obviously correct:

> no account is charged an overdraft fee for a day that, in the settled ledger,
> does not close negative.

It fails, three times over:

```
ACC-001 day 2: fee AED 25.00 stands, settled pre-fee balance AED 250.00
ACC-001 day 4: fee AED 25.00 stands, settled pre-fee balance AED 440.00
ACC-001 day 5: fee AED 25.00 stands, settled pre-fee balance AED 415.00
```

All three fees were correctly assessed against a genuinely negative balance on
day 5. E9 then reversed the debit that caused them, and the days became solvent
while the fees stayed booked.

This is the seam where the brief runs out. "Append-only, never mutated" and
"assessed when that day's closing balance is negative" are both non-negotiable,
and after a backdated debit is reversed they contradict each other. The honest
fix is a fee-reversal event with a stated policy on the interest those fees
suppressed — a business decision the brief does not make. Inventing that policy
and applying it silently would have moved AED 75.00 of a customer's money on an
assumption nobody asked for and nobody could see.

So the failure is left visible, priced at AED 75.10, and wired into
`run-tests.sh` phase 2, which fails the build if the test ever starts passing —
because that would mean the limitation had been changed without this document
catching up. The full reasoning, including the three candidate fixes ranked by how
much they should be trusted, is annotated inline in the test file.
