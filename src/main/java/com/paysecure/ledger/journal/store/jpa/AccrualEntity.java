package com.paysecure.ledger.journal.store.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/**
 * <p>{@code exactAccrual} is a VARCHAR, deliberately, and it is the most
 * interesting mapping on this branch.
 *
 * <p>A DECIMAL column has one fixed scale. The unrounded accruals do not: AED
 * 250.00 x 0.0004 is {@code 0.100000} at scale 6, while BHD 10.000 x 0.0004 is
 * {@code 0.0040000} at scale 7 and a zero BHD basis produces scale 9. Stored in
 * DECIMAL(38,12) they all come back at scale 12, and the report's "exact accrual"
 * column silently changes for every row.
 *
 * <p>BigDecimal scale is significant here -- it is the record of how precise the
 * figure actually was -- so it is preserved as text rather than normalised away by
 * the column type. That a money system has to defeat its own database's numeric
 * type to keep a number intact is worth knowing. See H2-VARIANT.md.
 */
@Entity
@Table(name = "journal_accrual")
public class AccrualEntity {

    @Id
    private long seq;

    @Column(nullable = false)
    private String accountId;

    /**
     * DAY is a reserved word in SQL, so the column cannot be called what the
     * domain calls the field. A small thing, and a real one: the storage layer has
     * started dictating vocabulary to the domain. Noted in H2-VARIANT.md.
     */
    @Column(name = "accrual_day", nullable = false)
    private int day;

    @Column(nullable = false, precision = 19, scale = 3)
    private BigDecimal basis;

    @Column(nullable = false, length = 64)
    private String exactAccrual;

    @Column(nullable = false, precision = 19, scale = 3)
    private BigDecimal rounded;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private String basisSource;

    protected AccrualEntity() {
    }

    public AccrualEntity(long seq, String accountId, int day, BigDecimal basis,
                         String exactAccrual, BigDecimal rounded, String currency,
                         String basisSource) {
        this.seq = seq;
        this.accountId = accountId;
        this.day = day;
        this.basis = basis;
        this.exactAccrual = exactAccrual;
        this.rounded = rounded;
        this.currency = currency;
        this.basisSource = basisSource;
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

    public BigDecimal getBasis() {
        return basis;
    }

    public String getExactAccrual() {
        return exactAccrual;
    }

    public BigDecimal getRounded() {
        return rounded;
    }

    public String getCurrency() {
        return currency;
    }

    public String getBasisSource() {
        return basisSource;
    }
}
