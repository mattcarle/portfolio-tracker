package org.example.portfoliotracker;

import org.example.portfoliotracker.portfolios.Portfolio;
import org.example.portfoliotracker.portfolios.PortfolioRepository;
import org.example.portfoliotracker.securities.IdentifierType;
import org.example.portfoliotracker.securities.Security;
import org.example.portfoliotracker.securities.SecurityRepository;
import org.example.portfoliotracker.securities.SecurityType;
import org.example.portfoliotracker.securities.FtClient;
import org.example.portfoliotracker.securities.YahooFinanceClient;
import org.example.portfoliotracker.user.AppUser;
import org.example.portfoliotracker.user.AppUserRepository;
import org.example.portfoliotracker.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Base for tests that run services against the in-memory H2 database (profile "test", see
 * application-test.yml). Tests are not wrapped in a transaction: each service call commits, as in production,
 * so rejected requests can be checked to have left nothing behind. The tables are emptied before each test.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestYahooConfig.class)
public abstract class DatabaseTestSupport {

    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected AppUserRepository users;
    @Autowired protected PortfolioRepository portfolios;
    @Autowired protected SecurityRepository securities;
    /** A mock: Yahoo Finance is never called in tests. It answers "no data" unless a test stubs it. */
    @Autowired protected YahooFinanceClient yahoo;
    /** A mock too: FT.com answers "no data" unless a test stubs it. */
    @Autowired protected FtClient ft;

    @BeforeEach
    void emptyTables() {
        TestYahooConfig.quiet(yahoo);
        TestYahooConfig.quiet(ft);
        for (String table : List.of("fx_rate", "price", "transaction", "cash_balance", "holding", "identifier", "security",
                "portfolio", "auth_token", "app_user")) {
            jdbc.update("delete from " + table);
        }
    }

    protected static BigDecimal d(String number) {
        return new BigDecimal(number);
    }

    protected AppUser newUser(String username) {
        return users.save(new AppUser(username, username + "@example.test", null, null, "x", Role.USER, true));
    }

    protected long newPortfolio(AppUser owner) {
        return newPortfolio(owner, "Test portfolio");
    }

    /** A portfolio inside the user's "All" portfolio, which is created first if the user has none. */
    protected long newPortfolio(AppUser owner, String name) {
        long root = portfolios.findByUserIdOrderByNameAsc(owner.getId()).stream()
                .filter(p -> p.getParentId() == null).findFirst()
                .orElseGet(() -> portfolios.save(new Portfolio(owner.getId(), null, "All", null, true))).getId();
        return portfolios.save(new Portfolio(owner.getId(), root, name, null, true)).getId();
    }

    /** A stock on the watchlist; currency may be null. */
    protected Security newSecurity(String name, String currency) {
        Security s = new Security(name, SecurityType.STOCK, currency, null, 1, true);
        s.setIdentifier(IdentifierType.TICKER, name.toUpperCase().replace(' ', '-'));
        return securities.save(s);
    }

    // ---- reading back what was stored

    private static String plain(Object number) {
        return number == null ? "null" : ((BigDecimal) number).stripTrailingZeros().toPlainString();
    }

    /** The cash balance rows of a portfolio in one currency, e.g. "[2026-01-05=100, 2026-01-07=150]". */
    protected String balances(long portfolioId, String currency) {
        return jdbc.queryForList("select as_of_date, balance from cash_balance where portfolio_id = ? "
                        + "and currency = ? order by as_of_date", portfolioId, currency).stream()
                .map(r -> r.get("as_of_date") + "=" + plain(r.get("balance"))).toList().toString();
    }

    /** The holding periods of a portfolio, e.g. "[2026-03-03..2026-03-08=12, 2026-03-08..null=17]". */
    protected String holdings(long portfolioId) {
        return jdbc.queryForList("select from_date, to_date, quantity from holding where portfolio_id = ? "
                        + "order by from_date, id", portfolioId).stream()
                .map(r -> r.get("from_date") + ".." + r.get("to_date") + "=" + plain(r.get("quantity")))
                .toList().toString();
    }

    /** The transactions of a portfolio in date order (then creation order). */
    protected List<Map<String, Object>> transactions(long portfolioId) {
        return jdbc.queryForList("select * from transaction where portfolio_id = ? order by date, id", portfolioId);
    }

    /** The running balances of a portfolio's transactions in date order, e.g. "[100, 150, 350]". */
    protected String runningBalances(long portfolioId) {
        return transactions(portfolioId).stream().map(r -> plain(r.get("running_balance"))).toList().toString();
    }

    protected static void assertAmount(Object actual, String expected) {
        assertThat((BigDecimal) actual).as("amount").isEqualByComparingTo(expected);
    }

    /** Asserts the call is rejected with the given HTTP status and a message containing the given text. */
    protected static void assertRejected(Runnable call, int status, String messagePart) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode().value()).isEqualTo(status);
                    assertThat(e.getReason()).contains(messagePart);
                });
    }
}
