package com.paysecure.ledger.journal.store.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "journal_day_close")
public class DayCloseEntity {

    @Id
    private long seq;

    @Column(nullable = false)
    private String accountId;

    /**
     * DAY is a reserved word in SQL, so the column cannot be called what the
     * domain calls the field. A small thing, and a real one: the storage layer has
     * started dictating vocabulary to the domain. Noted in H2-VARIANT.md.
     */
    @Column(name = "close_day", nullable = false)
    private int day;

    @Column(nullable = false, precision = 19, scale = 3)
    private BigDecimal observedPreFeeBalance;

    @Column(nullable = false, precision = 19, scale = 3)
    private BigDecimal observedClosingBalance;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(length = 200)
    private String feeDaysBooked;

    protected DayCloseEntity() {
    }

    public DayCloseEntity(long seq, String accountId, int day, BigDecimal observedPreFeeBalance,
                          BigDecimal observedClosingBalance, String currency,
                          String feeDaysBooked) {
        this.seq = seq;
        this.accountId = accountId;
        this.day = day;
        this.observedPreFeeBalance = observedPreFeeBalance;
        this.observedClosingBalance = observedClosingBalance;
        this.currency = currency;
        this.feeDaysBooked = feeDaysBooked;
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

    public BigDecimal getObservedPreFeeBalance() {
        return observedPreFeeBalance;
    }

    public BigDecimal getObservedClosingBalance() {
        return observedClosingBalance;
    }

    public String getCurrency() {
        return currency;
    }

    public String getFeeDaysBooked() {
        return feeDaysBooked;
    }
}
