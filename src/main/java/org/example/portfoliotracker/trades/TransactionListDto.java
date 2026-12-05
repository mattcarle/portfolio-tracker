package org.example.portfoliotracker.trades;

import java.util.List;

/**
 * A portfolio's transactions in one currency, newest first. {@code currency} is the one listed (null if the
 * portfolio has no transactions) and {@code currencies} every currency it has transactions in.
 */
public record TransactionListDto(String currency, List<String> currencies, List<TransactionDto> transactions) {
}
