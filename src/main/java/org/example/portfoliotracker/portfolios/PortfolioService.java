package org.example.portfoliotracker.portfolios;

import org.example.portfoliotracker.holdings.HoldingRepository;
import org.example.portfoliotracker.user.AppUserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Portfolio operations, always scoped to the signed-in user: other users' portfolios look like they don't exist. */
@Service
@Transactional
public class PortfolioService {

    /** Name of each user's top-level portfolio, the one that contains all the others. */
    public static final String ROOT_NAME = "All";

    private final PortfolioRepository portfolios;
    private final AppUserRepository users;
    private final HoldingRepository holdings;

    public PortfolioService(PortfolioRepository portfolios, AppUserRepository users, HoldingRepository holdings) {
        this.holdings = holdings;
        this.portfolios = portfolios;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<PortfolioDto> list(String username) {
        List<Portfolio> all = portfolios.findByUserIdOrderByNameAsc(userId(username));
        Map<Long, Integer> counts = all.isEmpty() ? Map.of()
                : holdings.countSecuritiesHeld(all.stream().map(Portfolio::getId).toList()).stream()
                        .collect(Collectors.toMap(HoldingRepository.HoldingCount::getPortfolioId, c -> (int) c.getSecurities()));
        return all.stream().map(p -> PortfolioDto.from(p, counts.getOrDefault(p.getId(), 0))).toList();
    }

    @Transactional(readOnly = true)
    public PortfolioDto get(String username, long id) {
        return dto(find(userId(username), id));
    }

    /**
     * Like {@link #get}, but 400 if the portfolio is inactive (or inside one that is): an inactive portfolio's
     * holdings, cash and transactions are not shown or counted.
     */
    @Transactional(readOnly = true)
    public PortfolioDto getActive(String username, long id) {
        long userId = userId(username);
        Portfolio p = find(userId, id);
        requireActive(userId, p);
        return dto(p);
    }

    /**
     * Loads one of the user's portfolios to change what it holds, and locks it until the surrounding transaction
     * ends (404 if not theirs; 400 for the "All" portfolio, which cannot hold anything directly, or an inactive one).
     */
    public Portfolio lockOwned(String username, long id) {
        long userId = userId(username);
        Portfolio p = portfolios.findByIdAndUserIdForUpdate(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Portfolio not found."));
        if (p.getParentId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Nothing can be added to the \"" + p.getName() + "\" portfolio directly. Choose a sub-portfolio.");
        }
        requireActive(userId, p);
        return p;
    }

    /** Creates the top-level "All" portfolio for a new user. */
    public void createRoot(long userId) {
        portfolios.save(new Portfolio(userId, null, ROOT_NAME, null, true));
    }

    public PortfolioDto create(String username, PortfolioRequest req) {
        long userId = userId(username);
        if (req.parentId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A new portfolio must be inside another portfolio. Only \"" + ROOT_NAME + "\" is top level.");
        }
        requireOwnParent(userId, req.parentId());
        requireActive(userId, find(userId, req.parentId()));
        requireNoHoldings(req.parentId());
        Portfolio p = new Portfolio(userId, req.parentId(), req.name().trim(), description(req), active(req));
        return dto(portfolios.save(p));
    }

    public PortfolioDto update(String username, long id, PortfolioRequest req) {
        long userId = userId(username);
        Portfolio p = find(userId, id);
        requireNotRoot(p, "edited or moved");
        if (req.parentId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A portfolio cannot be made top level.");
        }
        requireOwnParent(userId, req.parentId());
        if (!req.parentId().equals(p.getParentId())) {   // only a move needs an active new parent
            requireActive(userId, find(userId, req.parentId()));
            requireNoHoldings(req.parentId());
        }
        if (isSelfOrDescendant(userId, id, req.parentId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A portfolio cannot be moved under itself or one of its own sub-portfolios.");
        }
        p.update(req.parentId(), req.name().trim(), description(req), active(req));
        return dto(p);
    }

    public void delete(String username, long id) {
        Portfolio p = find(userId(username), id);
        requireNotRoot(p, "deleted");
        if (portfolios.existsByParentId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This portfolio has sub-portfolios. Delete or move them first.");
        }
        portfolios.delete(p);
    }

    private long userId(String username) {
        return users.findByUsername(username).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not signed in.")).getId();
    }

    private Portfolio find(long userId, long id) {
        return portfolios.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Portfolio not found."));
    }

    /** 400 if the portfolio, or any portfolio above it, is inactive. */
    private void requireActive(long userId, Portfolio p) {
        Map<Long, Portfolio> byId = portfolios.findByUserIdOrderByNameAsc(userId).stream()
                .collect(Collectors.toMap(Portfolio::getId, Function.identity()));
        Set<Long> seen = new HashSet<>();
        for (Portfolio cur = p; cur != null && seen.add(cur.getId()); cur = cur.getParentId() == null ? null : byId.get(cur.getParentId())) {
            if (!cur.isActive()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "The \"" + cur.getName() + "\" portfolio is inactive.");
            }
        }
    }

    private int holdingCount(long portfolioId) {
        return holdings.countSecuritiesHeld(List.of(portfolioId)).stream().mapToInt(c -> (int) c.getSecurities()).sum();
    }

    private PortfolioDto dto(Portfolio p) {
        return PortfolioDto.from(p, holdingCount(p.getId()));
    }

    /** 400 if the portfolio has held anything: a portfolio with holdings cannot also have sub-portfolios. */
    private void requireNoHoldings(long portfolioId) {
        if (holdingCount(portfolioId) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "This portfolio has holdings, so portfolios cannot be added to or moved into it.");
        }
    }

    private static void requireNotRoot(Portfolio p, String action) {
        if (p.getParentId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The \"" + p.getName() + "\" portfolio cannot be " + action + ".");
        }
    }

    private void requireOwnParent(long userId, Long parentId) {
        if (parentId != null && portfolios.findByIdAndUserId(parentId, userId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The parent portfolio does not exist.");
        }
    }

    /** True if candidate is the portfolio itself or sits anywhere beneath it. */
    private boolean isSelfOrDescendant(long userId, long portfolioId, long candidateId) {
        Map<Long, Portfolio> byId = portfolios.findByUserIdOrderByNameAsc(userId).stream()
                .collect(Collectors.toMap(Portfolio::getId, Function.identity()));
        Set<Long> seen = new HashSet<>();
        for (Long cur = candidateId; cur != null && seen.add(cur); ) {
            if (cur == portfolioId) return true;
            Portfolio p = byId.get(cur);
            cur = p == null ? null : p.getParentId();
        }
        return false;
    }

    private static String description(PortfolioRequest req) {
        return req.description() == null || req.description().isBlank() ? null : req.description().trim();
    }

    private static boolean active(PortfolioRequest req) {
        return req.active() == null || req.active();
    }
}
