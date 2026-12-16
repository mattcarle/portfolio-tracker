package org.example.portfoliotracker.portfolios;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class PortfolioServiceTest extends DatabaseTestSupport {

    @Autowired PortfolioService service;

    @Autowired org.example.portfoliotracker.holdings.HoldingRepository holdingRepository;

    @Autowired HoldingMoveService moves;

    String owner = "pf-owner";

    private long root() {
        var user = users.findByUsername(owner).orElseThrow();
        return portfolios.findByUserIdOrderByNameAsc(user.getId()).stream()
                .filter(p -> p.getParentId() == null).findFirst().orElseThrow().getId();
    }

    @Test
    void theAllPortfolioIsProtectedAndOthersMustHaveAParent() {
        var user = newUser(owner);
        long child = newPortfolio(user);
        long all = root();

        assertRejected(() -> service.create(owner, new PortfolioRequest("Another top", null, null, true)), 400, "inside another");
        assertRejected(() -> service.update(owner, all, new PortfolioRequest("Renamed", null, child, true)), 400, "cannot be");
        assertRejected(() -> service.update(owner, child, new PortfolioRequest("Test portfolio", null, null, true)), 400, "top level");
        assertRejected(() -> service.delete(owner, all), 400, "cannot be deleted");
        assertRejected(() -> service.lockOwned(owner, all), 400, "directly");

        assertThat(service.create(owner, new PortfolioRequest("Sub", null, all, true)).parentId()).isEqualTo(all);
        assertThat(service.lockOwned(owner, child).getId()).isEqualTo(child);
    }

    @Test
    void anInactivePortfolioAndEverythingInsideItIsRejected() {
        var user = newUser(owner);
        long child = newPortfolio(user);
        long grandchild = service.create(owner, new PortfolioRequest("Grandchild", null, child, true)).id();

        service.update(owner, child, new PortfolioRequest("Test portfolio", null, root(), false));

        assertRejected(() -> service.lockOwned(owner, child), 400, "inactive");
        assertRejected(() -> service.lockOwned(owner, grandchild), 400, "inactive");
        assertRejected(() -> service.getActive(owner, child), 400, "inactive");
        assertRejected(() -> service.create(owner, new PortfolioRequest("Sub", null, child, true)), 400, "inactive");

        // it can still be edited, and reactivated
        service.update(owner, child, new PortfolioRequest("Renamed", null, root(), true));
        assertThat(service.lockOwned(owner, grandchild).getId()).isEqualTo(grandchild);
    }

    @Test
    void aPortfolioWithHoldingsCannotHaveSubPortfolios() {
        var user = newUser(owner);
        long held = newPortfolio(user);
        long other = newPortfolio(user, "Other");
        holdingRepository.save(new org.example.portfoliotracker.holdings.Holding(held, newSecurity("Alpha", "GBP"),
                java.time.LocalDate.parse("2026-03-03"), null, d("5")));

        assertThat(service.list(owner).stream().filter(p -> p.id() == held).findFirst().orElseThrow().holdingCount()).isEqualTo(1);
        assertThat(service.get(owner, other).holdingCount()).isZero();
        assertRejected(() -> service.create(owner, new PortfolioRequest("Sub", null, held, true)), 400, "has holdings");
        assertRejected(() -> service.update(owner, other, new PortfolioRequest("Other", null, held, true)), 400, "has holdings");
        assertThat(service.create(owner, new PortfolioRequest("Sub", null, other, true)).parentId()).isEqualTo(other);
    }

    @Test
    void movesTheHoldingsAndTransactionsOfSomeSecuritiesToAnotherPortfolio() {
        var user = newUser(owner);
        long from = newPortfolio(user);
        long to = newPortfolio(user, "Pot");
        long withSub = newPortfolio(user, "Parent");
        service.create(owner, new PortfolioRequest("Child", null, withSub, true));
        var alpha = newSecurity("Alpha", "GBP");
        var beta = newSecurity("Beta", "GBP");
        for (var sec : java.util.List.of(alpha, beta)) {
            holdingRepository.save(new org.example.portfoliotracker.holdings.Holding(from, sec,
                    java.time.LocalDate.parse("2026-03-03"), null, d("5")));
            jdbc.update("insert into transaction (portfolio_id, date, security_id, type, quantity, price, running_balance) "
                    + "values (?, '2026-03-03', ?, 'BUY', 5, 10, 0)", from, sec.getId());
        }

        assertRejected(() -> moves.move(owner, from, new MoveHoldingsRequest(from, java.util.List.of(alpha.getId()))), 400, "different");
        assertRejected(() -> moves.move(owner, from, new MoveHoldingsRequest(withSub, java.util.List.of(alpha.getId()))), 400, "sub-portfolios");
        assertRejected(() -> moves.move(owner, from, new MoveHoldingsRequest(root(), java.util.List.of(alpha.getId()))), 400, "directly");

        moves.move(owner, from, new MoveHoldingsRequest(to, java.util.List.of(alpha.getId())));

        assertThat(service.get(owner, to).holdingCount()).isEqualTo(1);
        assertThat(service.get(owner, from).holdingCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from transaction where portfolio_id = ?", Integer.class, to)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from transaction where portfolio_id = ?", Integer.class, from)).isEqualTo(1);

        // the destination already holds Alpha now, and the source no longer does
        assertRejected(() -> moves.move(owner, from, new MoveHoldingsRequest(to, java.util.List.of(alpha.getId()))), 400, "not held");
        holdingRepository.save(new org.example.portfoliotracker.holdings.Holding(from, alpha,
                java.time.LocalDate.parse("2026-04-01"), null, d("1")));
        assertRejected(() -> moves.move(owner, from, new MoveHoldingsRequest(to, java.util.List.of(alpha.getId()))), 400, "already holds");
    }
}
