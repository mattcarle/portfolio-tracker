package org.example.portfoliotracker.securities;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Finds a price to pre-fill when a trade is entered: the price table's close for the date if it has one,
 * otherwise the latest close on or before the date from Yahoo Finance (nothing is stored), otherwise whatever
 * earlier price the table has.
 */
@Service
public class SuggestedPriceService {

    private static final Logger log = LoggerFactory.getLogger(SuggestedPriceService.class);

    /** How far back from the date to look for a close, to get past weekends and holidays. */
    private static final int LOOK_BACK_DAYS = 10;

    private final PriceRepository priceRepository;
    private final PriceService priceService;

    public SuggestedPriceService(PriceRepository priceRepository, PriceService priceService) {
        this.priceRepository = priceRepository;
        this.priceService = priceService;
    }

    /** @return the price, or empty if there is none in the table and none from the market */
    public Optional<SuggestedPriceDto> suggest(long securityId, LocalDate date) {
        Optional<Price> stored = priceRepository.findLatestOnOrBefore(List.of(securityId), date).stream().findFirst();
        if (stored.isPresent() && stored.get().getDate().equals(date)) {
            return stored.map(SuggestedPriceService::fromTable);
        }
        try {
            List<PriceDto> closes = priceService.closingPrices(securityId, date.minusDays(LOOK_BACK_DAYS), date).prices();
            if (!closes.isEmpty()) {
                PriceDto latest = closes.get(closes.size() - 1);
                // the table's price is as good if it is not older than the market's
                if (stored.isEmpty() || latest.date().isAfter(stored.get().getDate())) {
                    return Optional.of(new SuggestedPriceDto(latest.date(), latest.price(), "MARKET"));
                }
            }
        } catch (RestClientException | ResponseStatusException e) {
            log.warn("Could not get a market price for security {} on {}: {}", securityId, date, e.toString());
        }
        return stored.map(SuggestedPriceService::fromTable);
    }

    private static SuggestedPriceDto fromTable(Price p) {
        return new SuggestedPriceDto(p.getDate(), p.getPrice(), "DATABASE");
    }
}
