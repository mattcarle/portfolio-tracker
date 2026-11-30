package org.example.portfoliotracker.securities;

import java.time.LocalDate;

/** Published inside the trade's database transaction; handled once it has committed. */
public record SecurityTradedEvent(long securityId, LocalDate tradeDate) {
}
