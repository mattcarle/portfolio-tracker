package org.example.portfoliotracker.holdings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.example.portfoliotracker.securities.Security;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A quantity of a security held in a portfolio over the period [fromDate, toDate): it counts as held on
 * fromDate but not on toDate. A null toDate means currently held. Each change of quantity starts a new row,
 * so the rows form the holding's history.
 */
@Entity
@Table(name = "holding")
public class Holding {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "portfolio_id", nullable = false)
    private Long portfolioId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "security_id", nullable = false)
    private Security security;

    @Column(name = "from_date", nullable = false)
    private LocalDate fromDate;

    @Column(name = "to_date")
    private LocalDate toDate;

    @Column(nullable = false, precision = 20, scale = 6)
    private BigDecimal quantity;

    protected Holding() {
        // for JPA
    }

    public Holding(Long portfolioId, Security security, LocalDate fromDate, LocalDate toDate, BigDecimal quantity) {
        this.portfolioId = portfolioId;
        this.security = security;
        this.fromDate = fromDate;
        this.toDate = toDate;
        this.quantity = quantity;
    }

    public Long getId() { return id; }
    public Long getPortfolioId() { return portfolioId; }
    public Security getSecurity() { return security; }
    public LocalDate getFromDate() { return fromDate; }
    public LocalDate getToDate() { return toDate; }
    public BigDecimal getQuantity() { return quantity; }
}
