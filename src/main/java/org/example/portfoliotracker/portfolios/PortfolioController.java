package org.example.portfoliotracker.portfolios;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/portfolios")
@Tag(name = "Portfolios")
public class PortfolioController {

    private final PortfolioService portfolios;
    private final HoldingMoveService holdingMoves;

    public PortfolioController(PortfolioService portfolios, HoldingMoveService holdingMoves) {
        this.holdingMoves = holdingMoves;
        this.portfolios = portfolios;
    }

    @GetMapping
    @Operation(summary = "List the current user's portfolios",
            description = "A flat list; build the tree from parentId (null = top level).")
    public List<PortfolioDto> list(Authentication auth) {
        return portfolios.list(auth.getName());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one of the current user's portfolios")
    public PortfolioDto get(Authentication auth, @PathVariable long id) {
        return portfolios.get(auth.getName(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a portfolio", description = "Set parentId to nest it under another of your portfolios.")
    public PortfolioDto create(Authentication auth, @Valid @RequestBody PortfolioRequest request) {
        return portfolios.create(auth.getName(), request);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a portfolio", description = "Replaces name, description, parent and active flag.")
    public PortfolioDto update(Authentication auth, @PathVariable long id, @Valid @RequestBody PortfolioRequest request) {
        return portfolios.update(auth.getName(), id, request);
    }

    @PostMapping("/{id}/move-holdings")
    @Operation(summary = "Move the holdings in some securities to another portfolio",
            description = "Re-parents every holding of the given securities, and their transactions, from this portfolio to another of "
                    + "your portfolios, to sort the holdings of one real portfolio into virtual ones (it is not a transfer: nothing is "
                    + "bought or sold, and cash balances do not change). Both portfolios must be active, and the destination must have no "
                    + "sub-portfolios and must not already hold any of the securities. 400 otherwise; 404 if a portfolio is not yours.")
    public void moveHoldings(Authentication auth, @PathVariable long id, @Valid @RequestBody MoveHoldingsRequest request) {
        holdingMoves.move(auth.getName(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a portfolio",
            description = "Fails with 409 if it has sub-portfolios. Its holdings, cash balances and transactions are deleted with it.")
    public void delete(Authentication auth, @PathVariable long id) {
        portfolios.delete(auth.getName(), id);
    }
}
