package org.example.portfoliotracker.holdings;

import org.example.portfoliotracker.currencies.Currency;
import org.example.portfoliotracker.currencies.CurrencyRepository;
import org.example.portfoliotracker.portfolios.PortfolioService;
import org.example.portfoliotracker.securities.Price;
import org.example.portfoliotracker.securities.PriceRepository;
import org.example.portfoliotracker.securities.Security;
import org.example.portfoliotracker.securities.SecurityRepository;
import org.example.portfoliotracker.trades.TransactionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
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
    private final SecurityRepository securities;

    public HoldingService(PortfolioService portfolios, HoldingRepository holdings, PriceRepository prices,
                          CurrencyRepository currencies, TransactionRepository transactions,
                          SecurityRepository securities) {
        this.securities = securities;
        this.transactions = transactions;
        this.portfolios = portfolios;
        this.holdings = holdings;
        this.prices = prices;
        this.currencies = currencies;
    }

    /**
     * The holdings of a portfolio and of all its sub-portfolios, at any depth (404 if the portfolio is not the
     * user's), by security name then start date. Each holding says which portfolio it belongs to.
     * <ul>
     *   <li>Without {@code asOfDate}: every holding period, past and current, with no valuation.</li>
     *   <li>With {@code asOfDate}: only the holdings in force on that date, each valued at the latest price on
     *       or before it, with its book value (average cost method) and average price from the trades of its
     *       portfolio up to that date. A holding is in force from its start date up to, but not including, its end date.</li>
     * </ul>
     */
    public List<HoldingDto> list(String username, long portfolioId, LocalDate asOfDate) {
        return list(username, portfolioId, asOfDate, null);
    }

    /**
     * As {@link #list(String, long, LocalDate)}, and with {@code versusDate} the holdings are compared with that
     * earlier date: {@code previousPrice} is the latest price on or before it, and {@code dayGain} the change in value
     * since then (quantity x (price - previousPrice)). Without it the comparison is with the price before the latest.
     *
     * @throws ResponseStatusException 400 if {@code versusDate} is given without {@code asOfDate}, or is not before it
     */
    public List<HoldingDto> list(String username, long portfolioId, LocalDate asOfDate, LocalDate versusDate) {
        if (versusDate != null) {
            if (asOfDate == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "versusDate needs an asOfDate to compare with.");
            }
            if (!versusDate.isBefore(asOfDate)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "versusDate must be earlier than asOfDate.");
            }
        }
        portfolios.getActive(username, portfolioId);   // 404 unless it belongs to the user
        List<HoldingRepository.HoldingRow> all = holdings.findUnderPortfolio(portfolioId);   // one recursive query
        List<HoldingRepository.HoldingRow> rows = asOfDate == null ? all : all.stream()
                .filter(h -> !asOfDate.isBefore(h.getFromDate()) && (h.getToDate() == null || asOfDate.isBefore(h.getToDate())))
                .toList();
        if (rows.isEmpty()) {
            return List.of();
        }

        Set<Long> securityIds = rows.stream().map(HoldingRepository.HoldingRow::getSecurityId).collect(Collectors.toSet());
        Map<Long, Security> securityById = securities.findWithIdentifiersByIdIn(securityIds).stream()
                .collect(Collectors.toMap(Security::getId, s -> s));
        Comparator<HoldingDto> order = Comparator.comparing(HoldingDto::securityName)
                .thenComparing(HoldingDto::fromDate).thenComparing(HoldingDto::portfolioName)
                .thenComparing(HoldingDto::id);

        if (asOfDate == null) {
            return rows.stream().map(h -> HoldingDto.from(h, securityById.get(h.getSecurityId()), null, null, null, null))
                    .sorted(order).toList();
        }

        Map<Long, Price> priceBySecurity = prices.findLatestOnOrBefore(securityIds, asOfDate).stream()
                .collect(Collectors.toMap(Price::getSecurityId, p -> p));
        // the price before the latest one; with a versusDate, the latest price on or before it - unless that is the
        // price in use itself (the security has not traded since versusDate), when the day's change is the one into
        // that latest price, from the one before it, rather than a change of nothing
        Map<Long, Price> beforeLatest = prices.findPreviousBefore(securityIds, asOfDate).stream()
                .collect(Collectors.toMap(Price::getSecurityId, p -> p));
        Map<Long, Price> previousBySecurity = new HashMap<>(beforeLatest);
        if (versusDate != null) {
            previousBySecurity.clear();
            prices.findLatestOnOrBefore(securityIds, versusDate).forEach(p -> {
                Price latest = priceBySecurity.get(p.getSecurityId());
                Price previous = latest != null && !p.getDate().isBefore(latest.getDate())
                        ? beforeLatest.get(p.getSecurityId()) : p;
                if (previous != null) previousBySecurity.put(p.getSecurityId(), previous);
            });
        }

        // book value: the cost of what is still held, by the average cost method over the trades of each portfolio
        // up to the date (one query for all the portfolios)
        Set<Long> portfolioIds = rows.stream().map(HoldingRepository.HoldingRow::getPortfolioId).collect(Collectors.toSet());
        Map<Long, Map<Long, BigDecimal>> bookValues = new HashMap<>();
        transactions.findTradesInPortfolios(portfolioIds, securityIds, asOfDate).stream()
                .collect(Collectors.groupingBy(TransactionRepository.PortfolioTradeLine::portfolioId,
                        Collectors.mapping(TransactionRepository.PortfolioTradeLine::line, Collectors.toList())))
                .forEach((id, trades) -> bookValues.put(id, AverageCost.bookValues(trades)));

        // values are rounded to the minor units of the security's currency
        Set<String> codes = securityById.values().stream().map(Security::getCurrency)
                .filter(c -> c != null).collect(Collectors.toSet());
        Map<String, Integer> decimals = new HashMap<>();
        for (Currency c : currencies.findAllById(codes)) {
            if (c.getMinorUnits() != null) decimals.put(c.getCode(), c.getMinorUnits().intValue());
        }

        return rows.stream()
                .map(h -> {
                    Security security = securityById.get(h.getSecurityId());
                    return HoldingDto.from(h, security, priceBySecurity.get(h.getSecurityId()),
                            previousBySecurity.get(h.getSecurityId()),
                            bookValues.getOrDefault(h.getPortfolioId(), Map.of()).get(h.getSecurityId()),
                            decimals.get(security.getCurrency()));
                })
                .sorted(order).toList();
    }
}
