package com.carle7.portfoliotracker.holdings;

import com.carle7.portfoliotracker.cash.CashService;
import com.carle7.portfoliotracker.cash.CashSummaryDto;
import com.carle7.portfoliotracker.currencies.Currency;
import com.carle7.portfoliotracker.currencies.CurrencyRepository;
import com.carle7.portfoliotracker.fx.FxRateService;
import com.carle7.portfoliotracker.user.AppUserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/** The value of a portfolio's holdings on a series of dates, in a reference currency (for the graphs). */
@Service
@Transactional(readOnly = true)
public class HoldingHistoryService {

    /** Longest period one request may cover. */
    static final int MAX_DAYS = 3660;
    /** The most dates sampled: a longer period is sampled at a regular step. */
    static final int MAX_POINTS = 60;

    private final HoldingService holdings;
    private final CashService cash;
    private final FxRateService fx;
    private final CurrencyRepository currencies;
    private final AppUserRepository users;

    public HoldingHistoryService(HoldingService holdings, CashService cash, FxRateService fx,
                                 CurrencyRepository currencies, AppUserRepository users) {
        this.holdings = holdings;
        this.cash = cash;
        this.fx = fx;
        this.currencies = currencies;
        this.users = users;
    }

    /**
     * The holdings valued on each sampled date from {@code from} to {@code to} inclusive (the first and last dates are
     * always sampled; weekends are skipped when every day is sampled), each currency converted at that date's rate.
     *
     * @param include the holdings to count, as "portfolioId:securityId" (null for all of them)
     * @throws ResponseStatusException 400 for a bad period or reference currency; 404 if the portfolio is not the user's
     */
    public HoldingHistoryDto history(String username, long portfolioId, LocalDate from, LocalDate to,
                                     String referenceCurrency, boolean includeCash, java.util.Set<String> include) {
        if (to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The end date cannot be before the start date.");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ask for at most " + MAX_DAYS + " days at a time.");
        }
        String reference = referenceCurrency == null || referenceCurrency.isBlank()
                ? users.findByUsername(username).map(u -> u.getReferenceCurrency()).orElse("GBP")
                : referenceCurrency.trim().toUpperCase(Locale.ROOT);
        Currency info = currencies.findById(reference).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown currency: " + reference + "."));
        if (info.isFund() || info.getMinorUnits() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, reference + " cannot be used as the reference currency.");
        }

        List<HoldingHistoryDto.Point> points = new ArrayList<>();
        TreeSet<String> missing = new TreeSet<>();
        for (LocalDate date : sampleDates(from, to)) {
            points.add(point(username, portfolioId, date, reference, includeCash, include, missing));
        }
        return new HoldingHistoryDto(reference, points, List.copyOf(missing));
    }

    /** Every day (not weekends) for a short period, else every n-th day so that about {@link #MAX_POINTS} are sampled. */
    static List<LocalDate> sampleDates(LocalDate from, LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to);
        int step = (int) Math.max(1, (days + MAX_POINTS - 1) / MAX_POINTS);
        TreeSet<LocalDate> dates = new TreeSet<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(step)) {
            boolean weekend = d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY;
            if (step > 1 || !weekend) dates.add(d);
        }
        dates.add(from);
        dates.add(to);
        return List.copyOf(dates);
    }

    private HoldingHistoryDto.Point point(String username, long portfolioId, LocalDate date, String reference,
                                          boolean includeCash, java.util.Set<String> include, TreeSet<String> missing) {
        BigDecimal market = BigDecimal.ZERO;
        BigDecimal book = BigDecimal.ZERO;
        BigDecimal gain = BigDecimal.ZERO;
        Map<Long, BigDecimal> bySecurity = new LinkedHashMap<>();
        Map<Long, String> names = new LinkedHashMap<>();
        Map<Long, BigDecimal> prices = new LinkedHashMap<>();
        for (HoldingDto h : holdings.list(username, portfolioId, date)) {
            if (h.currency() == null || (include != null && !include.contains(h.portfolioId() + ":" + h.securityId()))) continue;
            Optional<FxRateService.Rate> rate = fx.rate(h.currency(), reference, date);
            if (rate.isEmpty()) {
                missing.add(h.currency().trim());
                continue;
            }
            BigDecimal r = rate.get().rate();
            if (h.marketValue() != null) {
                BigDecimal v = h.marketValue().multiply(r);
                market = market.add(v);
                bySecurity.merge(h.securityId(), v, BigDecimal::add);
                names.putIfAbsent(h.securityId(), h.securityName());
                prices.putIfAbsent(h.securityId(), h.price());
            }
            if (h.bookValue() != null) book = book.add(h.bookValue().multiply(r));
            if (h.marketValue() != null && h.bookValue() != null) {
                gain = gain.add(h.marketValue().subtract(h.bookValue()).multiply(r));
            }
        }
        List<HoldingHistoryDto.Item> items = new ArrayList<>();
        bySecurity.forEach((id, v) -> items.add(new HoldingHistoryDto.Item(id, names.get(id), round(v), prices.get(id))));
        items.sort(Comparator.comparing(HoldingHistoryDto.Item::marketValue).reversed());
        if (includeCash) {
            // with a selection, the cash of the portfolios that have a selected holding
            java.util.Set<Long> includedPortfolios = include == null ? java.util.Set.of() : include.stream()
                    .map(k -> Long.valueOf(k.substring(0, k.indexOf(':')))).collect(java.util.stream.Collectors.toSet());
            BigDecimal cashTotal = BigDecimal.ZERO;
            for (CashSummaryDto.Balance b : cash.summary(username, portfolioId, date).balances()) {
                if (include != null && !includedPortfolios.contains(b.portfolioId())) continue;
                Optional<FxRateService.Rate> rate = fx.rate(b.currency(), reference, date);
                if (rate.isEmpty()) {
                    missing.add(b.currency().trim());
                    continue;
                }
                cashTotal = cashTotal.add(b.amount().multiply(rate.get().rate()));
            }
            market = market.add(cashTotal);
            book = book.add(cashTotal);
            items.add(new HoldingHistoryDto.Item(null, "Cash", round(cashTotal), null));
        }
        return new HoldingHistoryDto.Point(date, round(market), round(book), round(gain), items);
    }

    private static BigDecimal round(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
