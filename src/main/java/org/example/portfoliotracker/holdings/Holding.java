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

/** A quantity of a security held in a portfolio over a period; a null toDate means currently held. */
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

    @Column(nullable = false)
    private BigDecimal quantity;

    protected Holding() {
        // for JPA
    }

    public Holding(Long portfolioId, Security security, LocalDate fromDate, BigDecimal quantity) {
        this.portfolioId = portfolioId;
        this.security = security;
        this.fromDate = fromDate;
        this.quantity = quantity;
    }

    /** Adds delta (negative to sell) to the quantity; a holding that reaches zero ends on the given date. */
    public void adjust(BigDecimal delta, LocalDate date) {
        this.quantity = quantity.add(delta);
        if (quantity.signum() == 0) {
            this.toDate = date;
        }
    }

    public Long getId() { return id; }
    public Long getPortfolioId() { return portfolioId; }
    public Security getSecurity() { return security; }
    public LocalDate getFromDate() { return fromDate; }
    public LocalDate getToDate() { return toDate; }
    public BigDecimal getQuantity() { return quantity; }
}
