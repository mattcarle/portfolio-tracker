package org.example.portfoliotracker.portfolios;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class PortfolioServiceTest extends DatabaseTestSupport {

    @Autowired PortfolioService service;

    @Autowired org.example.portfoliotracker.holdings.HoldingRepository holdingRepository;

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

        assertThat(service.list(owner).stream().filter(p -> p.id() == held).findFirst().orElseThrow().hasHoldings()).isTrue();
        assertThat(service.get(owner, other).hasHoldings()).isFalse();
        assertRejected(() -> service.create(owner, new PortfolioRequest("Sub", null, held, true)), 400, "has holdings");
        assertRejected(() -> service.update(owner, other, new PortfolioRequest("Other", null, held, true)), 400, "has holdings");
        assertThat(service.create(owner, new PortfolioRequest("Sub", null, other, true)).parentId()).isEqualTo(other);
    }
}
