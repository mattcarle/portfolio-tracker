package com.carle7.portfoliotracker.fx;

import com.carle7.portfoliotracker.holdings.HoldingRepository;
import com.carle7.portfoliotracker.securities.PriceSource;
import com.carle7.portfoliotracker.securities.SecurityRepository;
import com.carle7.portfoliotracker.securities.SecurityTradedEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import com.carle7.portfoliotracker.securities.YahooFinanceClient;
import com.carle7.portfoliotracker.trades.CashBalanceRepository;
import com.carle7.portfoliotracker.trades.CurrencyExchangedEvent;
import com.carle7.portfoliotracker.user.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Exchange rates between currencies. The rates are fetched from Yahoo Finance (the pair {@code GBPUSD=X} is the number of
 * dollars one pound buys) for every currency that has been held, as securities or as cash, against the reference
 * currency of each user, every day at 23:10 London time or on request, and kept in the {@code fx_rate} table.
 */
@Service
public class FxRateService {

    private static final Logger log = LoggerFactory.getLogger(FxRateService.class);
    private static final ZoneId LONDON = ZoneId.of("Europe/London");
    /** The most days asked of Yahoo in one request. */
    private static final int CHUNK_DAYS = 3000;
    /** Rates are kept to this many decimal places (the column's scale). */
    private static final int SCALE = 10;

    /** A rate found: {@code rate} units of the other currency per unit of the first, taken from the {@code date} it is for. */
    public record Rate(BigDecimal rate, LocalDate date) {
    }

    /** The outcome of a refresh. */
    public record Result(int ratesStored, int pairsFailed) {
    }

    private final FxRateRepository rates;
    private final YahooFinanceClient yahoo;
    private final HoldingRepository holdings;
    private final CashBalanceRepository cashBalances;
    private final AppUserRepository users;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final SecurityRepository securities;
    private final boolean loadOnTrade;

    public FxRateService(FxRateRepository rates, YahooFinanceClient yahoo, HoldingRepository holdings,
                         CashBalanceRepository cashBalances, AppUserRepository users, Clock clock,
                         PlatformTransactionManager transactions, SecurityRepository securities,
                         @Value("${app.prices.load-on-trade:true}") boolean loadOnTrade) {
        this.securities = securities;
        this.loadOnTrade = loadOnTrade;
        this.rates = rates;
        this.yahoo = yahoo;
        this.holdings = holdings;
        this.cashBalances = cashBalances;
        this.users = users;
        this.clock = clock;
        // the trade's transaction has already committed when a trade event is handled, so writes need one of their own
        this.tx = new TransactionTemplate(transactions);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** After a trade has committed, makes sure the rates from its date on exist; a failure is logged, never the trade's. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onSecurityTraded(SecurityTradedEvent event) {
        if (!loadOnTrade) return;
        try {
            String currency = securities.findById(event.securityId()).map(sec -> sec.getCurrency()).orElse(null);
            if (currency == null) return;
            int written = loadHistory(currency.trim(), event.tradeDate());
            log.info("Loaded {} FX rate(s) for {} from {}", written, currency, event.tradeDate());
        } catch (RuntimeException e) {
            log.warn("Could not load FX rates for security {} from {}: {}", event.securityId(), event.tradeDate(), e.toString());
        }
    }

    /** After an FX trade has committed, makes sure its currencies' rates exist from its date; a failure is only logged. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onCurrencyExchanged(CurrencyExchangedEvent event) {
        if (!loadOnTrade) return;
        for (String currency : List.of(event.fromCurrency(), event.toCurrency())) {
            try {
                loadHistory(currency, event.date());
            } catch (RuntimeException e) {
                log.warn("Could not load FX rates for {} from {}: {}", currency, event.date(), e.toString());
            }
        }
    }

    /**
     * The rate on a date as Yahoo has it now: its latest close in the week up to the date, of the pair or else of the
     * pair the other way round. If Yahoo has neither or cannot be reached, the stored rate.
     */
    public Optional<Rate> quote(String from, String to, LocalDate date) {
        String base = from.trim().toUpperCase();
        String quote = to.trim().toUpperCase();
        if (base.equals(quote)) return Optional.of(new Rate(BigDecimal.ONE, date));
        try {
            Optional<Rate> direct = latestClose(base + quote + "=X", date);
            if (direct.isPresent()) return direct;
            Optional<Rate> inverse = latestClose(quote + base + "=X", date);
            if (inverse.isPresent()) {
                return inverse.map(r -> new Rate(BigDecimal.ONE.divide(r.rate(), SCALE, RoundingMode.HALF_UP), r.date()));
            }
        } catch (RuntimeException e) {
            log.warn("Could not look up the {}/{} rate on {}: {}", base, quote, date, e.toString());
        }
        return rate(base, quote, date);
    }

