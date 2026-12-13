package org.example.portfoliotracker.fx;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * The closing exchange rate of a currency pair on a date from one source: how many units of the quote currency one
 * unit of the base currency buys (GBP/USD = 1.27: 1 GBP = 1.27 USD).
 */
@Entity
@Table(name = "fx_rate", uniqueConstraints = @UniqueConstraint(name = "uq_fx_rate",
        columnNames = {"base_currency", "quote_currency", "date", "source"}))
public class FxRate {

    public static final String SOURCE_YAHOO = "YAHOO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "base_currency", nullable = false, updatable = false, length = 3)
    private String baseCurrency;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "quote_currency", nullable = false, updatable = false, length = 3)
    private String quoteCurrency;

    @Column(nullable = false, updatable = false)
    private LocalDate date;

    @Column(nullable = false, precision = 24, scale = 10)
    private BigDecimal rate;

    @Column(nullable = false, updatable = false, length = 10)
    private String source = SOURCE_YAHOO;

    /** The time the rate is as of, if the source said (a rate taken during the day); else null. */
    @Column(name = "as_of")
    private Instant asOf;

    protected FxRate() {
        // for JPA
    }

    public FxRate(String baseCurrency, String quoteCurrency, LocalDate date, BigDecimal rate, String source) {
        this.baseCurrency = baseCurrency;
        this.quoteCurrency = quoteCurrency;
        this.date = date;
        this.rate = rate;
        this.source = source;
    }

    public Long getId() { return id; }
    public String getBaseCurrency() { return baseCurrency.trim(); }
    public String getQuoteCurrency() { return quoteCurrency.trim(); }
    public LocalDate getDate() { return date; }
    public BigDecimal getRate() { return rate; }
    public String getSource() { return source; }
    public Instant getAsOf() { return asOf; }
    public void setRate(BigDecimal rate) { this.rate = rate; }
    public void setAsOf(Instant asOf) { this.asOf = asOf; }
}
