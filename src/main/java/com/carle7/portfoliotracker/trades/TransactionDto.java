package com.carle7.portfoliotracker.trades;

import com.carle7.portfoliotracker.securities.Security;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A transaction as listed. {@code amount} is the signed change to cash (negative for a buy or withdrawal) and
 * {@code runningBalance} the cash balance in {@code currency} after it. Quantity is negative for a sell. Security
 * fields, quantity and price are null for deposits and withdrawals.
 */
public record TransactionDto(Long id, String type, LocalDate date, LocalDate settlementDate, Long securityId,
                             String securityName, BigDecimal quantity, BigDecimal price, String currency,
                             BigDecimal amount, String reference, BigDecimal runningBalance, Fx fx) {

    /** Both sides of an FX trade, amounts positive; null for any other transaction. */
    public record Fx(String fromCurrency, BigDecimal fromAmount, String toCurrency, BigDecimal toAmount) {

        /** From the two legs, given in either order. */
        static Fx of(PortfolioTransaction a, PortfolioTransaction b) {
            PortfolioTransaction out = a.getCashAmount().signum() < 0 ? a : b;
            PortfolioTransaction in = out == a ? b : a;
            return new Fx(out.getCurrency().trim(), out.getCashAmount().negate(), in.getCurrency().trim(),
                    in.getCashAmount());
        }
    }

    static TransactionDto from(PortfolioTransaction t, Security security) {
        return from(t, security, null);
    }

    static TransactionDto from(PortfolioTransaction t, Security security, Fx fx) {
        return new TransactionDto(t.getId(), t.getType(), t.getDate(), t.getSettlementDate(), t.getSecurityId(),
                security == null ? null : security.getName(), t.getQuantity(), t.getPrice(), t.getCurrency(),
                t.getCashAmount(), t.getReference(), t.getRunningBalance(), fx);
    }
}
