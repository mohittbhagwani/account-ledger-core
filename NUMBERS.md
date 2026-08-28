# NUMBERS.md

Every constant the core uses, where it lives, why it is that value — and what
would change if it were half, or double.

All of them are bound from one place, `src/main/resources/application.yml`, into
`LedgerProperties`. `SpringWiringTest.configurationBindsToDocumentedDefaults`
asserts the bound record equals `LedgerProperties.defaults()`, so this document,
the yml and the code cannot drift apart.

---

## 1. Overdraft fee — AED 25.00

`ledger.overdraft-fee: "25.00"`

Given by the brief. The interesting question is not why 25.00 but **what the value
is doing**, because on this event stream it sits AED 5.00 from a cliff edge.

A fee is itself a dated posting, so a day-2 fee lowers day 3. Day 3's closing
balance under the backdated debit is:

```
250.00 − 620.00 + 400.00 − F   =   30.00 − F
```

Day 3 goes negative when **F > 30.00**. So:

| Fee | Day-3 closing | Fees assessed | Total charged |
|-----|---------------|---------------|---------------|
| AED 12.50 (half) | +17.50 | days 2, 4, 5 | 37.50 |
| **AED 25.00** | **+5.00** | **days 2, 4, 5** | **75.00** |
| AED 30.00 | 0.00 (not negative) | days 2, 4, 5 | 90.00 |
| AED 30.01 | −0.01 | days 2, **3**, 4, 5 | 120.04 |
| AED 50.00 (double) | −20.00 | days 2, 3, 4, 5 | 200.00 |

**Halving it would not change the shape of the answer** — the same three days
draw fees, the customer simply pays AED 37.50. Doubling it changes the shape:
a fourth fee appears, because the fee cascade tips day 3 over. AED 25.00 is on the
safe side of that discontinuity with AED 5.00 to spare, which is why the
fixpoint sweep in `OverdraftFeeAssessor` matters at all — at this fee level it
converges after one pass, but the mechanism has to be there.

Verified by `ReplayEngineTest.feeCascadeIsRealButDoesNotChain`.

## 2. Overdraft fee currency — AED

`ledger.overdraft-fee-currency: AED`

Given, and it is a **gap in the brief**: ACC-002 is a BHD account and no FX rate
is supplied anywhere. Halving or converting is not available — there is nothing to
convert with.

The core refuses rather than guesses: if a fee would ever have to be charged to an
account in another currency, `FeeCurrencyUnsupportedException` is thrown. ACC-002
never closes negative in the six-day window, so it never fires on this stream, but
the gap is real and is reported rather than papered over. The alternatives were all
worse: invent a rate (fabricates a number), book AED into a BHD account (corrupts
the currency invariant), or silently skip the fee (gives one account a free
overdraft). `ReplayEngineTest.feeCurrencyMismatchIsRefused` drives a BHD account
negative and asserts the refusal.

## 3. Daily interest rate — 0.0004 (0.04% per day)

`ledger.daily-interest-rate: "0.0004"`

Given. Halving it to 0.02%/day is the one change that would make the run's output
**depend on the rounding mode**:

| Rate | ACC-001 day-2 accrual (basis AED 225.00) | Rounded |
|------|------------------------------------------|---------|
| **0.0004** | 0.0900 | 0.09 — exact, no tie |
| 0.0002 | **0.0450** | 0.05 half-up, **0.04** half-even |

At 0.04%/day not one of the twelve accruals in this run lands on a half-quantum
tie, so the result is rounding-mode independent. At 0.02%/day it is not. Pinned in
`MoneyAndAllocationTest.roundingIsExplicitAndHalfUp`.

There is also a floor below which BHD interest disappears entirely. ACC-002's
basis is BHD 10.000 and its quantum is 0.001, so an accrual needs a rate of at
least 0.0001 to round to anything at all:

| Rate | ACC-002 daily accrual | Rounded |
|------|-----------------------|---------|
| 0.0004 | 0.004000 | 0.004 |
| 0.0001 | 0.001000 | 0.001 |
| 0.00004 | 0.000400 | **0.000** — vanishes |

A rate an order of magnitude smaller would credit this account nothing for six
days while the arithmetic still ran cleanly. Worth knowing before anyone tunes it.

Also fixed by the brief and not chosen: the accrual is **simple**, not compounding
within the window, because accruals capitalise as a single credit at end of day 6.
The accrual basis therefore excludes un-capitalised interest.

## 4. Currency precision — AED 2 dp, BHD 3 dp

Hardcoded on the `Currency` enum: `AED(2)`, `BHD(3)`. Given by the brief and by
ISO 4217 — the Bahraini dinar's minor unit is the fils, one thousandth.

**Halving BHD's precision to 2 dp would erase the defect that acceptance criterion
7 gets wrong.** At 2 dp, BHD 10.00 is 1000 minor units, 1000 = 3 × 333 + 1, so the
split becomes 3.34 / 3.33 / 3.33 — still not three equal amounts, but the specific
figure 3.334 the criterion asserts stops existing at all. The residual question
survives; the evidence for it changes. The precision has to be the currency's own,
which is why it lives on the currency rather than as a global scale.

## 5. Rounding mode — HALF_UP

