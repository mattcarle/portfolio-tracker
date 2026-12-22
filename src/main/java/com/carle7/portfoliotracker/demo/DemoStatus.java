package com.carle7.portfoliotracker.demo;

import java.time.DayOfWeek;
import java.time.OffsetDateTime;
import java.util.List;

/** What the Admin page shows about the Demo account. Times of day are London time, as "HH:mm". */
public record DemoStatus(String demoEmail, boolean demoUserExists, boolean templateExists,
                         OffsetDateTime templateUpdatedAt, OffsetDateTime lastRestoredAt,
                         List<DayOfWeek> restoreDays, String restoreTime) {
}
