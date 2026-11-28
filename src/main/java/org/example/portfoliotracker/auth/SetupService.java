package org.example.portfoliotracker.auth;

import org.example.portfoliotracker.user.AppUser;
import org.example.portfoliotracker.user.AppUserRepository;
import org.example.portfoliotracker.user.Role;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.atomic.AtomicBoolean;

/** First-run setup: creates the 'admin' account when the database has no users. */
@Service
public class SetupService {

    public static final String ADMIN_USERNAME = "admin";

    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    /** Once users exist, setup can never be required again, so stop querying. */
    private final AtomicBoolean setupDone = new AtomicBoolean(false);

    public SetupService(AppUserRepository users, PasswordEncoder encoder) {
        this.users = users;
        this.encoder = encoder;
    }

    public boolean isSetupRequired() {
        if (setupDone.get()) {
            return false;
        }
        if (users.count() > 0) {
            setupDone.set(true);
            return false;
        }
        return true;
    }

    @Transactional
    public void createAdmin(String rawPassword) {
        if (users.count() > 0) {
            throw new IllegalStateException("Setup has already been completed");
        }
        // The unique index on username also guards against two concurrent setups.
        users.saveAndFlush(new AppUser(ADMIN_USERNAME, null, "Administrator", null,
                encoder.encode(rawPassword), Role.ADMIN, true));
    }
}
