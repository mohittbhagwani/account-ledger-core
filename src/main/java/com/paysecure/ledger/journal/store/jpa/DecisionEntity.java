package com.paysecure.ledger.journal.store.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * <p>{@code postingSeqs} and {@code holdSeqs} are {@code List<Long>} on the record
 * and comma-joined strings here. The alternatives were an @ElementCollection (two
 * more tables to join for a field that is never queried) or an array column (not
 * portable). Either way a typed list became a string that has to be parsed back,
 * and nothing in the schema stops a malformed one being written. Cost noted in
 * H2-VARIANT.md.
 */
@Entity
@Table(name = "journal_decision")
public class DecisionEntity {

    @Id
    private long seq;

    @Column(nullable = false)
    private int streamIndex;

    @Column(nullable = false)
    private String eventId;

    @Column(nullable = false)
    private String description;

    private String accountId;

    @Column(nullable = false)
    private int presentedDay;

    @Column(nullable = false)
    private String disposition;

    @Column(nullable = false)
    private String reasonCode;

    @Column(length = 2000)
    private String detail;

    @Column(length = 1000)
    private String postingSeqs;

    @Column(length = 1000)
    private String holdSeqs;

    protected DecisionEntity() {
    }

    public DecisionEntity(long seq, int streamIndex, String eventId, String description,
                          String accountId, int presentedDay, String disposition,
                          String reasonCode, String detail, String postingSeqs, String holdSeqs) {
        this.seq = seq;
        this.streamIndex = streamIndex;
        this.eventId = eventId;
        this.description = description;
        this.accountId = accountId;
        this.presentedDay = presentedDay;
        this.disposition = disposition;
        this.reasonCode = reasonCode;
        this.detail = detail;
        this.postingSeqs = postingSeqs;
        this.holdSeqs = holdSeqs;
    }

    public long getSeq() {
        return seq;
    }

    public int getStreamIndex() {
        return streamIndex;
    }

    public String getEventId() {
        return eventId;
    }

    public String getDescription() {
        return description;
    }

    public String getAccountId() {
        return accountId;
    }

    public int getPresentedDay() {
        return presentedDay;
    }

    public String getDisposition() {
        return disposition;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public String getDetail() {
        return detail;
    }

    public String getPostingSeqs() {
        return postingSeqs;
    }

    public String getHoldSeqs() {
        return holdSeqs;
    }
}
