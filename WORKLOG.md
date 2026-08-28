# WORKLOG.md

One continuous session on **2026-08-28**, times in **IST (UTC+05:30)**.

The commit timestamps below are real and verifiable — `git log --date=iso-strict`
will reproduce them. The session ran about an hour end to end, so the elapsed
times are short; they are not padded to look like a longer engagement.

---

### 21:40 — Read the brief. Did the arithmetic before writing any code

Worked the whole six-day window out by hand first, on the reasoning that the
acceptance criteria could not be judged without knowing the real numbers, and that
starting to type before knowing them would mean discovering the interesting parts
by accident.

Three things fell out of that pass, and they shaped everything after it:

1. **E7 is the whole exercise.** A debit presented on day 5 with value date day 2
   pushes days 2, **4 and 5** below zero — not day 2 alone, because the closing
   balance is defined as a value-date sum and a backdated debit lowers every later
   day too. That makes acceptance criterion 2 wrong.
2. **Day 3 lands at AED +5.00** after the day-2 fee cascades into it. An overdraft
   fee above AED 30.00 would have flipped it and produced a fourth fee. Worth
   knowing that the given AED 25.00 sits that close to a discontinuity.
3. **The two definitions of the capitalised interest total disagree** — sum of
   rounded dailies AED 0.93 against rounded sum of exacts AED 0.92. So criterion 8
   is not just wrong in principle, its premise actually occurs here.

Also settled early: BHD 10.000 is 10 000 fils and 10 000 is not divisible by 3, so
"three equal instalments" is unsatisfiable and criterion 7 is arithmetically
false. And Auth-B is **declined**, not approved, which makes criterion 5's premise
vacuous.

### 21:44 — Started in Python. Wrong call

Wrote a `money.py` with a `Currency`/`allocate` module before the language had been
settled. Recorded here because it is the one piece of work that was thrown away
rather than refactored — see the next entry. The analysis carried over intact; only
the syntax was wasted.

### 21:45 — Pivot to Java Spring Boot on request

Deleted the Python and restarted the layout. Checked the toolchain before
committing to it, because a Spring Boot project that cannot resolve its
dependencies is not a deliverable:

- JDK 21.0.2 present
- no `mvn` or `gradle` on PATH, and no wrapper distribution cached
- `~/.m2` already held Spring Boot 3.5.4 and JUnit 5.12.2
- network reachable → fetched Maven 3.9.9

**Constraint noted immediately:** the brief forbids a web layer. So
`spring-boot-starter` only — no `spring-boot-starter-web`, no data starter, no
driver. Spring earns its place through DI and typed configuration binding, which is
what lets every constant live in one bound record for NUMBERS.md to describe. Added
`spring.main.web-application-type: none` as well, redundant but explicit, and a
test that asserts no `DataSource` and no `dispatcherServlet` bean exists.

### 21:46 — commit `b31fba7` — scaffold and money primitives

`Currency` carries its own exponent; `Money` refuses any amount not exact at that
precision rather than rounding it; `Allocator` does largest-remainder splitting.

Decided here that refusing is better than rounding on the way in. Rounding an
inbound amount is how value goes missing while every invariant still appears to
hold — the sum-of-postings check would pass over wrong numbers.

### 21:53 — commit `3849a1a` — the append-only core

The three decisions that took the longest:

**Holds as records, not objects.** First sketch was a `Hold` with a mutable
`status` field, which is the obvious model and directly violates "no event record
is ever mutated". Replaced with PLACE/RELEASE records folded on read. The payoff
showed up later: it is what lets a test ask "what was available balance at
sequence N".

**Fee assessment as a fixpoint sweep.** A fee is a dated posting, so a day-2 fee
lowers day 3, so the sweep has to iterate. It converges in one ascending pass at
AED 25.00 — but only because day 3 survives by AED 5.00, and the mechanism has to
be there regardless.

**Interest derived, not posted daily.** Accruals are records; only the
capitalisation is a posting. Posting daily would have compounded into the fee logic
and would have needed reversing every time a backdated entry changed an earlier
day's basis.

**Late arrival, not sorting.** E9 is day 6 and E10 is day 5, so the stream hands
over a day-5 event after a day-6 one. Sorting the stream was the first instinct and
was abandoned: the brief says "replayed in this order", and the inversion is the
case, not a typo. It cost nothing to handle properly — the day close already
re-sweeps the window and interest already derives from final balances — and it
turned out to be the fact that decided ambiguity A9.

### 21:58 — First full run. Every figure matched the hand-derivation

Fees on days 2, 4 and 5. Day-2 pre-fee basis AED −370.00. Accruals 0.10 / 0.09 /
0.25 / 0.17 / 0.16 / 0.16 summing to 0.93. Instalments 3.334 / 3.333 / 3.333.
Finals AED 390.93 and BHD 10.008.

**Found a real bug in the process:** the report header printed "AED 25.0". YAML
parses an unquoted `25.00` through a double, so the `BigDecimal` arrived with scale
1. Harmless for arithmetic — `Money` canonicalises the scale — but it would have
broken `properties.equals(defaults())`, and a config value silently losing its
scale in a money system is exactly the class of thing that bites later. Quoted the
decimals in the yml and left a comment saying why.

### 22:01 — commit `6681c3e` — 65 tests, and two bugs in my own tests

Two failures on the first run, both mine, both worth recording:

1. An assertion scanned *all* postings for AED 180.00 and hit a BHD posting →
   `CurrencyMismatchException`. The type system catching a test bug is the type
   system doing its job.
