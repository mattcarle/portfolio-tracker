package com.carle7.portfoliotracker.demo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/** The single row of settings for the Demo account: when its data is restored, and when that last happened. */
@Entity
@Table(name = "demo_settings")
public class DemoSettings {

    static final long ID = 1;

    @Id
    private Long id = ID;

    /** Comma-separated {@link DayOfWeek} names; empty means the data is never restored on a schedule. */
    @Column(name = "restore_days", nullable = false)
    private String restoreDays = Arrays.stream(DayOfWeek.values()).map(Enum::name).collect(Collectors.joining(","));

    /** The time of day (London time) the data is restored. */
    @Column(name = "restore_time", nullable = false)
    private LocalTime restoreTime = LocalTime.of(3, 0);

    @Column(name = "last_restored_at")
    private OffsetDateTime lastRestoredAt;

    @Column(name = "template_updated_at")
    private OffsetDateTime templateUpdatedAt;

    protected DemoSettings() {
        // for JPA
    }

    static DemoSettings defaults() {
        return new DemoSettings();
    }

    public Set<DayOfWeek> days() {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (String name : restoreDays.split(",")) {
            if (!name.isBlank()) days.add(DayOfWeek.valueOf(name.trim()));
        }
        return days;
    }

    void schedule(Set<DayOfWeek> days, LocalTime time) {
        this.restoreDays = days.stream().sorted().map(Enum::name).collect(Collectors.joining(","));
        this.restoreTime = time;
    }

    public LocalTime getRestoreTime() { return restoreTime; }
    public OffsetDateTime getLastRestoredAt() { return lastRestoredAt; }
    public OffsetDateTime getTemplateUpdatedAt() { return templateUpdatedAt; }
    void setLastRestoredAt(OffsetDateTime at) { this.lastRestoredAt = at; }
    void setTemplateUpdatedAt(OffsetDateTime at) { this.templateUpdatedAt = at; }
}
