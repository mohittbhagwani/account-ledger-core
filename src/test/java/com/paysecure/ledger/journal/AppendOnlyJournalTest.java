package com.paysecure.ledger.journal;

import com.paysecure.ledger.engine.ReplayResult;
import com.paysecure.ledger.support.Replays;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * "The ledger is append-only. No event record is ever mutated or deleted."
 *
 * <p>These tests check the rule structurally rather than behaviourally. A
 * behavioural test can only show that the current code happens not to mutate
 * anything; a structural test shows that there is no way to.
 */
class AppendOnlyJournalTest {

    private static Journal journal;

    @BeforeAll
    static void replayOnce() {
        ReplayResult result = Replays.canonical();
        journal = result.journal();
    }

    @Test
    @DisplayName("the journal exposes no mutating operation except append")
    void onlyAppendMutates() {
        Set<String> forbidden = Arrays.stream(Journal.class.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()))
                .map(Method::getName)
                .filter(name -> name.startsWith("set")
                        || name.startsWith("remove")
                        || name.startsWith("delete")
                        || name.startsWith("update")
                        || name.startsWith("replace")
                        || name.startsWith("clear")
                        || name.startsWith("amend"))
                .collect(java.util.stream.Collectors.toSet());
        assertThat(forbidden).isEmpty();
    }

    @Test
    @DisplayName("every record type is a record with only final fields")
    void recordsAreImmutable() {
        List<Class<?>> types = List.of(Posting.class, HoldRecord.class, Decision.class,
                FeeAssessment.class, Accrual.class, Capitalisation.class, DayClose.class);
        for (Class<?> type : types) {
            assertThat(type.isRecord()).as("%s is a record", type.getSimpleName()).isTrue();
            for (Field field : type.getDeclaredFields()) {
                assertThat(Modifier.isFinal(field.getModifiers()))
                        .as("%s.%s is final", type.getSimpleName(), field.getName())
                        .isTrue();
            }
            assertThat(Arrays.stream(type.getDeclaredMethods())
                    .anyMatch(m -> m.getName().startsWith("set")))
                    .as("%s has no setter", type.getSimpleName())
                    .isFalse();
        }
    }

    @Test
    @DisplayName("read views cannot be used to modify the journal")
    void readViewsAreUnmodifiable() {
        Posting sample = journal.postings().get(0);
        assertThatThrownBy(() -> journal.postings().add(sample))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> journal.postings().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> journal.decisions().remove(0))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> journal.holds().clear())
                .isInstanceOf(UnsupportedOperationException.class);

        // And handing back a copy means even a successful mutation of the copy
        // cannot reach the journal.
        int before = journal.postings().size();
        try {
            journal.postings().add(sample);
        } catch (UnsupportedOperationException expected) {
            // fine
        }
        assertThat(journal.postings()).hasSize(before);
    }

    @Test
    @DisplayName("sequence numbers are unique, strictly increasing and shared across streams")
    void sequenceIsOneTotalOrder() {
        List<Long> postingSeqs = journal.postings().stream().map(Posting::seq).toList();
        assertThat(postingSeqs).isSorted();
        assertThat(postingSeqs).doesNotHaveDuplicates();

        List<Long> all = new java.util.ArrayList<>();
        journal.postings().forEach(p -> all.add(p.seq()));
        journal.holds().forEach(h -> all.add(h.seq()));
        journal.decisions().forEach(d -> all.add(d.seq()));
        journal.feeAssessments().forEach(f -> all.add(f.seq()));
        journal.accruals().forEach(a -> all.add(a.seq()));
        journal.capitalisations().forEach(c -> all.add(c.seq()));
        journal.dayCloses().forEach(c -> all.add(c.seq()));

        assertThat(all).doesNotHaveDuplicates();
        assertThat(all).allMatch(seq -> seq >= 1 && seq < journal.nextSequence());
    }

    @Test
    @DisplayName("every replayed event has exactly one recorded disposition, including refusals")
    void everyEventIsAccountedFor() {
        List<String> eventIds = com.paysecure.ledger.event.EventStream.canonical().stream()
                .map(com.paysecure.ledger.event.LedgerEvent::id)
                .toList();
        assertThat(journal.decisions()).extracting(Decision::eventId)
                .containsExactlyElementsOf(eventIds);
    }

    @Test
    @DisplayName("a reversal appends a mirror; the reversed posting is still present")
    void reversalAppendsRatherThanEdits() {
        assertThat(journal.postingsFor("E7")).hasSize(1);
        assertThat(journal.postingsFor("E9")).hasSize(1);
        assertThat(journal.postings().stream()
                .filter(p -> p.kind() == EntryKind.REVERSAL).toList()).hasSize(1);
        assertThat(journal.isReversed("E7")).isTrue();
    }

    @Test
    @DisplayName("a settled authorization is released by a new record, not by a status change")
    void authorizationLifecycleIsAppendOnly() {
        List<HoldRecord> authA = journal.holds().stream()
                .filter(h -> h.authorizationId().equals("Auth-A"))
                .toList();
        assertThat(authA).hasSize(2);
        assertThat(authA).extracting(HoldRecord::action)
                .containsExactly(HoldAction.PLACE, HoldAction.RELEASE);
        assertThat(authA.get(0).seq()).isLessThan(authA.get(1).seq());
    }

    @Test
    @DisplayName("balance equals the sum of every posting -- no stored totals to drift")
    void balanceIsAlwaysDerived() {
        for (var account : journal.registry().all()) {
            var sum = com.paysecure.ledger.money.Money.zero(account.currency());
            for (Posting posting : journal.postings()) {
                if (posting.accountId().equals(account.id())) {
                    sum = sum.plus(posting.amount());
                }
            }
            assertThat(journal.closingBalance(account.id(), 6)).isEqualByComparingTo(sum);
        }
    }
}