2. `authBIsDeclined` asserted that available balance was negative — and read it
   from the **final** ledger, where it is **+390.00**, because E9's reversal has
   since landed. The decline was taken against AED −155.00 on day 5.

The second one is the exact confusion this whole design exists to prevent, and I
walked into it in my own test suite. Fixed by evaluating at the decision's own
sequence number, and the corrected test now carries a comment saying that a
decision correct on day 5's information does not become wrong because the ledger
moved afterwards.

Also decided here to assert the **refused** criteria rather than only writing them
up. Each wrong criterion gets a test that states the claim, states what the ledger
does, and fails if the ledger ever starts agreeing. Refusing something in prose is
cheap; refusing it in an executable test means the refusal keeps holding.

And built the ambiguity matrix: the two consequential ambiguities as config flags,
all four combinations asserted. So AMBIGUITIES.md quotes machine-checked figures,
and "we chose reading A" is backed by what reading B actually costs
(ACC-001 ends the window anywhere from AED 390.81 to AED 441.01 across the four).

### 22:03 — the deliberately failing test

Wrote `KnownFailureTest` last, on purpose — I wanted the failure the design
actually has, not one invented to look self-aware.

The property: *no account is charged an overdraft fee for a day that, in the
settled ledger, does not close negative.* It fails three times. All three fees
were correctly assessed on day 5 against genuinely negative balances; E9 then
reversed the cause and the days became solvent while the fees stayed booked.

This is where the brief runs out. "Append-only, never mutated" and "assessed when
that day's closing balance is negative" are both non-negotiable and, after a
backdated debit is reversed, they contradict each other. The honest fix is a
fee-reversal event with a stated policy on the interest those fees suppressed —
a business decision nobody made. I could have made it and quietly moved AED 75.00
of a customer's money on an assumption nobody could see. Left it failing and
priced instead: AED 75.10.

Wired it into `run-tests.sh` phase 2, which fails the build if the test ever
starts **passing** — that would mean the limitation had changed without the
documentation catching up.

### 22:06 — commit `3839a2d` — README, NUMBERS, AMBIGUITIES, REJECTED

Writing NUMBERS.md produced the one genuinely new finding of the session. Working
out what "why that value and not half it" meant for a fee whose value was *given*
forced the sensitivity table, and the table showed the AED 30.00 discontinuity —
that above it, day 3 flips and a fourth fee appears. Halving the fee changes only
the amount charged; doubling it changes how many days are charged. I would not
have found that without being made to justify a constant I had not chosen.

Also caught a display name asserting AED 50.10 where the actual assertion was
AED 49.90. Fixed in the same commit.

### 22:07 — this file

### 22:07 — commit `8984579` — untracked `target/` and `.idea/`

Noticed on the final check that the repo had 155 tracked files instead of 56: the
`.gitignore` was the one written during the Python false start and never updated
for the Java layout, so build output and IDE metadata had been committed alongside
the source since the first commit. Removed from the index, `.gitignore` rewritten.
Recorded rather than amended away — the mistake is in the history where it belongs.

### 22:12 — cleaned two sources of noise out of the run

Ran the suite on a clean checkout and read the output as a reviewer would rather
than grepping it for the numbers. Two things were wrong with it, neither
affecting a single figure:

**Mockito was on the test classpath and unused.** `spring-boot-starter-test`
pulls it in, its inline mock maker self-attaches a Java agent, and the JDK prints
four warnings about that on every run. Nothing in the suite mocks anything -- the
domain is pure functions over immutable records, so the tests construct real
objects and assert on real numbers. Excluded it. A mock here would only let a
test agree with itself.

**Spring's TestContext bootstrapper logged at INFO from inside the report.** Two
lines about not detecting default configuration classes -- expected for a
`@SpringBootTest` with no nested `@Configuration` -- landed in the middle of the
replay output. The logging config in `application.yml` cannot reach them because
they are emitted before the application context exists. Added
`src/test/resources/logback-test.xml`.

Left alone deliberately: the replay report still prints during phase 1, because
`SpringWiringTest` boots a real context and Spring Boot runs `CommandLineRunner`
beans when it does. It is verbose, but it means the wired application is actually
exercised rather than merely described. Suppressing it would buy tidier output by
giving up the only end-to-end check of the Spring path.

---

## Things I would do differently

**The Python false start.** Five minutes, but avoidable by asking about the
language before writing the first file rather than after.

**The known failure should have been written earlier.** Writing it last meant the
tension between append-only and fee assessment was only articulated properly at
the end, and it had been implicit in the design since 21:53. Writing it earlier
would not have changed the code, but it would have shaped how the fee assessor was
documented.

**`ReportRenderer` is the weakest file here.** It builds table format strings at
runtime, and my first version of that was clever enough to need rewriting before it
compiled cleanly. It is presentation code with no invariants to protect, so it got
the least care — but it is also the part a reviewer reads first.

## What is not done

- **No fee-reversal policy.** The gap the failing test measures. Needs a business
  rule, not more code.
- **No FX rate**, so an overdraft fee on the BHD account throws rather than
  converting. Never fires on this stream; a test proves it would.
- **No authorization expiry.** Auth-B is declined so it holds nothing and the
  question never arises here. A real system needs the rule.
- **Day numbers are ordinals, not dates.** No timezone, no cut-off. Deliberate —
  see AMBIGUITIES.md A1.
