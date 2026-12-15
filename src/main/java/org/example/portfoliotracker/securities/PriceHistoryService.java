package org.example.portfoliotracker.securities;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Keeps the price table filled for securities that are traded. After a trade has committed, prices from the
 * trade date up to the latest available date are fetched from Yahoo Finance and FT.com (a row per source), except for the dates the table
 * already covers. A failure here is logged and never affects the trade.
 */
@Service
public class PriceHistoryService {

    private static final Logger log = LoggerFactory.getLogger(PriceHistoryService.class);

    private final SecurityRepository securities;
    private final PriceRepository priceRepository;
    private final PriceService priceService;
    private final Clock clock;
    private final TransactionTemplate writeInOwnTransaction;
    private final boolean loadOnTrade;

    @Autowired
    public PriceHistoryService(SecurityRepository securities, PriceRepository priceRepository,
                               PriceService priceService, Clock clock, PlatformTransactionManager transactions,
                               @Value("${app.prices.load-on-trade:true}") boolean loadOnTrade) {
        this.securities = securities;
        this.priceRepository = priceRepository;
        this.priceService = priceService;
        this.clock = clock;
        this.loadOnTrade = loadOnTrade;
        // the trade's transaction has already committed when this runs, so writes need a transaction of their own
        this.writeInOwnTransaction = new TransactionTemplate(transactions);
        this.writeInOwnTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onSecurityTraded(SecurityTradedEvent event) {
        if (!loadOnTrade) return;
        try {
            int written = loadHistory(event.securityId(), event.tradeDate());
            log.info("Loaded {} price(s) for security {} from {}", written, event.securityId(), event.tradeDate());
        } catch (RuntimeException e) {
            log.warn("Could not load prices for security {} from {}: {}", event.securityId(), event.tradeDate(),
                    e.toString());
        }
    }

    /**
     * Makes sure the price table holds prices for the security from {@code from} to the latest available date.
     * What is stored is treated as one unbroken run from its first to its last date, so only the dates before it
     * (if {@code from} is earlier) and after it are fetched. The last stored day is fetched again until a later
     * day exists, because a price saved while its market was open is not final.
     *
     * @return the number of prices inserted or changed
     */
    public int loadHistory(long securityId, LocalDate from) {
        LocalDate today = LocalDate.now(clock);
        LocalDate end = today.plusDays(1);   // a market ahead of UTC may already be on tomorrow's date
        if (from.isAfter(end)) return 0;     // a future-dated trade has no prices yet
        Security security = securities.findWithIdentifiersById(securityId).orElse(null);
        if (security == null) return 0;
        // priced by Yahoo (a ticker) or by FT (an FT symbol, or an ISIN and currency)
        if (security.identifier(IdentifierType.TICKER) == null && PriceService.ftSymbol(security) == null) return 0;

        // what is already in the table decides what to fetch
        PriceRepository.DateRange stored = priceRepository.findDateRange(securityId);
        List<LocalDate[]> missing = new ArrayList<>();
        if (stored.first() == null) {
            missing.add(new LocalDate[] {from, end});
        } else {
            if (from.isBefore(stored.first())) {
                missing.add(new LocalDate[] {from, stored.first().minusDays(1)});
            }
            if (stored.last().isBefore(today)) {
                missing.add(new LocalDate[] {stored.last(), end});
            }
        }

        int written = 0;
        for (LocalDate[] range : missing) {
            // one request covers a limited number of days
            for (LocalDate start = range[0]; !start.isAfter(range[1]); start = start.plusDays(PriceService.MAX_DAYS + 1)) {
                LocalDate stop = start.plusDays(PriceService.MAX_DAYS);
                if (stop.isAfter(range[1])) stop = range[1];
                List<PriceDto> fetched = priceService.allClosingPrices(securityId, start, stop).prices();
                written += store(securityId, fetched);
            }
        }
        return written;
    }

    /** Inserts new prices and corrects changed ones (each source has its own row per date); returns how many were. */
    int store(long securityId, List<PriceDto> fetched) {
        if (fetched.isEmpty()) return 0;
        LocalDate first = fetched.stream().map(PriceDto::date).min(LocalDate::compareTo).orElseThrow();
        LocalDate last = fetched.stream().map(PriceDto::date).max(LocalDate::compareTo).orElseThrow();
        Integer count = writeInOwnTransaction.execute(status -> {
            Map<String, Price> existing = new HashMap<>();
            priceRepository.findBySecurityIdAndDateBetween(securityId, first, last)
                    .forEach(p -> existing.put(p.getDate() + " " + p.getSource(), p));
            List<Price> toSave = new ArrayList<>();
            for (PriceDto dto : fetched) {
                Price price = existing.get(dto.date() + " " + dto.source());
                if (price == null) {
                    Price created = new Price(securityId, dto.date(), dto.price(), dto.source());
                    created.setAsOf(dto.asOf());
                    toSave.add(created);
                } else if (price.getPrice().compareTo(dto.price()) != 0 || !Objects.equals(price.getAsOf(), dto.asOf())) {
                    price.setPrice(dto.price());
                    price.setAsOf(dto.asOf());
                    toSave.add(price);
                }
            }
            priceRepository.saveAll(toSave);
            return toSave.size();
        });
        return count == null ? 0 : count;
    }
}
