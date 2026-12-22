package com.carle7.portfoliotracker.securities;

import com.carle7.portfoliotracker.user.AppUserRepository;
import com.carle7.portfoliotracker.currencies.CurrencyRepository;
import com.carle7.portfoliotracker.securities.SecurityResult.Identifiers;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@Transactional
public class SecurityService {

    private final SecurityRepository repository;
    private final CurrencyRepository currencies;
    private final PriceRepository prices;
    private final AppUserRepository users;

    public SecurityService(SecurityRepository repository, CurrencyRepository currencies, PriceRepository prices,
                           AppUserRepository users) {
        this.users = users;
        this.repository = repository;
        this.prices = prices;
        this.currencies = currencies;
    }

    @Transactional(readOnly = true)
    public List<SecurityDto> list() {
        Map<Long, PriceRepository.PriceStats> stats = new java.util.HashMap<>();
        prices.findStatsForAll().forEach(s -> stats.put(s.getSecurityId(), s));
        return repository.findAllByOrderByNameAsc().stream().map(s -> SecurityDto.from(s, stats.get(s.getId()))).toList();
    }

    @Transactional(readOnly = true)
    public SecurityDto get(long id) {
        return dto(find(id));
    }

    public SecurityDto create(SecurityRequest req) {
        return create(req, null);
    }

    /** Creates a security, recording the user who added it (by user name; may be null). */
    public SecurityDto create(SecurityRequest req, String username) {
        Map<IdentifierType, String> ids = normalizedIdentifiers(req.identifiers());
        checkNoConflict(ids, null);
        Security s = new Security(req.name().trim(), req.type(), validCurrency(req), exchange(req), priceDivisor(req), active(req));
        if (req.preferredSource() != null) s.setPreferredSource(req.preferredSource());
        if (username != null) users.findByUsername(username).ifPresent(u -> s.setCreatedBy(u.getId()));
        ids.forEach(s::setIdentifier);
        return save(s);
    }

    public SecurityDto update(long id, SecurityRequest req) {
        Security s = find(id);
        Map<IdentifierType, String> ids = normalizedIdentifiers(req.identifiers());
        checkNoConflict(ids, id);
        s.update(req.name().trim(), req.type(), validCurrency(req), exchange(req), priceDivisor(req), active(req));
        if (req.preferredSource() != null) s.setPreferredSource(req.preferredSource());
        // the request replaces all five identifier kinds: absent ones are removed
        for (IdentifierType type : List.of(IdentifierType.TICKER, IdentifierType.ISIN,
                IdentifierType.SEDOL, IdentifierType.CUSIP, IdentifierType.FT)) {
            s.setIdentifier(type, ids.get(type));
        }
        return save(s);
    }

    public void delete(long id) {
        Security s = find(id);
        try {
            repository.delete(s);
            repository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This security is used by holdings or transactions, so it cannot be deleted.");
        }
    }

    /**
     * For each candidate, the id of an existing security sharing any identifier with it (same type and
     * value), or null. The result list is parallel to the input.
     */
    @Transactional(readOnly = true)
    public List<Long> findMatchingSecurityIds(List<Identifiers> candidates) {
        List<Map<IdentifierType, String>> normalized = candidates.stream().map(this::normalizedIdentifiers).toList();
        List<String> values = normalized.stream().flatMap(m -> m.values().stream()).distinct().toList();
        List<IdentifierMatch> matches = values.isEmpty() ? List.of() : repository.findIdentifierMatches(values);
        List<Long> result = new ArrayList<>();
        for (Map<IdentifierType, String> ids : normalized) {
            result.add(matches.stream()
                    .filter(m -> m.value().equals(ids.get(m.type())))
                    .map(IdentifierMatch::securityId).findFirst().orElse(null));
        }
        return result;
    }

    private SecurityDto save(Security s) {
        try {
            return dto(repository.saveAndFlush(s));
        } catch (DataIntegrityViolationException e) {   // lost a race with a concurrent insert
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A security with that identifier already exists.");
        }
    }

    private SecurityDto dto(Security s) {
        return SecurityDto.from(s, prices.findStatsFor(s.getId()).stream().findFirst().orElse(null));
    }

    private Security find(long id) {
        return repository.findWithIdentifiersById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Security not found."));
    }

    /** Trims and upper-cases identifiers and drops blanks. */
    private Map<IdentifierType, String> normalizedIdentifiers(Identifiers ids) {
        Map<IdentifierType, String> out = new LinkedHashMap<>();
        out.put(IdentifierType.TICKER, clean(ids.symbol()));
        out.put(IdentifierType.ISIN, clean(ids.isin()));
        out.put(IdentifierType.SEDOL, clean(ids.sedol()));
        out.put(IdentifierType.CUSIP, clean(ids.cusip()));
        out.put(IdentifierType.FT, clean(ids.ftSymbol()));
        out.values().removeIf(v -> v == null);
        return out;
    }

    private void checkNoConflict(Map<IdentifierType, String> ids, Long selfId) {
        if (ids.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide at least one identifier.");
        }
        boolean clash = repository.findIdentifierMatches(ids.values()).stream()
                .anyMatch(m -> m.value().equals(ids.get(m.type())) && !m.securityId().equals(selfId));
        if (clash) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A security with that identifier already exists.");
        }
    }

    private static String clean(String s) {
        return s == null || s.isBlank() ? null : s.trim().toUpperCase(Locale.ROOT);
    }

    /** The request's currency upper-cased (null if none), which must be a code in the currency table. */
    private String validCurrency(SecurityRequest req) {
        if (req.currency() == null || req.currency().isBlank()) return null;
        String code = req.currency().toUpperCase(Locale.ROOT);
        if (!currencies.existsById(code)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown currency: " + code + ".");
        }
        return code;
    }

    private static String exchange(SecurityRequest req) {
        return req.exchange() == null || req.exchange().isBlank() ? null : req.exchange().trim();
    }

    private static int priceDivisor(SecurityRequest req) {
        int divisor = req.priceDivisor() == null ? 1 : req.priceDivisor();
        if (divisor != 1 && divisor != 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Price divisor must be 1 or 100.");
        }
        return divisor;
    }

    private static boolean active(SecurityRequest req) {
        return req.active() == null || req.active();
    }
}
