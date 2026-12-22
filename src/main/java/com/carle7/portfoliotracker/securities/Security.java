package com.carle7.portfoliotracker.securities;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Entity
@Table(name = "security")
public class Security {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SecurityType type;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String currency;

    private String exchange;

    /** 100 if the market quotes prices in a minor unit of currency (pence, cents), else 1. */
    @Column(name = "price_divisor", nullable = false)
    private short priceDivisor = 1;

    /** The price source preferred for valuing this security: Price.SOURCE_YAHOO or Price.SOURCE_FT. */
    @Column(name = "preferred_source", nullable = false, length = 10)
    private String preferredSource = Price.SOURCE_YAHOO;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    /** The user who added the security (null if unknown); lets the Demo user's additions be cleaned up. */
    @Column(name = "created_by")
    private Long createdBy;

    @OneToMany(mappedBy = "security", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Identifier> identifiers = new ArrayList<>();

    protected Security() {
        // for JPA
    }

    public Security(String name, SecurityType type, String currency, String exchange, int priceDivisor,
                    boolean active) {
        update(name, type, currency, exchange, priceDivisor, active);
    }

    public void update(String name, SecurityType type, String currency, String exchange, int priceDivisor,
                       boolean active) {
        this.name = name;
        this.type = type;
        this.currency = currency;
        this.exchange = exchange;
        this.priceDivisor = (short) priceDivisor;
        this.active = active;
    }

    /** Sets, changes or (when value is null) removes this security's identifier of the given type. */
    public void setIdentifier(IdentifierType type, String value) {
        Optional<Identifier> existing = identifiers.stream().filter(i -> i.getType() == type).findFirst();
        if (value == null) {
            existing.ifPresent(identifiers::remove);
        } else if (existing.isPresent()) {
            existing.get().setValue(value);   // in place: avoids a delete/insert ordering clash on the unique key
        } else {
            identifiers.add(new Identifier(this, type, value));
        }
    }

    public String identifier(IdentifierType type) {
        return identifiers.stream().filter(i -> i.getType() == type).map(Identifier::getValue).findFirst().orElse(null);
    }

    public Long getId() { return id; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }
    public String getName() { return name; }
    public SecurityType getType() { return type; }
    public String getCurrency() { return currency; }
    public String getExchange() { return exchange; }
    public int getPriceDivisor() { return priceDivisor; }
    public boolean isActive() { return active; }
    public String getPreferredSource() { return preferredSource; }
    public void setPreferredSource(String preferredSource) { this.preferredSource = preferredSource; }
    public List<Identifier> getIdentifiers() { return identifiers; }
}
