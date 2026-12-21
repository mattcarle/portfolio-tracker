package org.example.portfoliotracker.holdings;

import org.example.portfoliotracker.cash.CashService;
import org.example.portfoliotracker.cash.CashSummaryDto;
import org.example.portfoliotracker.currencies.Currency;
import org.example.portfoliotracker.currencies.CurrencyRepository;
import org.example.portfoliotracker.fx.FxRateService;
import org.example.portfoliotracker.user.AppUserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

@Service
@Transactional(readOnly = true)
public class HoldingTotalsService {

    private final HoldingService holdings;
    private final CashService cash;
    private final FxRateService fx;
    private final CurrencyRepository currencies;
    private final AppUserRepository users;

    public HoldingTotalsService(HoldingService holdings, CashService cash, FxRateService fx,
                                CurrencyRepository currencies, AppUserRepository users) {
        this.holdings = holdings;
        this.cash = cash;
        this.fx = fx;
        this.currencies = currencies;
        this.users = users;
    }

    /** What is added up for one currency. */
    private static final class Sums {
        BigDecimal holdingsValue = BigDecimal.ZERO;
        BigDecimal holdingsBook = BigDecimal.ZERO;
        BigDecimal cash = BigDecimal.ZERO;
        BigDecimal gain = BigDecimal.ZERO;
        BigDecimal gainBase = BigDecimal.ZERO;
        BigDecimal dayGain = BigDecimal.ZERO;
        BigDecimal dayBase = BigDecimal.ZERO;
        boolean complete = true;
    }

    /**
     * The holdings of a portfolio and of its sub-portfolios valued on {@code asOfDate} (404 if the portfolio is not the
     * user's), added up per currency and then across currencies in a reference currency. Each currency is converted at
     * the latest exchange rate on or before the as-of date, so the totals are what the holdings are worth in the reference
     * currency on that date; gains and the day gain are converted the same way (a currency's movement against the reference
     * currency is not part of them). A currency with no stored rate is left out of the total and listed in
     * {@code missingRates}.
     *
     * @param versusDate        the date the day gain compares with, or null for the previous price
     * @param referenceCurrency the currency to add up in, or null for the user's own (GBP until they change it)
     * @param includeCash       whether the cash balances on the date are added in (to the market value and the book value)
     * @throws ResponseStatusException 400 if there is no as-of date, the versus date is not before it, or the reference
     *                                 currency is not an ordinary currency
     */
    public HoldingTotalsDto totals(String username, long portfolioId, LocalDate asOfDate, LocalDate versusDate,
                                   String referenceCurrency, boolean includeCash) {
        return totals(username, portfolioId, asOfDate, versusDate, referenceCurrency, includeCash, null);
    }

    /**
     * As above, counting only the holdings in {@code include} ("portfolioId:securityId"; null for all of them), and, with
     * cash, only the cash of the portfolios that have one of them.
     */
    public HoldingTotalsDto totals(String username, long portfolioId, LocalDate asOfDate, LocalDate versusDate,
                                   String referenceCurrency, boolean includeCash, java.util.Set<String> include) {
        if (asOfDate == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give the date to value the holdings at (asOfDate).");
        }
        String reference = referenceCurrency == null || referenceCurrency.isBlank()
                ? users.findByUsername(username).map(u -> u.getReferenceCurrency()).orElse("GBP")
                : referenceCurrency.trim().toUpperCase(Locale.ROOT);
        Currency referenceInfo = currencies.findById(reference).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown currency: " + reference + "."));
        if (referenceInfo.isFund() || referenceInfo.getMinorUnits() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, reference + " cannot be used as the reference currency.");
        }

