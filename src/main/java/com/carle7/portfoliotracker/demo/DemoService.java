package com.carle7.portfoliotracker.demo;

import com.carle7.portfoliotracker.portfolios.PortfolioService;
import com.carle7.portfoliotracker.user.AppUser;
import com.carle7.portfoliotracker.user.AppUserRepository;
import com.carle7.portfoliotracker.user.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.ArgumentPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.PreparedStatement;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The Demo account: a shared login that lets anyone try the app. Its data is reset from the "Demo Template" user, a
 * user nobody can log in as (no email, no identity provider link, inactive) that holds the portfolios, holdings,
 * transactions and cash the Demo user starts from. An administrator can overwrite the template with their own data,
 * restore the Demo user now, and choose when it is restored automatically.
 */
@Service
public class DemoService {

    private static final Logger log = LoggerFactory.getLogger(DemoService.class);

    /** The user name of the Demo Template user; hidden from the Users list. */
    public static final String TEMPLATE_USERNAME = "demo-template";
    static final ZoneId LONDON = ZoneId.of("Europe/London");
    /** How long after the scheduled time a restore that was missed (the app was down) is still carried out. */
    private static final int CATCH_UP_MINUTES = 60;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final PortfolioService portfolios;
    private final DemoSettingsRepository settingsRepository;
    private final Clock clock;
    private final String demoEmail;

    public DemoService(JdbcTemplate jdbc, AppUserRepository users, PortfolioService portfolios,
                       DemoSettingsRepository settingsRepository, Clock clock,
                       @Value("${app.demo.email:demo@carle7.com}") String demoEmail) {
        this.jdbc = jdbc;
        this.users = users;
        this.portfolios = portfolios;
        this.settingsRepository = settingsRepository;
        this.clock = clock;
        this.demoEmail = demoEmail.trim().toLowerCase(Locale.ROOT);
    }

    // ---- status and schedule

    @Transactional
    public DemoStatus status() {
        DemoSettings s = settings();
        return new DemoStatus(demoEmail, users.findByEmail(demoEmail).isPresent(),
                users.findByUsername(TEMPLATE_USERNAME).isPresent(), s.getTemplateUpdatedAt(), s.getLastRestoredAt(),
                s.days().stream().sorted().toList(), s.getRestoreTime().toString());
    }

    @Transactional
    public DemoStatus setSchedule(DemoScheduleRequest request) {
        LocalTime time;
        try {
            time = LocalTime.parse(request.time().trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The time must be like 03:00.");
        }
        settings().schedule(Set.copyOf(request.days()), time.withSecond(0).withNano(0));
        return status();
    }

    private DemoSettings settings() {
        return settingsRepository.findById(DemoSettings.ID).orElseGet(() -> settingsRepository.save(DemoSettings.defaults()));
    }

    // ---- the template

    /** Overwrites the Demo Template with the data of the logged-in administrator. */
    @Transactional
    public DemoStatus useCurrentDataAsTemplate(String username) {
        AppUser source = users.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found."));
        if (isDemoUser(source) || TEMPLATE_USERNAME.equals(source.getUsername())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Log in as an administrator other than the Demo account to copy its data into the template.");
        }
        AppUser template = users.findByUsername(TEMPLATE_USERNAME).orElseGet(this::createTemplateUser);
        copyUserData(source.getId(), template.getId());
        settings().setTemplateUpdatedAt(now());
        log.info("Demo Template overwritten with the data of {}", source.getUsername());
        return status();
    }

    private AppUser createTemplateUser() {
        // no email, no external id, inactive: nobody can log in as it
        return users.saveAndFlush(new AppUser(TEMPLATE_USERNAME, null, "Demo", "Template", "!", Role.USER, false));
    }

    // ---- restoring the Demo user

    /** Overwrites the Demo user's data with the template's, after cleaning up what the Demo user added. */
    @Transactional
    public DemoStatus restoreNow() {
        AppUser template = users.findByUsername(TEMPLATE_USERNAME).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.CONFLICT, "There is no Demo Template yet: use the current data as the template first."));
        AppUser demo = users.findByEmail(demoEmail).orElseGet(this::createDemoUser);
        long demoId = demo.getId();

        List<Long> addedSecurities = securitiesOnlyDemoUses(demoId);
        List<String> addedCurrencies = currenciesOnlyDemoUses(demoId);
        clearUserData(demoId);
        deleteSecurities(addedSecurities);
        deleteFxRates(addedCurrencies);

