package org.example.portfoliotracker.securities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "identifier")
public class Identifier {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "security_id", nullable = false)
    private Security security;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IdentifierType type;

    @Column(nullable = false)
    private String value;

    protected Identifier() {
        // for JPA
    }

    Identifier(Security security, IdentifierType type, String value) {
        this.security = security;
        this.type = type;
        this.value = value;
    }

    public Long getId() { return id; }
    public IdentifierType getType() { return type; }
    public String getValue() { return value; }
    void setValue(String value) { this.value = value; }
}
