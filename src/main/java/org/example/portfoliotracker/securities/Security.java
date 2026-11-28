package org.example.portfoliotracker.securities;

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

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @OneToMany(mappedBy = "security", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Identifier> identifiers = new ArrayList<>();

    protected Security() {
        // for JPA
    }

    public Security(String name, SecurityType type, String currency, String exchange, boolean active) {
        update(name, type, currency, exchange, active);
    }

    public void update(String name, SecurityType type, String currency, String exchange, boolean active) {
        this.name = name;
        this.type = type;
        this.currency = currency;
        this.exchange = exchange;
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
    public String getName() { return name; }
    public SecurityType getType() { return type; }
    public String getCurrency() { return currency; }
    public String getExchange() { return exchange; }
    public boolean isActive() { return active; }
    public List<Identifier> getIdentifiers() { return identifiers; }
}
