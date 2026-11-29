package org.example.portfoliotracker.portfolios;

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

    private final PortfolioRepository portfolios;
    private final AppUserRepository users;

    public PortfolioService(PortfolioRepository portfolios, AppUserRepository users) {
        this.portfolios = portfolios;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<PortfolioDto> list(String username) {
        return portfolios.findByUserIdOrderByNameAsc(userId(username)).stream().map(PortfolioDto::from).toList();
    }

    @Transactional(readOnly = true)
    public PortfolioDto get(String username, long id) {
        return PortfolioDto.from(find(userId(username), id));
    }

    /** Loads one of the user's portfolios and locks it until the surrounding transaction ends (404 if not theirs). */
    public Portfolio lockOwned(String username, long id) {
        return portfolios.findByIdAndUserIdForUpdate(id, userId(username))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Portfolio not found."));
    }

    public PortfolioDto create(String username, PortfolioRequest req) {
        long userId = userId(username);
        requireOwnParent(userId, req.parentId());
        Portfolio p = new Portfolio(userId, req.parentId(), req.name().trim(), providerName(req), active(req));
        return PortfolioDto.from(portfolios.save(p));
    }

    public PortfolioDto update(String username, long id, PortfolioRequest req) {
        long userId = userId(username);
        Portfolio p = find(userId, id);
        requireOwnParent(userId, req.parentId());
        if (req.parentId() != null && isSelfOrDescendant(userId, id, req.parentId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A portfolio cannot be moved under itself or one of its own sub-portfolios.");
        }
        p.update(req.parentId(), req.name().trim(), providerName(req), active(req));
        return PortfolioDto.from(p);
    }

    public void delete(String username, long id) {
        Portfolio p = find(userId(username), id);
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

    private static String providerName(PortfolioRequest req) {
        return req.providerName() == null || req.providerName().isBlank() ? null : req.providerName().trim();
    }

    private static boolean active(PortfolioRequest req) {
        return req.active() == null || req.active();
    }
}
