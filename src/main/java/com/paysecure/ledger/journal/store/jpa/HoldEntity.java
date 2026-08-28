package com.paysecure.ledger.journal.store.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "journal_hold")
public class HoldEntity {

    @Id
    private long seq;

    @Column(nullable = false)
    private String eventId;

    @Column(nullable = false)
    private String accountId;

    @Column(nullable = false)
    private String authorizationId;

    @Column(nullable = false)
    private String action;

    @Column(nullable = false, precision = 19, scale = 3)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private int presentedDay;

    @Column(nullable = false)
    private int valueDate;

    @Column(length = 512)
    private String memo;

    protected HoldEntity() {
    }

    public HoldEntity(long seq, String eventId, String accountId, String authorizationId,
                      String action, BigDecimal amount, String currency, int presentedDay,
                      int valueDate, String memo) {
        this.seq = seq;
        this.eventId = eventId;
        this.accountId = accountId;
        this.authorizationId = authorizationId;
        this.action = action;
        this.amount = amount;
        this.currency = currency;
        this.presentedDay = presentedDay;
        this.valueDate = valueDate;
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

    public String getAuthorizationId() {
        return authorizationId;
    }

    public String getAction() {
        return action;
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

    public String getMemo() {
        return memo;
    }
}
