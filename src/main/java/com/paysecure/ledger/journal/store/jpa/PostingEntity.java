package com.paysecure.ledger.journal.store.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/**
 * The posting stream as a table.
 *
 * <p>Note the two columns that replace one {@code Money}: SQL has no type for
 * "amount and its currency", so the invariant that a posting's amount matches its
 * account's currency stops being structural and becomes something the mapper has
 * to re-establish on every read. See H2-VARIANT.md.
 */
@Entity
@Table(name = "journal_posting")
public class PostingEntity {

    @Id
    private long seq;

    @Column(nullable = false)
    private String eventId;

    @Column(nullable = false)
    private String accountId;

    @Column(nullable = false)
    private String kind;

    /**
     * DECIMAL(19,3) holds both currencies, since 3 dp covers BHD and AED needs 2.
     * The scale a value comes back with is the column's, not the currency's, which
     * is why every read goes through Currency.exact to restore canonical scale.
     */
    @Column(nullable = false, precision = 19, scale = 3)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private int presentedDay;

    @Column(nullable = false)
    private int valueDate;

    private String reference;

    @Column(length = 512)
    private String memo;

    protected PostingEntity() {
    }

    public PostingEntity(long seq, String eventId, String accountId, String kind,
                         BigDecimal amount, String currency, int presentedDay, int valueDate,
                         String reference, String memo) {
        this.seq = seq;
        this.eventId = eventId;
        this.accountId = accountId;
        this.kind = kind;
        this.amount = amount;
        this.currency = currency;
        this.presentedDay = presentedDay;
        this.valueDate = valueDate;
        this.reference = reference;
        this.memo = memo;
    }

    public long getSeq() {
        return seq;
    }

    public String getEventId() {
        return eventId;
    }

    public String getAccountId() {
        return accountId;
    }

    public String getKind() {
        return kind;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public int getPresentedDay() {
        return presentedDay;
    }

    public int getValueDate() {
        return valueDate;
    }

    public String getReference() {
        return reference;
    }

    public String getMemo() {
        return memo;
    }
}
