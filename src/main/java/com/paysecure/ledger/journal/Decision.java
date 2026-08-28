package com.paysecure.ledger.journal;

import java.util.List;

/**
 * The recorded disposition of one replayed event -- including the ones that were
 * refused.
 *
 * <p>Rejections are part of the append-only record, not something dropped on the
 * floor. That is what makes "the funds must not leave the account" checkable
 * rather than merely asserted: the decision names the event, and
 * {@code postingSeqs} is empty.
 */
public record Decision(
        long seq,
        int streamIndex,
        String eventId,
        String description,
        String accountId,
        int presentedDay,
        Disposition disposition,
        String reasonCode,
        String detail,
        List<Long> postingSeqs,
        List<Long> holdSeqs) {

    public Decision {
        postingSeqs = List.copyOf(postingSeqs);
        holdSeqs = List.copyOf(holdSeqs);
    }

    public boolean movedMoney() {
        return !postingSeqs.isEmpty();
    }
}