    private Optional<Rate> latestClose(String symbol, LocalDate date) {
        return yahoo.closingPrices(symbol, date.minusDays(7), date).closes().stream()
                .filter(c -> c.close().signum() > 0 && !c.date().isAfter(date))
                .max(java.util.Comparator.comparing(PriceSource.DailyClose::date))
                .map(c -> new Rate(c.close(), c.date()));
    }

    /**
     * Makes sure rates between the currency and each user's reference currency exist from {@code from} to today. What is
     * stored for a pair is treated as one unbroken run, so only the days before it and after it are fetched (the last
     * stored day again, as it may not be final). Returns how many rates were inserted or changed.
     */
    public int loadHistory(String currency, LocalDate from) {
        LocalDate today = LocalDate.now(clock.withZone(LONDON));
        if (from.isAfter(today.plusDays(1))) return 0;
        int written = 0;
        for (String reference : new TreeSet<>(users.findReferenceCurrencies().stream().map(String::trim).toList())) {
            if (reference.equals(currency)) continue;
            try {
                LocalDate first = earliestStored(currency, reference);
                LocalDate last = latestStored(currency, reference);
                if (first == null) {
                    written += fetchEither(currency, reference, from, today);
                    continue;
                }
                if (from.isBefore(first)) written += fetchEither(currency, reference, from, first.minusDays(1));
                if (last.isBefore(today)) written += fetchEither(currency, reference, last, today);
            } catch (RuntimeException e) {   // one pair failing must not stop the others
                log.warn("Could not load the {}/{} rates: {}", currency, reference, e.toString());
            }
        }
        return written;
    }

    private LocalDate earliestStored(String base, String quote) {
        LocalDate direct = rates.findEarliestDate(base, quote);
        LocalDate inverse = rates.findEarliestDate(quote, base);
        return direct == null ? inverse : inverse == null ? direct : direct.isBefore(inverse) ? direct : inverse;
    }

    /** Fetches the pair as Yahoo quotes it, or the other way round if Yahoo has nothing for it. */
    private int fetchEither(String base, String quote, LocalDate from, LocalDate to) {
        int written = fetch(base, quote, from, to);
        if (written == 0 && rates.findLatestDate(base, quote) == null && rates.findLatestDate(quote, base) == null) {
            written = fetch(quote, base, from, to);
        }
        return written;
    }

    // ---- looking rates up

    /**
     * The rate to convert an amount in {@code from} to {@code to} on a date: the latest rate dated on or before it. The
     * stored pair may be the other way round, then its inverse is used. 1 if the currencies are the same. Empty if
     * no rate is stored for the pair.
     */
    public Optional<Rate> rate(String from, String to, LocalDate date) {
        String base = from.trim().toUpperCase();
        String quote = to.trim().toUpperCase();
        if (base.equals(quote)) return Optional.of(new Rate(BigDecimal.ONE, date));
        Optional<FxRate> direct = rates.findFirstByBaseCurrencyAndQuoteCurrencyAndDateLessThanEqualOrderByDateDescIdAsc(base, quote, date);
        Optional<FxRate> inverse = rates.findFirstByBaseCurrencyAndQuoteCurrencyAndDateLessThanEqualOrderByDateDescIdAsc(quote, base, date);
        // when both directions are stored, the later one is used
        if (direct.isPresent() && (inverse.isEmpty() || !inverse.get().getDate().isAfter(direct.get().getDate()))) {
            return Optional.of(new Rate(direct.get().getRate(), direct.get().getDate()));
        }
        return inverse.map(r -> new Rate(BigDecimal.ONE.divide(r.getRate(), SCALE, RoundingMode.HALF_UP), r.getDate()));
    }

    // ---- fetching rates

    @Scheduled(cron = "0 10 23 * * *", zone = "Europe/London")
    public void scheduledRefresh() {
        refreshAll(false);
    }

