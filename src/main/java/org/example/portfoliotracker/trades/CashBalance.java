package org.example.portfoliotracker.trades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A portfolio's cash balance as of a date. */
@Entity
@Table(name = "cash_balance")
public class CashBalance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "portfolio_id", nullable = false)
    private Long portfolioId;

    @Column(name = "as_of_date", nullable = false)
    private LocalDate asOfDate;

    @Column(nullable = false)
    private BigDecimal balance;

    protected CashBalance() {
        // for JPA
    }

    public CashBalance(Long portfolioId, LocalDate asOfDate, BigDecimal balance) {
        this.portfolioId = portfolioId;
        this.asOfDate = asOfDate;
        this.balance = balance;
    }

    public Long getId() { return id; }
    public Long getPortfolioId() { return portfolioId; }
    public LocalDate getAsOfDate() { return asOfDate; }
    public BigDecimal getBalance() { return balance; }
    public void setBalance(BigDecimal balance) { this.balance = balance; }
}
