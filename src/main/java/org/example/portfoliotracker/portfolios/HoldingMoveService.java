package org.example.portfoliotracker.portfolios;

import org.example.portfoliotracker.holdings.HoldingRepository;
import org.example.portfoliotracker.trades.TransactionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Moves the holdings in some securities from one of a user's portfolios to another, to sort one real portfolio into
 * virtual ones. Unlike a holding transfer nothing is bought or sold: the holding rows and the securities' transactions
 * (so that book value and gains go with them) change portfolio, and cash balances are left alone.
 */
@Service
@Transactional
public class HoldingMoveService {

    private final PortfolioService portfolios;
    private final PortfolioRepository portfolioRepository;
    private final HoldingRepository holdings;
    private final TransactionRepository transactions;

    public HoldingMoveService(PortfolioService portfolios, PortfolioRepository portfolioRepository,
                              HoldingRepository holdings, TransactionRepository transactions) {
        this.portfolios = portfolios;
        this.portfolioRepository = portfolioRepository;
        this.holdings = holdings;
        this.transactions = transactions;
    }

    public void move(String username, long fromId, MoveHoldingsRequest req) {
        long toId = req.toPortfolioId();
        if (toId == fromId) {
            throw bad("Choose a different portfolio to move the holdings to.");
        }
        // lock both, lowest id first so that concurrent changes cannot deadlock; rejects other users', "All" and inactive ones
        if (fromId < toId) {
            portfolios.lockOwned(username, fromId);
            portfolios.lockOwned(username, toId);
        } else {
            portfolios.lockOwned(username, toId);
            portfolios.lockOwned(username, fromId);
        }
        if (portfolioRepository.existsByParentId(toId)) {
            throw bad("Holdings cannot be moved to a portfolio that has sub-portfolios.");
        }

        Set<Long> securityIds = new HashSet<>(req.securityIds());
        List<Long> held = holdings.findSecurityIdsHeld(fromId, securityIds);
        if (!new HashSet<>(held).containsAll(securityIds)) {
            throw bad("Some of the securities are not held in this portfolio.");
        }
        List<Long> clashes = holdings.findSecurityIdsHeld(toId, securityIds);
        if (!clashes.isEmpty()) {
            throw bad("The destination portfolio already holds some of these securities, so they cannot be moved to it.");
        }

        holdings.moveSecurities(fromId, toId, securityIds);
        transactions.moveSecurities(fromId, toId, securityIds);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
