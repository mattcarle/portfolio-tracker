package com.carle7.portfoliotracker.trades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A row of the transaction table. */
@Entity
@Table(name = "transaction")
public class PortfolioTransaction {

    public static final String TYPE_BUY = "BUY";
    public static final String TYPE_SELL = "SELL";
    public static final String TYPE_DEPOSIT = "DEPOSIT";
    public static final String TYPE_WITHDRAWAL = "WITHDRAWAL";
    public static final String TYPE_INTEREST = "INTEREST";
    public static final String TYPE_DIVIDEND = "DIVIDEND";
    public static final String TYPE_TRANSFER_INTERNAL_CASH = "TRANSFER_INTERNAL_CASH";
    public static final String TYPE_TRANSFER_INTERNAL_HOLDING = "TRANSFER_INTERNAL_HOLDING";
    public static final String TYPE_TRANSFER_IN = "TRANSFER_IN";
    public static final String TYPE_TRANSFER_OUT = "TRANSFER_OUT";
    public static final String TYPE_FX = "FX";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "portfolio_id", nullable = false)
    private Long portfolioId;

    @Column(nullable = false)
    private LocalDate date;

    @Column(name = "security_id")
    private Long securityId;

    @Column(name = "settlement_date")
    private LocalDate settlementDate;

    @Column(nullable = false)
    private String type;

    private String description;

    @Column(precision = 20, scale = 6)
    private BigDecimal quantity;

    @Column(precision = 24, scale = 10)
    private BigDecimal price;

    private String reference;

    /** Signed change to cash: negative for cash out (a buy), positive for cash in (a sell). */
    @Column(name = "cash_amount", precision = 20, scale = 4)
    private BigDecimal cashAmount;

    /** ISO 4217 code of cashAmount. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String currency;

    @Column(name = "running_balance", nullable = false, precision = 20, scale = 4)
    private BigDecimal runningBalance;

    /** The other leg of a transfer between portfolios; null for any other transaction. */
    @Column(name = "linked_transaction_id")
    private Long linkedTransactionId;

    protected PortfolioTransaction() {
        // for JPA
    }

    public PortfolioTransaction(Long portfolioId, LocalDate date, Long securityId, LocalDate settlementDate,
                                String type, String description, BigDecimal quantity, BigDecimal price,
                                String reference, BigDecimal cashAmount, String currency,
                                BigDecimal runningBalance) {
        this.portfolioId = portfolioId;
        this.date = date;
        this.securityId = securityId;
        this.settlementDate = settlementDate;
        this.type = type;
        this.description = description;
        this.quantity = quantity;
        this.price = price;
        this.reference = reference;
        this.cashAmount = cashAmount;
        this.currency = currency;
        this.runningBalance = runningBalance;
    }

    /** Replaces the fields a user can edit (not the portfolio or security); the running balance is set separately. */
    public void update(LocalDate date, LocalDate settlementDate, String type, BigDecimal quantity, BigDecimal price,
                       String reference, BigDecimal cashAmount, String currency) {
        this.date = date;
        this.settlementDate = settlementDate;
        this.type = type;
        this.quantity = quantity;
        this.price = price;
        this.reference = reference;
        this.cashAmount = cashAmount;
        this.currency = currency;
    }

    public void setRunningBalance(BigDecimal runningBalance) { this.runningBalance = runningBalance; }
    public void setLinkedTransactionId(Long id) { this.linkedTransactionId = id; }
    public Long getLinkedTransactionId() { return linkedTransactionId; }

    public boolean isTrade() { return TYPE_BUY.equals(type) || TYPE_SELL.equals(type); }

    /** One leg of the transfer of a holding between portfolios: a transfer of a security's quantity rather than of cash. */
    public boolean isHoldingTransfer() { return TYPE_TRANSFER_INTERNAL_HOLDING.equals(type); }

    /** A holding brought in from, or sent out to, outside the portfolios: like a buy or sell, with no cash. */
    public boolean isExternalTransfer() { return TYPE_TRANSFER_IN.equals(type) || TYPE_TRANSFER_OUT.equals(type); }

    /** One leg of the transfer of cash between portfolios. */
    public boolean isCashTransfer() { return TYPE_TRANSFER_INTERNAL_CASH.equals(type); }

    /** One leg of the exchange of one currency for another. */
    public boolean isFx() { return TYPE_FX.equals(type); }

    /** Whether the transaction changes the quantity held of its security. */
    public boolean movesQuantity() { return isTrade() || isHoldingTransfer() || isExternalTransfer(); }

    public Long getId() { return id; }
    public Long getPortfolioId() { return portfolioId; }
    public LocalDate getDate() { return date; }
    public Long getSecurityId() { return securityId; }
    public LocalDate getSettlementDate() { return settlementDate; }
    public String getType() { return type; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getPrice() { return price; }
    public String getReference() { return reference; }
    public String getDescription() { return description; }
    public BigDecimal getCashAmount() { return cashAmount; }
    public String getCurrency() { return currency; }
    public BigDecimal getRunningBalance() { return runningBalance; }
}
