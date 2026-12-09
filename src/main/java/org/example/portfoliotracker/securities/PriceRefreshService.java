package org.example.portfoliotracker.securities;

import org.example.portfoliotracker.holdings.HoldingRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Brings the price table up to date every day at 23:00 London time: for every security and each price source, the
 * prices from the source's latest stored day (fetched again, as it may have been saved intraday) up to today. A security with no stored price from a
 * source starts at the earliest date it was held in any portfolio (and is skipped if it has never been held).
 */
@Service
public class PriceRefreshService {

    private static final Logger log = LoggerFactory.getLogger(PriceRefreshService.class);
    static final ZoneId LONDON = ZoneId.of("Europe/London");

    private final SecurityRepository securities;
    private final PriceRepository priceRepository;
    private final HoldingRepository holdings;
    private final PriceService priceService;
    private final PriceHistoryService history;

    public PriceRefreshService(SecurityRepository securities, PriceRepository priceRepository,
                               HoldingRepository holdings, PriceService priceService, PriceHistoryService history) {
        this.securities = securities;
        this.priceRepository = priceRepository;
        this.holdings = holdings;
        this.priceService = priceService;
        this.history = history;
    }

    /** The outcome of a refresh of all securities. */
    public record Result(int pricesStored, int securitiesFailed) {
    }

    @Scheduled(cron = "0 0 23 * * *", zone = "Europe/London")
    public void scheduledRefresh() {
        refreshAll();
    }

    /** Refreshes the prices of every security (what the schedule does); a security that fails is logged and skipped. */
    public Result refreshAll() {
        return refreshAll(false);
    }

    /**
     * Fetches the prices of every security again from the date of its earliest holding up to today, whatever is
     * already stored (a security never held is skipped); a security that fails is logged and skipped.
     */
    public Result refreshAllHistory() {
        return refreshAll(true);
    }

    private Result refreshAll(boolean fromEarliestHolding) {
        LocalDate today = LocalDate.now(LONDON);
        int written = 0;
        int failed = 0;
        for (Security security : securities.findAllByOrderByNameAsc()) {
            try {
                written += refresh(security.getId(), today, fromEarliestHolding);
            } catch (RuntimeException e) {
                failed++;
                log.warn("Could not refresh the prices of security {}: {}", security.getId(), e.toString());
            }
        }
        log.info("Price refresh: {} price(s) inserted or changed, {} security(ies) failed", written, failed);
        return new Result(written, failed);
    }

    /** Fetches the missing prices of each source for one security up to {@code today}; returns how many were stored. */
    int refresh(long securityId, LocalDate today) {
        return refresh(securityId, today, false);
    }

    private int refresh(long securityId, LocalDate today, boolean fromEarliestHolding) {
        int written = 0;
        for (String source : new String[] {Price.SOURCE_YAHOO, Price.SOURCE_FT}) {
            try {
                written += refresh(securityId, source, today, fromEarliestHolding);
            } catch (RuntimeException e) {   // one source failing must not stop the other
                log.warn("Could not refresh the {} prices of security {}: {}", source, securityId, e.toString());
            }
        }
        return written;
    }

    private int refresh(long securityId, String source, LocalDate today, boolean fromEarliestHolding) {
        LocalDate latest = fromEarliestHolding ? null : priceRepository.findLatestDate(securityId, source);
        // the latest stored day is fetched again: a price saved while its market was open is not final
        LocalDate start = latest != null ? latest : holdings.findEarliestFromDate(securityId);
        if (start == null || start.isAfter(today)) return 0;
        int written = 0;
        // one request covers a limited number of days
        for (LocalDate from = start; !from.isAfter(today); from = from.plusDays(PriceService.MAX_DAYS + 1)) {
            LocalDate to = from.plusDays(PriceService.MAX_DAYS).isAfter(today) ? today : from.plusDays(PriceService.MAX_DAYS);
            written += history.store(securityId, priceService.sourcePrices(securityId, source, from, to));
        }
        return written;
    }
}
