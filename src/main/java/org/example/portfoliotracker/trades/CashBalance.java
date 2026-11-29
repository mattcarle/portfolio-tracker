package org.example.portfoliotracker.trades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A portfolio's cash balance as of a date. */
@Entity
@Table(name = "cash_balance")
public class CashBalance {

    /** cash_balance and running_balance are NUMERIC(20,4): amounts must stay well inside that. */
    public static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000000000");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "portfolio_id", nullable = false)
    private Long portfolioId;

    @Column(name = "as_of_date", nullable = false)
    private LocalDate asOfDate;

    @Column(nullable = false)
    private BigDecimal balance;

    /** ISO 4217 code of the balance; null on rows that predate currencies. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String currency;

    protected CashBalance() {
        // for JPA
    }

    public CashBalance(Long portfolioId, LocalDate asOfDate, BigDecimal balance, String currency) {
        this.portfolioId = portfolioId;
        this.asOfDate = asOfDate;
        this.balance = balance;
        this.currency = currency;
    }

    public Long getId() { return id; }
    public Long getPortfolioId() { return portfolioId; }
    public LocalDate getAsOfDate() { return asOfDate; }
    public BigDecimal getBalance() { return balance; }
    public String getCurrency() { return currency; }
    public void setBalance(BigDecimal balance) { this.balance = balance; }
    public void setCurrency(String currency) { this.currency = currency; }
}
