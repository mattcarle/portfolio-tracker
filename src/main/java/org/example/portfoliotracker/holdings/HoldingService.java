package org.example.portfoliotracker.holdings;

import org.example.portfoliotracker.currencies.Currency;
import org.example.portfoliotracker.currencies.CurrencyRepository;
import org.example.portfoliotracker.portfolios.PortfolioService;
import org.example.portfoliotracker.securities.Price;
import org.example.portfoliotracker.securities.PriceRepository;
import org.example.portfoliotracker.trades.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class HoldingService {

    private final PortfolioService portfolios;
    private final HoldingRepository holdings;
    private final PriceRepository prices;
    private final CurrencyRepository currencies;
    private final TransactionRepository transactions;

    public HoldingService(PortfolioService portfolios, HoldingRepository holdings, PriceRepository prices,
                          CurrencyRepository currencies, TransactionRepository transactions) {
        this.transactions = transactions;
        this.portfolios = portfolios;
        this.holdings = holdings;
        this.prices = prices;
        this.currencies = currencies;
    }

    /**
     * A portfolio's holdings, by security name then start date (404 if the portfolio is not the user's).
     * <ul>
     *   <li>Without {@code asOfDate}: every holding period, past and current, with no valuation.</li>
     *   <li>With {@code asOfDate}: only the holdings in force on that date, each valued at the latest price on
     *       or before it, with its book value (average cost method) and average price from the trades up to that date. A holding is in force from its start date up to, but not including, its end date.</li>
     * </ul>
     */
    public List<HoldingDto> list(String username, long portfolioId, LocalDate asOfDate) {
        portfolios.get(username, portfolioId);   // 404 unless it belongs to the user
        List<Holding> rows = holdings.findByPortfolioIdOrderBySecurityNameAscFromDateAsc(portfolioId);
        if (asOfDate == null) {
            return rows.stream().map(h -> HoldingDto.from(h, null, null, null, null)).toList();
        }

        List<Holding> inForce = rows.stream()
                .filter(h -> !asOfDate.isBefore(h.getFromDate()) && (h.getToDate() == null || asOfDate.isBefore(h.getToDate())))
                .toList();
        Set<Long> securityIds = inForce.stream().map(h -> h.getSecurity().getId()).collect(Collectors.toSet());
        Map<Long, Price> priceBySecurity = securityIds.isEmpty() ? Map.of()
                : prices.findLatestOnOrBefore(securityIds, asOfDate).stream()
                        .collect(Collectors.toMap(Price::getSecurityId, p -> p));

        Map<Long, Price> previousBySecurity = securityIds.isEmpty() ? Map.of()
                : prices.findPreviousBefore(securityIds, asOfDate).stream()
                        .collect(Collectors.toMap(Price::getSecurityId, p -> p));

        // book value: the cost of what is still held, by the average cost method over the trades up to the date
        Map<Long, BigDecimal> bookValues = securityIds.isEmpty() ? Map.of()
                : AverageCost.bookValues(transactions.findTrades(portfolioId, securityIds, asOfDate));

        // values are rounded to the minor units of the security's currency
        Set<String> codes = inForce.stream().map(h -> h.getSecurity().getCurrency())
                .filter(c -> c != null).collect(Collectors.toSet());
        Map<String, Integer> decimals = new HashMap<>();
        for (Currency c : currencies.findAllById(codes)) {
            if (c.getMinorUnits() != null) decimals.put(c.getCode(), c.getMinorUnits().intValue());
        }

        return inForce.stream()
                .map(h -> HoldingDto.from(h, priceBySecurity.get(h.getSecurity().getId()),
                        previousBySecurity.get(h.getSecurity().getId()),
                        bookValues.get(h.getSecurity().getId()), decimals.get(h.getSecurity().getCurrency())))
                .toList();
    }
}
