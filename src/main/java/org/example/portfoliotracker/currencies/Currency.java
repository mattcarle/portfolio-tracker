package org.example.portfoliotracker.currencies;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** An ISO 4217 currency. */
@Entity
@Table(name = "currency")
public class Currency {

    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String code;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "numeric_code", length = 3, nullable = false)
    private String numericCode;

    @Column(nullable = false)
    private String name;

    /** Digits after the decimal point; null where ISO gives none (metals, SDR and similar). */
    @Column(name = "minor_units")
    private Short minorUnits;

    @Column(name = "is_fund", nullable = false)
    private boolean fund;

    protected Currency() {
        // for JPA
    }

    public String getCode() { return code; }
    public String getNumericCode() { return numericCode; }
    public String getName() { return name; }
    public Short getMinorUnits() { return minorUnits; }
    public boolean isFund() { return fund; }
}
