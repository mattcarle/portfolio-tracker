package org.example.portfoliotracker.holdings;

import org.example.portfoliotracker.securities.Security;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Keeps a security's holding history in a portfolio. A trade changes the quantity from its date onwards, so
 * the history is rebuilt as a series of periods of constant quantity (one {@link Holding} row each). Trades
 * may be dated in the past: later periods then shift too, and the trade is rejected if the quantity would go
 * negative at any date. Several trades on one day merge into a single period (no intraday history).
 */
@Component
@Transactional
public class HoldingLedger {

    private final HoldingRepository holdings;

    public HoldingLedger(HoldingRepository holdings) {
        this.holdings = holdings;
    }

    /** One period of constant quantity, starting at {@code from} and ending (exclusive) at {@code to}, or open. */
    private record Period(LocalDate from, LocalDate to, BigDecimal quantity) {
    }

    /**
     * Adds delta (negative to sell) to the quantity held from date onwards.
     *
     * @return the quantity held on date once the trade is applied
     * @throws ResponseStatusException 400 if the quantity would be negative on any date
     */
    public BigDecimal apply(long portfolioId, Security security, LocalDate date, BigDecimal delta) {
        List<Holding> existing = holdings.findByPortfolioIdAndSecurity_IdOrderByFromDateAscIdAsc(
                portfolioId, security.getId());

        // every date on which the quantity can change
        TreeSet<LocalDate> breaks = new TreeSet<>();
        breaks.add(date);
        for (Holding h : existing) {
            breaks.add(h.getFromDate());
            if (h.getToDate() != null) breaks.add(h.getToDate());
        }

        // the new quantity in each stretch between consecutive break dates (the last stretch is open-ended)
        List<LocalDate> starts = new ArrayList<>(breaks);
        List<BigDecimal> quantities = new ArrayList<>();
        BigDecimal onDate = null;
        for (LocalDate start : starts) {
            BigDecimal before = quantityOn(existing, start);
            BigDecimal after = start.isBefore(date) ? before : before.add(delta);
            if (after.signum() < 0) {
                throw start.equals(date)
                        ? bad("Cannot sell " + plain(delta.negate()) + ": only " + plain(before) + " held on " + date + ".")
                        : bad("This sale would leave a negative holding (" + plain(after) + ") from " + start + ".");
            }
            quantities.add(after);
            if (start.equals(date)) onDate = after;
        }

        // merge neighbouring stretches with the same quantity; zero quantity means nothing held
        List<Period> wanted = new ArrayList<>();
        for (int i = 0; i < starts.size(); i++) {
            BigDecimal q = quantities.get(i);
            if (q.signum() == 0) continue;
            LocalDate end = i + 1 < starts.size() ? starts.get(i + 1) : null;
            Period last = wanted.isEmpty() ? null : wanted.get(wanted.size() - 1);
            if (last != null && last.to() != null && last.to().equals(starts.get(i)) && last.quantity().compareTo(q) == 0) {
                wanted.set(wanted.size() - 1, new Period(last.from(), end, q));
            } else {
                wanted.add(new Period(starts.get(i), end, q));
            }
        }

        // keep rows that are already right, replace the rest
        List<Holding> toDelete = new ArrayList<>(existing);
        List<Period> toInsert = new ArrayList<>();
        for (Period p : wanted) {
            Holding same = toDelete.stream().filter(h -> h.getFromDate().equals(p.from())
                    && java.util.Objects.equals(h.getToDate(), p.to())
                    && h.getQuantity().compareTo(p.quantity()) == 0).findFirst().orElse(null);
            if (same != null) toDelete.remove(same); else toInsert.add(p);
        }
        // delete first: a new open-ended row must not coexist with the old one (unique index on open rows)
        holdings.deleteAll(toDelete);
        holdings.flush();
        holdings.saveAll(toInsert.stream()
                .map(p -> new Holding(portfolioId, security, p.from(), p.to(), p.quantity())).toList());
        return onDate;
    }

    /** The quantity of a security held in a portfolio on a date (zero if none). */
    @Transactional(readOnly = true)
    public BigDecimal quantityHeld(long portfolioId, long securityId, LocalDate date) {
        return quantityOn(holdings.findByPortfolioIdAndSecurity_IdOrderByFromDateAscIdAsc(portfolioId, securityId), date);
    }

    /** The quantity held on a date under the existing rows. */
    private static BigDecimal quantityOn(List<Holding> rows, LocalDate date) {
        for (Holding h : rows) {
            if (!date.isBefore(h.getFromDate()) && (h.getToDate() == null || date.isBefore(h.getToDate()))) {
                return h.getQuantity();
            }
        }
        return BigDecimal.ZERO;
    }

    private static String plain(BigDecimal n) {
        return n.stripTrailingZeros().toPlainString();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
