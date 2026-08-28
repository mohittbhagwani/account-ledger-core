package com.paysecure.ledger.journal.store.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/**
 * <p>{@code Capitalisation} holds {@code List<Accrual>} -- the actual accrual
 * records it was computed from. A table cannot hold objects, so this stores their
 * sequence numbers and the mapper rehydrates them from the accrual table on read.
 *
 * <p>That is ordinary relational modelling, and it is also the moment the object
 * graph stops being guaranteed: on the heap the list cannot be wrong, because it
 * is the same objects. Here it is a join that can miss, and nothing in the schema
 * says the referenced accruals must exist or must be exactly the ones that summed
 * to this total.
 */
@Entity
@Table(name = "journal_capitalisation")
public class CapitalisationEntity {

    @Id
    private long seq;

    @Column(nullable = false)
    private String accountId;

    /**
     * DAY is a reserved word in SQL, so the column cannot be called what the
     * domain calls the field. A small thing, and a real one: the storage layer has
     * started dictating vocabulary to the domain. Noted in H2-VARIANT.md.
     */
    @Column(name = "cap_day", nullable = false)
    private int day;

    @Column(nullable = false, length = 1000)
    private String accrualSeqs;

    @Column(nullable = false, precision = 19, scale = 3)
    private BigDecimal total;

    @Column(nullable = false, precision = 19, scale = 3)
    private BigDecimal sumOfRounded;

    @Column(nullable = false, precision = 19, scale = 3)
    private BigDecimal roundedSumOfExact;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private long postingSeq;

    protected CapitalisationEntity() {
    }

    public CapitalisationEntity(long seq, String accountId, int day, String accrualSeqs,
                                BigDecimal total, BigDecimal sumOfRounded,
                                BigDecimal roundedSumOfExact, String currency, long postingSeq) {
        this.seq = seq;
        this.accountId = accountId;
        this.day = day;
        this.accrualSeqs = accrualSeqs;
        this.total = total;
        this.sumOfRounded = sumOfRounded;
        this.roundedSumOfExact = roundedSumOfExact;
        this.currency = currency;
        this.postingSeq = postingSeq;
    }

    public long getSeq() {
        return seq;
    }

    public String getAccountId() {
        return accountId;
    }

    public int getDay() {
        return day;
    }

    public String getAccrualSeqs() {
        return accrualSeqs;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public BigDecimal getSumOfRounded() {
        return sumOfRounded;
    }

    public BigDecimal getRoundedSumOfExact() {
        return roundedSumOfExact;
    }

    public String getCurrency() {
        return currency;
    }

    public long getPostingSeq() {
        return postingSeq;
    }
}