        Map<String, Sums> byCurrency = new TreeMap<>();
        boolean complete = true;
        for (HoldingDto h : holdings.list(username, portfolioId, asOfDate, versusDate)) {
            if (include != null && !include.contains(h.portfolioId() + ":" + h.securityId())) continue;
            if (h.currency() == null) {
                complete = false;   // cannot be converted
                continue;
            }
            Sums s = byCurrency.computeIfAbsent(h.currency().trim(), c -> new Sums());
            if (h.marketValue() == null || h.bookValue() == null || h.dayGain() == null) s.complete = false;
            if (h.marketValue() != null) s.holdingsValue = s.holdingsValue.add(h.marketValue());
            if (h.bookValue() != null) s.holdingsBook = s.holdingsBook.add(h.bookValue());
            if (h.marketValue() != null && h.bookValue() != null) {
                s.gain = s.gain.add(h.marketValue().subtract(h.bookValue()));
                s.gainBase = s.gainBase.add(h.bookValue());
            }
            if (h.dayGain() != null && h.previousPrice() != null) {
                s.dayGain = s.dayGain.add(h.dayGain());
                s.dayBase = s.dayBase.add(h.quantity().multiply(h.previousPrice()));
            }
        }
        java.util.Set<Long> includedPortfolios = include == null ? java.util.Set.of() : include.stream()
                .map(k -> Long.valueOf(k.substring(0, k.indexOf(':')))).collect(java.util.stream.Collectors.toSet());
        if (includeCash) {
            for (CashSummaryDto.Balance b : cash.summary(username, portfolioId, asOfDate).balances()) {
                if (include != null && !includedPortfolios.contains(b.portfolioId())) continue;
                Sums s = byCurrency.computeIfAbsent(b.currency().trim(), c -> new Sums());
                s.cash = s.cash.add(b.amount());
            }
        }

        int digits = referenceInfo.getMinorUnits();
        List<HoldingTotalsDto.CurrencyTotal> list = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        Totals total = new Totals();
        for (Map.Entry<String, Sums> e : byCurrency.entrySet()) {
            Sums s = e.getValue();
            HoldingTotalsDto.Amounts local = amounts(s, BigDecimal.ONE, null);
            Optional<FxRateService.Rate> rate = fx.rate(e.getKey(), reference, asOfDate);
            if (rate.isEmpty()) {
                missing.add(e.getKey());
                list.add(new HoldingTotalsDto.CurrencyTotal(e.getKey(), local, null, null, null, false));
                continue;
            }
            HoldingTotalsDto.Amounts converted = amounts(s, rate.get().rate(), digits);
            total.add(converted);
            if (!s.complete) complete = false;
            list.add(new HoldingTotalsDto.CurrencyTotal(e.getKey(), local, rate.get().rate(), rate.get().date(), converted, s.complete));
        }
        return new HoldingTotalsDto(reference, asOfDate, versusDate, total.amounts(), list, missing, complete && missing.isEmpty());
    }

    /** The sums as amounts, multiplied by a rate and rounded to {@code digits} decimal places (unrounded if null). */
    private static HoldingTotalsDto.Amounts amounts(Sums s, BigDecimal rate, Integer digits) {
        return new HoldingTotalsDto.Amounts(
                convert(s.holdingsValue.add(s.cash), rate, digits), convert(s.holdingsBook.add(s.cash), rate, digits),
                convert(s.cash, rate, digits), convert(s.gain, rate, digits), convert(s.gainBase.add(s.cash), rate, digits),
                convert(s.dayGain, rate, digits), convert(s.dayBase, rate, digits));
    }

    private static BigDecimal convert(BigDecimal amount, BigDecimal rate, Integer digits) {
        BigDecimal value = amount.multiply(rate);
        return digits == null ? value : value.setScale(digits, RoundingMode.HALF_UP);
    }

    /** The converted amounts added up. */
    private static final class Totals {
        BigDecimal marketValue = BigDecimal.ZERO, bookValue = BigDecimal.ZERO, cash = BigDecimal.ZERO,
                gain = BigDecimal.ZERO, gainBase = BigDecimal.ZERO, dayGain = BigDecimal.ZERO, dayBase = BigDecimal.ZERO;

        void add(HoldingTotalsDto.Amounts a) {
            marketValue = marketValue.add(a.marketValue());
            bookValue = bookValue.add(a.bookValue());
            cash = cash.add(a.cash());
            gain = gain.add(a.gain());
            gainBase = gainBase.add(a.gainBase());
            dayGain = dayGain.add(a.dayGain());
            dayBase = dayBase.add(a.dayBase());
        }

        HoldingTotalsDto.Amounts amounts() {
            return new HoldingTotalsDto.Amounts(marketValue, bookValue, cash, gain, gainBase, dayGain, dayBase);
        }
    }
}