        copyUserData(template.getId(), demoId);
        if (jdbc.queryForObject("select count(*) from portfolio where user_id = ?", Integer.class, demoId) == 0) {
            portfolios.createRoot(demoId);
        }
        settings().setLastRestoredAt(now());
        log.info("Demo data restored: {} security(ies) and {} currency(ies) the Demo user added were removed",
                addedSecurities.size(), addedCurrencies.size());
        return status();
    }

    private AppUser createDemoUser() {
        // it links to the identity provider's account on its first login, by its verified email
        return users.saveAndFlush(new AppUser(demoEmail, demoEmail, "Demo", "Account", "!", Role.USER, true));
    }

    private boolean isDemoUser(AppUser user) {
        return user.getEmail() != null && user.getEmail().equalsIgnoreCase(demoEmail);
    }

    // ---- the schedule

    /** Called every minute: restores the Demo data if the schedule says it is due. */
    public void restoreIfDue() {
        DemoSettings s = settingsRepository.findById(DemoSettings.ID).orElse(null);
        if (s == null || !isDue(s, LocalDateTime.now(clock.withZone(LONDON)))) return;
        try {
            restoreNow();
        } catch (RuntimeException e) {
            log.warn("The scheduled Demo restore failed: {}", e.toString());
        }
    }

    /** Due once a day on the chosen days: from the chosen time for an hour, if not already restored since that time. */
    static boolean isDue(DemoSettings s, LocalDateTime now) {
        Set<DayOfWeek> days = s.days();
        if (!days.contains(now.getDayOfWeek())) return false;
        LocalDateTime scheduled = now.toLocalDate().atTime(s.getRestoreTime());
        if (now.isBefore(scheduled) || now.isAfter(scheduled.plusMinutes(CATCH_UP_MINUTES))) return false;
        OffsetDateTime last = s.getLastRestoredAt();
        return last == null || last.atZoneSameInstant(LONDON).toLocalDateTime().isBefore(scheduled);
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }

    // ---- clean-up of what the Demo user added

    /** Securities the Demo user added that no other user (the template included) holds or has traded. */
    private List<Long> securitiesOnlyDemoUses(long demoId) {
        return jdbc.queryForList("select s.id from security s where s.created_by = ? "
                + "and not exists (select 1 from holding h join portfolio p on p.id = h.portfolio_id "
                + "                where h.security_id = s.id and p.user_id <> ?) "
                + "and not exists (select 1 from transaction t join portfolio p on p.id = t.portfolio_id "
                + "                where t.security_id = s.id and p.user_id <> ?)", Long.class, demoId, demoId, demoId);
    }

    /**
     * The currencies the Demo user holds (as securities or cash) that nobody else does and that are no one's reference
     * currency; the exchange rates of these were fetched only for the Demo user.
     */
    private List<String> currenciesOnlyDemoUses(long demoId) {
        String held = "select s.currency from holding h join portfolio p on p.id = h.portfolio_id "
                + "join security s on s.id = h.security_id where s.currency is not null and p.user_id %s ? "
                + "union select cb.currency from cash_balance cb join portfolio p on p.id = cb.portfolio_id where p.user_id %s ?";
        TreeSet<String> only = new TreeSet<>(trimmed(jdbc.queryForList(held.formatted("=", "="), String.class, demoId, demoId)));
        only.removeAll(trimmed(jdbc.queryForList(held.formatted("<>", "<>"), String.class, demoId, demoId)));
        only.removeAll(trimmed(jdbc.queryForList("select reference_currency from app_user where id <> ?", String.class, demoId)));
        return new ArrayList<>(only);
    }

    private static List<String> trimmed(List<String> codes) {
        return codes.stream().map(String::trim).toList();
    }

    private void deleteSecurities(List<Long> ids) {
        for (long id : ids) {   // their prices go with them; nothing else refers to them any more
            jdbc.update("delete from price where security_id = ?", id);
            jdbc.update("delete from identifier where security_id = ?", id);
            jdbc.update("delete from security where id = ?", id);
        }
    }

    private void deleteFxRates(List<String> currencies) {
        for (String code : currencies) {
            jdbc.update("delete from fx_rate where base_currency = ? or quote_currency = ?", code, code);
        }
    }

    // ---- copying a user's data

    private void clearUserData(long userId) {
        String mine = "(select id from portfolio where user_id = ?)";
        jdbc.update("update transaction set linked_transaction_id = null where portfolio_id in " + mine, userId);
        jdbc.update("delete from transaction where portfolio_id in " + mine, userId);
        jdbc.update("delete from holding where portfolio_id in " + mine, userId);
        jdbc.update("delete from cash_balance where portfolio_id in " + mine, userId);
        jdbc.update("update portfolio set parent_id = null where user_id = ?", userId);
        jdbc.update("delete from portfolio where user_id = ?", userId);
    }

    /** Replaces everything the target user has (portfolios, holdings, transactions, cash) with a copy of the source's. */
    private void copyUserData(long fromUser, long toUser) {
        clearUserData(toUser);
        jdbc.update("update app_user set reference_currency = (select reference_currency from app_user where id = ?) "
                + "where id = ?", fromUser, toUser);

        // portfolios, parents before children
        Map<Long, Long> newPortfolio = new HashMap<>();
        List<Map<String, Object>> pending = new ArrayList<>(
                jdbc.queryForList("select * from portfolio where user_id = ? order by id", fromUser));
        while (!pending.isEmpty()) {
            List<Map<String, Object>> next = new ArrayList<>();
            for (Map<String, Object> p : pending) {
                Long parent = (Long) p.get("parent_id");
                if (parent != null && !newPortfolio.containsKey(parent)) {
                    next.add(p);
                    continue;
                }
                newPortfolio.put((Long) p.get("id"), insert(
                        "insert into portfolio (parent_id, user_id, name, description, is_active) values (?, ?, ?, ?, ?)",
                        parent == null ? null : newPortfolio.get(parent), toUser, p.get("name"), p.get("description"),
                        p.get("is_active")));
            }
            if (next.size() == pending.size()) {
                throw new IllegalStateException("Portfolio tree of user " + fromUser + " has a cycle");
            }
            pending = next;
        }

        for (Map<String, Object> o : jdbc.queryForList("select h.* from holding h join portfolio p on p.id = h.portfolio_id "
                + "where p.user_id = ?", fromUser)) {
            jdbc.update("insert into holding (portfolio_id, security_id, from_date, to_date, quantity) values (?, ?, ?, ?, ?)",
                    newPortfolio.get((Long) o.get("portfolio_id")), o.get("security_id"), o.get("from_date"),
                    o.get("to_date"), o.get("quantity"));
        }
        for (Map<String, Object> o : jdbc.queryForList("select c.* from cash_balance c join portfolio p on p.id = c.portfolio_id "
                + "where p.user_id = ?", fromUser)) {
            jdbc.update("insert into cash_balance (portfolio_id, as_of_date, balance, currency) values (?, ?, ?, ?)",
                    newPortfolio.get((Long) o.get("portfolio_id")), o.get("as_of_date"), o.get("balance"), o.get("currency"));
        }

        // transactions; the two legs of a transfer are linked once both exist
        Map<Long, Long> newTransaction = new HashMap<>();
        List<Map<String, Object>> transactions = jdbc.queryForList("select t.* from transaction t "
                + "join portfolio p on p.id = t.portfolio_id where p.user_id = ? order by t.id", fromUser);
        for (Map<String, Object> t : transactions) {
            newTransaction.put((Long) t.get("id"), insert(
                    "insert into transaction (portfolio_id, date, security_id, settlement_date, type, description, quantity, "
                            + "price, reference, running_balance, cash_amount, currency) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    newPortfolio.get((Long) t.get("portfolio_id")), t.get("date"), t.get("security_id"),
                    t.get("settlement_date"), t.get("type"), t.get("description"), t.get("quantity"), t.get("price"),
                    t.get("reference"), t.get("running_balance"), t.get("cash_amount"), t.get("currency")));
        }
        for (Map<String, Object> t : transactions) {
            Long linked = (Long) t.get("linked_transaction_id");
            if (linked != null && newTransaction.containsKey(linked)) {
                jdbc.update("update transaction set linked_transaction_id = ? where id = ?",
                        newTransaction.get(linked), newTransaction.get((Long) t.get("id")));
            }
        }
    }

    /** Inserts a row and returns its generated id. */
    private long insert(String sql, Object... args) {
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, new String[] {"id"});
            new ArgumentPreparedStatementSetter(args).setValues(ps);
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }
}
