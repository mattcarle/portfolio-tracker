package org.example.portfoliotracker.holdings;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.portfoliotracker.portfolios.PortfolioService;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/portfolios/{portfolioId}/holdings")
@Tag(name = "Holdings")
public class HoldingController {

    private final PortfolioService portfolios;
    private final HoldingRepository holdings;

    public HoldingController(PortfolioService portfolios, HoldingRepository holdings) {
        this.portfolios = portfolios;
        this.holdings = holdings;
    }

    @GetMapping
    @Operation(summary = "List a portfolio's holdings",
            description = "Holdings of one of the current user's portfolios, by security name then start date. "
                    + "A null toDate means the holding is current. 404 if the portfolio is not yours.")
    @Transactional(readOnly = true)
    public List<HoldingDto> list(Authentication auth, @PathVariable long portfolioId) {
        portfolios.get(auth.getName(), portfolioId);   // 404 unless it belongs to the current user
        return holdings.findByPortfolioIdOrderBySecurityNameAscFromDateAsc(portfolioId).stream()
                .map(HoldingDto::from).toList();
    }
}
