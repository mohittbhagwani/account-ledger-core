package com.paysecure.ledger.journal.store.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "journal_fee_assessment")
public class FeeAssessmentEntity {

    @Id
    private long seq;

    @Column(nullable = false)
    private String accountId;

    @Column(nullable = false)
    private int forDay;

    @Column(nullable = false)
    private int assessedOnDay;

    @Column(nullable = false, precision = 19, scale = 3)
    private BigDecimal preFeeBalance;

    @Column(nullable = false, precision = 19, scale = 3)
    private BigDecimal fee;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private long postingSeq;

    protected FeeAssessmentEntity() {
    }

    public FeeAssessmentEntity(long seq, String accountId, int forDay, int assessedOnDay,
                               BigDecimal preFeeBalance, BigDecimal fee, String currency,
                               long postingSeq) {
        this.seq = seq;
        this.accountId = accountId;
        this.forDay = forDay;
        this.assessedOnDay = assessedOnDay;
        this.preFeeBalance = preFeeBalance;
        this.fee = fee;
        this.currency = currency;
        this.postingSeq = postingSeq;
    }

    public long getSeq() {
        return seq;
    }

    public String getAccountId() {
        return accountId;
    }

    public int getForDay() {
        return forDay;
    }

    public int getAssessedOnDay() {
        return assessedOnDay;
    }

    public BigDecimal getPreFeeBalance() {
        return preFeeBalance;
    }

    public BigDecimal getFee() {
        return fee;
    }

    public String getCurrency() {
        return currency;
    }

    public long getPostingSeq() {
        return postingSeq;
    }
}