`Currency.ROUNDING = RoundingMode.HALF_UP`, one constant, applied at both explicit
rounding points (interest accrual, instalment allocation).

Not derived from the brief. HALF_EVEN would be the defensible alternative and is
what accountants often prefer for large populations, because it does not bias
upward. HALF_UP is chosen because retail interest posting conventionally rounds
away from zero in the customer's favour, and because "round half up" is what a
customer reading a statement expects.

**On this run the choice is immaterial** — no figure is a tie (see §3). It is
pinned anyway, explicitly, rather than inherited from a library default, because a
money system whose rounding depends on which `setScale` overload someone reached
for is a money system with a latent bug.

## 6. Instalment count — 3, and residual policy — EARLIEST

`ledger.instalment-residual: EARLIEST`. The count of 3 comes from E10.

The residual fils has to go somewhere. Both policies preserve the total exactly;
they differ only in which instalment is a fils larger:

| Policy | Split |
|--------|-------|
| **EARLIEST** | **3.334, 3.333, 3.333** |
| LATEST | 3.333, 3.333, 3.334 |

EARLIEST is chosen for two reasons. Front-loading the residual is the ordinary
consumer-credit convention — the first instalment absorbs the rounding, so the
final one is never the odd one out. And it makes the split a pure function of
(total, parts) with no dependence on iteration order, which is what lets
`MoneyAndAllocationTest.allocationIsValuePreservingGenerally` assert exact totals
across both currencies, seven part-counts and both policies.

## 7. Window — days 1 to 6, capitalisation on day 6

`ledger.first-day: 1`, `last-day: 6`, `capitalisation-day: 6`. Given.

Day numbers are abstract ordinals, not dates: no timezone, no cut-off time, no
calendar. Nothing in the brief requires one, and inventing a wall clock would add
a whole class of bugs (which side of midnight, whose midnight) for no gain. See
AMBIGUITIES.md A1.

Opening balances are booked as explicit **day 0** postings of AED 0.00 and BHD
0.000. Day 0 sits outside the reported window, so the invariant "closing balance =
sum of postings with value_date ≤ D" needs no special case for day 1. The postings
are zero and therefore invisible in every total, but they exist so the journal is
self-contained.

## 8. Available-balance threshold — at or above zero, inclusive

Hardcoded as `afterHold.isAtOrAboveZero()` in `ReplayEngine`.

Straight from the brief: "remains at or above zero after the hold is applied". The
boundary is **inclusive**, so a hold that lands exactly on zero is approved. Auth-A
lands on AED 50.00 and Auth-B on AED −245.00, so the canonical stream never
touches the boundary — `ReplayEngineTest.exactlyZeroIsApproved` pins it separately
with a synthetic account, because an off-by-one here would decline authorizations
that must be approved and nothing in the six-day window would catch it.

## 9. Fee assessment scope — the whole window, to a fixpoint

`ledger.retro-fee-assessment: true`, and the sweep runs days 1..closing-day
ascending until no new fee is booked.

Not a free choice — it is one of the two consequential ambiguities, documented at
AMBIGUITIES.md A4 with all four combinations costed in
`AmbiguityResolutionTest`. Setting it false is the "a closed day is closed"
reading: ACC-001 then draws one fee instead of three and ends the window at AED
441.01 instead of AED 390.93.

The fixpoint loop is a single ascending pass in practice, because a fee at day *d*
only lowers days ≥ *d* and the scan already recomputes each day fresh. The outer
loop is a cheap guard, and the "once per day per account" cap is what guarantees
termination.

## 10. Interest basis recomputation — from the settled ledger

`ledger.retro-interest-recompute: true`.

The other consequential ambiguity (AMBIGUITIES.md A9). Setting it false freezes
each day's accrual at that day's close. The decisive number: E10 reaches the core
*after* day 5 has closed, so an observed-basis run credits ACC-002 BHD 0.004
instead of BHD 0.008 — **a full day of a customer's interest, lost silently, with
nothing to flag it.** That is what settled the choice.

## 11. Settlement hold release — full discharge

`ledger.settlement-releases-full-hold: true`.

A settlement of AED 185.00 against a AED 200.00 hold: discharge the whole
authorization, or release only what settled and keep AED 15.00 held for a possible
further settlement? Both are real card-scheme behaviours.

Full discharge is chosen as the single-settlement default. It is **immaterial to
every reported figure on this stream** — holds never touch ledger balance, and
Auth-B is declined either way — and `AmbiguityResolutionTest.partialHoldReleaseIsImmaterialHere`
proves that rather than assuming it: with the flag off, AED 15.00 stays held to the
end of the window and not one balance, fee or accrual changes.

## 12. Numbers that are not constants

Recorded because their absence is a decision:

- **No FX rate.** None is given; see §2. The core refuses to synthesise one.
- **No authorization expiry.** Auth-B is never settled, and no rule says when an
  unsettled hold lapses. Since Auth-B is declined it holds nothing, so the
  question never arises on this stream — but a real system needs the rule.
- **No overdraft limit.** Booked debits post unconditionally and can overdraw; the
  available-balance test gates authorizations only (AMBIGUITIES.md A16).
- **No fee-reversal policy.** The gap the failing test measures. See REJECTED.md.
