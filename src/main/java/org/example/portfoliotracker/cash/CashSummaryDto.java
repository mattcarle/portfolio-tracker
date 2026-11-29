package org.example.portfoliotracker.cash;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * A portfolio's cash position: its latest balance in each currency it has held (by currency) and its most
 * recent deposits and withdrawals in any currency, newest first. In each transaction {@code cashBalance} is
 * the balance in that transaction's currency after it.
 */
public record CashSummaryDto(List<Balance> balances, List<CashDto> transactions) {

    public record Balance(LocalDate asOfDate, BigDecimal amount, String currency) {
    }
}
