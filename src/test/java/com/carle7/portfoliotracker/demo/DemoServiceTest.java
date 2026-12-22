package com.carle7.portfoliotracker.demo;

import com.carle7.portfoliotracker.DatabaseTestSupport;
import com.carle7.portfoliotracker.securities.Security;
import com.carle7.portfoliotracker.user.AppUser;
import com.carle7.portfoliotracker.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DemoServiceTest extends DatabaseTestSupport {

    @Autowired DemoService demo;
    @Autowired DemoSettingsRepository settingsRepository;

    private AppUser admin() {
        return users.save(new AppUser("boss", "boss@example.test", null, null, "x", Role.ADMIN, true));
    }

    private long count(String table, String where, Object... args) {
        return jdbc.queryForObject("select count(*) from " + table + " where " + where, Long.class, args);
    }

    private long ownerPortfolios(AppUser user) {
        return count("portfolio", "user_id = ?", user.getId());
    }

    /** Gives the user a root, a child portfolio with a holding, cash, and a transfer between two portfolios. */
    private Security populate(AppUser user, String securityName) {
        Security s = newSecurity(securityName, "GBP");
        long a = newPortfolio(user, "Alpha");
        long b = newPortfolio(user, "Beta");
        jdbc.update("insert into holding (portfolio_id, security_id, from_date, quantity) values (?, ?, '2026-01-05', 10)", a, s.getId());
        jdbc.update("insert into cash_balance (portfolio_id, as_of_date, balance, currency) values (?, '2026-01-05', 250, 'GBP')", a);
        long out = insertTransfer(a, -100, null);
        long in = insertTransfer(b, 100, out);
        jdbc.update("update transaction set linked_transaction_id = ? where id = ?", in, out);
        return s;
    }

    private long insertTransfer(long portfolio, int amount, Long linked) {
        jdbc.update("insert into transaction (portfolio_id, date, type, running_balance, cash_amount, currency, linked_transaction_id) "
                + "values (?, '2026-01-06', 'TRANSFER_INTERNAL_CASH', ?, ?, 'GBP', ?)", portfolio, amount, amount, linked);
        return jdbc.queryForObject("select max(id) from transaction", Long.class);
    }

    @Test
    void theTemplateIsACopyOfTheAdministratorsDataAndNobodyCanLogInAsIt() {
        AppUser boss = admin();
        Security s = populate(boss, "Acme");

        demo.useCurrentDataAsTemplate("boss");

        AppUser template = users.findByUsername(DemoService.TEMPLATE_USERNAME).orElseThrow();
        assertThat(template.getEmail()).isNull();
        assertThat(template.getExternalId()).isNull();
        assertThat(template.isActive()).isFalse();
        assertThat(ownerPortfolios(template)).isEqualTo(ownerPortfolios(boss)).isEqualTo(3);   // All, Alpha, Beta
        assertThat(count("holding", "portfolio_id in (select id from portfolio where user_id = ?) and security_id = ?",
                template.getId(), s.getId())).isEqualTo(1);
        assertThat(count("cash_balance", "portfolio_id in (select id from portfolio where user_id = ?)", template.getId())).isEqualTo(1);
        // both legs of the transfer are copied and point at each other, within the template
        List<java.util.Map<String, Object>> legs = jdbc.queryForList("select t.id, t.linked_transaction_id from transaction t "
                + "join portfolio p on p.id = t.portfolio_id where p.user_id = ?", template.getId());
        assertThat(legs).hasSize(2);
        assertThat(legs.get(0).get("linked_transaction_id")).isEqualTo(legs.get(1).get("id"));
        assertThat(legs.get(1).get("linked_transaction_id")).isEqualTo(legs.get(0).get("id"));
        // the administrator's own data is untouched
        assertThat(count("transaction", "portfolio_id in (select id from portfolio where user_id = ?)", boss.getId())).isEqualTo(2);
        assertThat(demo.status().templateExists()).isTrue();
        assertThat(demo.status().templateUpdatedAt()).isNotNull();
    }

    @Test
    void restoringOverwritesWhatTheDemoUserDidAndCreatesTheDemoUserIfItIsNew() {
        AppUser boss = admin();
        populate(boss, "Acme");
        demo.useCurrentDataAsTemplate("boss");

        demo.restoreNow();   // the Demo user has never logged in: its row is created, to be linked on first login
        AppUser demoUser = users.findByEmail("demo@carle7.com").orElseThrow();
        assertThat(demoUser.getExternalId()).isNull();
        assertThat(demoUser.isActive()).isTrue();
        assertThat(ownerPortfolios(demoUser)).isEqualTo(3);

        // the Demo user makes a mess; the next restore puts it back
        long extra = newPortfolio(demoUser, "Scribbles");
        jdbc.update("delete from cash_balance where portfolio_id in (select id from portfolio where user_id = ?)", demoUser.getId());
        assertThat(ownerPortfolios(demoUser)).isEqualTo(4);
        demo.restoreNow();
        assertThat(ownerPortfolios(demoUser)).isEqualTo(3);
        assertThat(count("portfolio", "id = ?", extra)).isZero();
        assertThat(count("cash_balance", "portfolio_id in (select id from portfolio where user_id = ?)", demoUser.getId())).isEqualTo(1);
        assertThat(count("transaction", "portfolio_id in (select id from portfolio where user_id = ?)", demoUser.getId())).isEqualTo(2);
        assertThat(demo.status().lastRestoredAt()).isNotNull();
    }

    @Test
    void whatTheDemoUserAddedAndNobodyElseUsesIsCleanedUpBeforeTheRestore() {
        AppUser boss = admin();
        Security shared = populate(boss, "Acme");
        demo.useCurrentDataAsTemplate("boss");
        demo.restoreNow();
        AppUser demoUser = users.findByEmail("demo@carle7.com").orElseThrow();

        // the Demo user adds a security of their own, a holding in it, a price, and holds a currency nobody else does
        Security mine = newSecurity("Demo Only", "JPY");
        Security alsoUsedByTemplate = newSecurity("Shared Later", "EUR");
        jdbc.update("update security set created_by = ? where id in (?, ?)", demoUser.getId(), mine.getId(), alsoUsedByTemplate.getId());
        long demoPortfolio = newPortfolio(demoUser, "Mine");
        jdbc.update("insert into holding (portfolio_id, security_id, from_date, quantity) values (?, ?, '2026-02-02', 5)", demoPortfolio, mine.getId());
        long templatePortfolio = newPortfolio(users.findByUsername(DemoService.TEMPLATE_USERNAME).orElseThrow(), "T");
        jdbc.update("insert into holding (portfolio_id, security_id, from_date, quantity) values (?, ?, '2026-02-02', 5)", templatePortfolio, alsoUsedByTemplate.getId());
        jdbc.update("insert into price (security_id, date, price, source) values (?, '2026-02-02', 1.5, 'YAHOO')", mine.getId());
        jdbc.update("insert into fx_rate (base_currency, quote_currency, date, rate, source) values ('JPY', 'GBP', '2026-02-02', 0.005, 'YAHOO')");
        jdbc.update("insert into fx_rate (base_currency, quote_currency, date, rate, source) values ('EUR', 'GBP', '2026-02-02', 0.85, 'YAHOO')");
        jdbc.update("insert into holding (portfolio_id, security_id, from_date, quantity) values (?, ?, '2026-02-02', 5)", demoPortfolio, alsoUsedByTemplate.getId());

        demo.restoreNow();

        assertThat(count("security", "id = ?", mine.getId())).isZero();
        assertThat(count("price", "security_id = ?", mine.getId())).isZero();
        assertThat(count("identifier", "security_id = ?", mine.getId())).isZero();
        assertThat(count("fx_rate", "base_currency = 'JPY'")).isZero();
        // kept: the security the template also holds (and its currency's rates), and the one the administrator uses
        assertThat(count("security", "id = ?", alsoUsedByTemplate.getId())).isEqualTo(1);
        assertThat(count("fx_rate", "base_currency = 'EUR'")).isEqualTo(1);
        assertThat(count("security", "id = ?", shared.getId())).isEqualTo(1);
    }

    @Test
    void aSecurityTheDemoUserDidNotAddIsNeverCleanedUp() {
        AppUser boss = admin();
        populate(boss, "Acme");
        demo.useCurrentDataAsTemplate("boss");
        demo.restoreNow();
        AppUser demoUser = users.findByEmail("demo@carle7.com").orElseThrow();
        Security other = newSecurity("Somebody Elses", "USD");   // created_by null
        jdbc.update("insert into holding (portfolio_id, security_id, from_date, quantity) values (?, ?, '2026-02-02', 5)",
                newPortfolio(demoUser, "Mine"), other.getId());
        demo.restoreNow();
        assertThat(count("security", "id = ?", other.getId())).isEqualTo(1);
    }

    @Test
    void restoringNeedsATemplateAndTheDemoAccountCannotBeTheSource() {
        admin();
        assertRejected(() -> demo.restoreNow(), 409, "no Demo Template");
        users.save(new AppUser("demo@carle7.com", "demo@carle7.com", null, null, "!", Role.USER, true));
        assertRejected(() -> demo.useCurrentDataAsTemplate("demo@carle7.com"), 400, "other than the Demo");
    }

    @Test
    void theScheduleIsSavedAndValidated() {
        demo.setSchedule(new DemoScheduleRequest(List.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), "04:30"));
        DemoStatus status = demo.status();
        assertThat(status.restoreDays()).containsExactly(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
        assertThat(status.restoreTime()).isEqualTo("04:30");
        demo.setSchedule(new DemoScheduleRequest(List.of(), "04:30"));
        assertThat(demo.status().restoreDays()).isEmpty();
        assertRejected(() -> demo.setSchedule(new DemoScheduleRequest(List.of(), "teatime")), 400, "03:00");
    }

    @Test
    void itIsDueOnTheChosenDaysFromTheChosenTimeForAnHourAndOnlyOnce() {
        DemoSettings s = DemoSettings.defaults();
        s.schedule(java.util.Set.of(DayOfWeek.MONDAY), java.time.LocalTime.of(3, 0));
        LocalDateTime monday = LocalDateTime.of(2026, 12, 21, 3, 0);   // a Monday
        assertThat(DemoService.isDue(s, monday.minusMinutes(1))).isFalse();
        assertThat(DemoService.isDue(s, monday)).isTrue();
        assertThat(DemoService.isDue(s, monday.plusMinutes(60))).isTrue();
        assertThat(DemoService.isDue(s, monday.plusMinutes(61))).isFalse();
        assertThat(DemoService.isDue(s, monday.plusDays(1))).isFalse();   // Tuesday
        s.setLastRestoredAt(monday.plusMinutes(1).atZone(DemoService.LONDON).toOffsetDateTime());
        assertThat(DemoService.isDue(s, monday.plusMinutes(2))).isFalse();
        s.setLastRestoredAt(monday.minusDays(1).atZone(DemoService.LONDON).toOffsetDateTime());   // restored the day before, not "now": the test must not depend on the date it is run
        assertThat(DemoService.isDue(s, monday.plusMinutes(2))).isTrue();
        s.schedule(java.util.Set.of(), java.time.LocalTime.of(3, 0));
        assertThat(DemoService.isDue(s, monday)).isFalse();
    }
}
