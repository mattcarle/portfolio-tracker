package org.example.portfoliotracker.securities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A security's closing price on a date, in the security's currency (major units). */
@Entity
@Table(name = "price", uniqueConstraints = @UniqueConstraint(name = "uq_price_security_date",
        columnNames = {"security_id", "date"}))
public class Price {

    public static final String SOURCE_YAHOO = "YAHOO";
    public static final String SOURCE_FT = "FT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "security_id", nullable = false, updatable = false)
    private Long securityId;

    @Column(nullable = false, updatable = false)
    private LocalDate date;

    @Column(nullable = false, precision = 20, scale = 6)
    private BigDecimal price;

    /** Where the price came from: {@link #SOURCE_YAHOO} or {@link #SOURCE_FT}. */
    @Column(nullable = false, length = 10)
    private String source = SOURCE_YAHOO;

    protected Price() {
        // for JPA
    }

    public Price(Long securityId, LocalDate date, BigDecimal price) {
        this(securityId, date, price, SOURCE_YAHOO);
    }

    public Price(Long securityId, LocalDate date, BigDecimal price, String source) {
        this.securityId = securityId;
        this.date = date;
        this.price = price;
        this.source = source;
    }

    public Long getId() { return id; }
    public Long getSecurityId() { return securityId; }
    public LocalDate getDate() { return date; }
    public BigDecimal getPrice() { return price; }
    public String getSource() { return source; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public void setSource(String source) { this.source = source; }
}
