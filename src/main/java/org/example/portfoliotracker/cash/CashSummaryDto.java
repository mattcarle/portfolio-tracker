package org.example.portfoliotracker.cash;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The cash position of a portfolio and of all its sub-portfolios, at any depth: the balance in each currency each
 * of them has held, and their 100 most recent deposits and withdrawals in any currency, newest first. Every
 * balance and transaction says which portfolio it belongs to; nothing is added up across portfolios. In each
 * transaction {@code cashBalance} is the balance in that transaction's currency after it.
 */
public record CashSummaryDto(List<Balance> balances, List<CashDto> transactions) {

    public record Balance(Long portfolioId, String portfolioName, LocalDate asOfDate, BigDecimal amount,
                          String currency) {
    }
}
