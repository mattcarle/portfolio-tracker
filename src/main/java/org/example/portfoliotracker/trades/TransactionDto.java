package org.example.portfoliotracker.trades;

import org.example.portfoliotracker.securities.Security;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A transaction as listed. {@code amount} is the signed change to cash (negative for a buy or withdrawal) and
 * {@code runningBalance} the cash balance in {@code currency} after it. Quantity is negative for a sell. Security
 * fields, quantity and price are null for deposits and withdrawals.
 */
public record TransactionDto(Long id, String type, LocalDate date, LocalDate settlementDate, Long securityId,
                             String securityName, BigDecimal quantity, BigDecimal price, String currency,
                             BigDecimal amount, String reference, BigDecimal runningBalance) {

    static TransactionDto from(PortfolioTransaction t, Security security) {
        return new TransactionDto(t.getId(), t.getType(), t.getDate(), t.getSettlementDate(), t.getSecurityId(),
                security == null ? null : security.getName(), t.getQuantity(), t.getPrice(), t.getCurrency(),
                t.getCashAmount(), t.getReference(), t.getRunningBalance());
    }
}