    /**
     * Fetches the rates of every currency in use against each user's reference currency. Normally from the latest day stored
     * for the pair (fetched again, as it may have been saved before the day closed) up to today; with
     * {@code fromEarliestUse} from the date the currency was first held, whatever is stored. A pair that fails is
     * logged and skipped.
     */
    public Result refreshAll(boolean fromEarliestUse) {
        LocalDate today = LocalDate.now(clock.withZone(LONDON));
        int stored = 0;
        int failed = 0;
        for (String reference : new TreeSet<>(users.findReferenceCurrencies().stream().map(String::trim).toList())) {
            for (String currency : currenciesInUse()) {
                if (currency.equals(reference)) continue;
                try {
                    stored += refreshPair(currency, reference, today, fromEarliestUse);
                } catch (RuntimeException e) {
                    failed++;
                    log.warn("Could not refresh the {}/{} rates: {}", currency, reference, e.toString());
                }
            }
        }
        log.info("FX rate refresh: {} rate(s) inserted or changed, {} pair(s) failed", stored, failed);
        return new Result(stored, failed);
    }

    /** The currencies that have been held, as securities or as cash, without repeats. */
    List<String> currenciesInUse() {
        TreeSet<String> codes = new TreeSet<>();
        holdings.findHeldCurrencies().forEach(c -> codes.add(c.trim()));
        cashBalances.findCurrencies().forEach(c -> codes.add(c.trim()));
        return new ArrayList<>(codes);
    }

    private int refreshPair(String base, String quote, LocalDate today, boolean fromEarliestUse) {
        LocalDate earliest = earliestUse(base);
        LocalDate latest = fromEarliestUse ? null : latestStored(base, quote);
        LocalDate start = latest != null ? latest : earliest;
        if (start == null || start.isAfter(today)) return 0;

        // the pair as Yahoo quotes it; if it has none (an unusual pair) the other way round is tried
        int written = fetch(base, quote, start, today);
        if (written == 0 && rates.findLatestDate(base, quote) == null && rates.findLatestDate(quote, base) == null) {
            written = fetch(quote, base, start, today);
        }
        return written;
    }

    /** The date of the latest rate stored for the pair, in either direction; null if there is none. */
    private LocalDate latestStored(String base, String quote) {
        LocalDate direct = rates.findLatestDate(base, quote);
        LocalDate inverse = rates.findLatestDate(quote, base);
        return direct == null ? inverse : inverse == null ? direct : direct.isAfter(inverse) ? direct : inverse;
    }

    private LocalDate earliestUse(String currency) {
        LocalDate held = holdings.findEarliestFromDateInCurrency(currency);
        LocalDate cash = cashBalances.findEarliestDate(currency);
        return held == null ? cash : cash == null ? held : held.isBefore(cash) ? held : cash;
    }

    /** Fetches and stores the rates of a pair from..to, returning how many were inserted or changed. */
    private int fetch(String base, String quote, LocalDate from, LocalDate to) {
        String symbol = base + quote + "=X";
        int written = 0;
        for (LocalDate start = from; !start.isAfter(to); start = start.plusDays(CHUNK_DAYS + 1)) {
            LocalDate stop = start.plusDays(CHUNK_DAYS).isAfter(to) ? to : start.plusDays(CHUNK_DAYS);
            written += store(base, quote, yahoo.closingPrices(symbol, start, stop).closes());
        }
        return written;
    }

    /** Inserts new rates and corrects changed ones; returns how many were. */
    int store(String base, String quote, List<PriceSource.DailyClose> closes) {
        if (closes.isEmpty()) return 0;
        LocalDate first = closes.stream().map(PriceSource.DailyClose::date).min(LocalDate::compareTo).orElseThrow();
        LocalDate last = closes.stream().map(PriceSource.DailyClose::date).max(LocalDate::compareTo).orElseThrow();
        Integer count = tx.execute(status -> {
            Map<LocalDate, FxRate> existing = new HashMap<>();
            rates.findByBaseCurrencyAndQuoteCurrencyAndDateBetween(base, quote, first, last)
                    .stream().filter(r -> FxRate.SOURCE_YAHOO.equals(r.getSource())).forEach(r -> existing.put(r.getDate(), r));
            List<FxRate> toSave = new ArrayList<>();
            for (PriceSource.DailyClose close : closes) {
                BigDecimal value = close.close().setScale(SCALE, RoundingMode.HALF_UP);
                if (value.signum() <= 0) continue;
                FxRate rate = existing.get(close.date());
                if (rate == null) {
                    FxRate created = new FxRate(base, quote, close.date(), value, FxRate.SOURCE_YAHOO);
                    created.setAsOf(close.asOf());
                    toSave.add(created);
                } else if (rate.getRate().compareTo(value) != 0 || !Objects.equals(rate.getAsOf(), close.asOf())) {
                    rate.setRate(value);
                    rate.setAsOf(close.asOf());
                    toSave.add(rate);
                }
            }
            rates.saveAll(toSave);
            return toSave.size();
        });
        return count == null ? 0 : count;
    }
}
