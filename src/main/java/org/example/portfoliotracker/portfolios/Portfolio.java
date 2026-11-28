package org.example.portfoliotracker.portfolios;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "portfolio")
public class Portfolio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "parent_id")
    private Long parentId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(nullable = false)
    private String name;

    @Column(name = "provider_name")
    private String providerName;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    protected Portfolio() {
        // for JPA
    }

    public Portfolio(Long userId, Long parentId, String name, String providerName, boolean active) {
        this.userId = userId;
        update(parentId, name, providerName, active);
    }

    public void update(Long parentId, String name, String providerName, boolean active) {
        this.parentId = parentId;
        this.name = name;
        this.providerName = providerName;
        this.active = active;
    }

    public Long getId() { return id; }
    public Long getParentId() { return parentId; }
    public Long getUserId() { return userId; }
    public String getName() { return name; }
    public String getProviderName() { return providerName; }
    public boolean isActive() { return active; }
}
