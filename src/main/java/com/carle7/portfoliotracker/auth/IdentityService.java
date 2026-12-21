package com.carle7.portfoliotracker.auth;

import com.carle7.portfoliotracker.portfolios.PortfolioService;
import com.carle7.portfoliotracker.user.AppUser;
import com.carle7.portfoliotracker.user.AppUserRepository;
import com.carle7.portfoliotracker.user.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;

/**
 * Connects an account at the shared identity provider (the OIDC {@code sub}) to this app's own user row, which
 * everything else (portfolios, holdings, settings) hangs off.
 */
@Service
public class IdentityService {

    private final AppUserRepository users;
    private final PortfolioService portfolios;

    public IdentityService(AppUserRepository users, PortfolioService portfolios) {
        this.users = users;
        this.portfolios = portfolios;
    }

    /** The claims of a logged-in identity that this app uses. */
    public record Identity(String subject, String email, boolean emailVerified, String firstName, String lastName,
                           boolean admin) {
    }

    /**
     * Finds, links or creates the local user for a logged-in identity; called on every login.
     * <ul>
     *   <li>already linked by {@code subject}: returned;</li>
     *   <li>not linked, but an existing local user has the same <em>verified</em> email and no link yet (a user from
     *       before the shared login existed): linked now, keeping their portfolios;</li>
     *   <li>otherwise a new user with an empty root portfolio is created.</li>
     * </ul>
     * The role follows the identity provider (the {@code portfolio-tracker-admin} realm role) on every login. An
     * unverified email is never used to link, so nobody can take over a local user by claiming its address.
     *
     * @throws IllegalArgumentException if the identity has no verified email, or its email already belongs to a user
     *                                  linked to a different account
     */
    @Transactional
    public AppUser resolve(Identity id) {
        Optional<AppUser> linked = users.findByExternalId(id.subject());
        AppUser user;
        if (linked.isPresent()) {
            user = linked.get();
        } else {
            if (!id.emailVerified() || id.email() == null || id.email().isBlank()) {
                throw new IllegalArgumentException("The account has no verified email address.");
            }
            String email = id.email().trim().toLowerCase(Locale.ROOT);
            Optional<AppUser> sameEmail = users.findByEmail(email);
            if (sameEmail.isEmpty()) {
                sameEmail = users.findByUsername(email);
            }
            if (sameEmail.isPresent()) {
                user = sameEmail.get();
                if (user.getExternalId() != null) {
                    throw new IllegalArgumentException("That email address belongs to a different account.");
                }
                user.setExternalId(id.subject());
            } else {
                // The stored password is a value no password can match: the identity provider holds the real one.
                user = users.saveAndFlush(new AppUser(email, email, id.firstName(), id.lastName(), "!",
                        id.admin() ? Role.ADMIN : Role.USER, true));
                user.setExternalId(id.subject());
                portfolios.createRoot(user.getId());
            }
        }
        Role role = id.admin() ? Role.ADMIN : Role.USER;
        if (user.getRole() != role) {
            user.setRole(role);
        }
        if (user.getFirstName() == null && id.firstName() != null) {
            user.setFirstName(id.firstName());
        }
        if (user.getLastName() == null && id.lastName() != null) {
            user.setLastName(id.lastName());
        }
        return user;
    }
}
