package com.carle7.portfoliotracker.auth.api;

import com.carle7.portfoliotracker.auth.api.Dtos.SessionStatus;
import com.carle7.portfoliotracker.auth.api.Dtos.UserInfo;
import com.carle7.portfoliotracker.config.AppProperties;
import com.carle7.portfoliotracker.config.OidcConfig;
import com.carle7.portfoliotracker.user.AppUser;
import com.carle7.portfoliotracker.user.AppUserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/**
 * Public authentication endpoints. Login happens at the shared identity provider: the browser is sent to
 * {@code GET /api/auth/login}, then on to the provider, and comes back through Spring Security's callback; logout is
 * {@code POST /api/auth/logout}. Both are wired up in SecurityConfig.
 */
@RestController
@RequestMapping("/api/auth")
@Tag(name = "Authentication")
public class AuthApiController {

    private final AppProperties props;
    private final AppUserRepository users;

    public AuthApiController(AppProperties props, AppUserRepository users) {
        this.users = users;
        this.props = props;
    }

    @GetMapping("/status")
    @Operation(summary = "Who is logged in?")
    public SessionStatus status(Authentication authentication) {
        boolean loggedIn = authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
        return new SessionStatus(loggedIn ? UserInfo.from(authentication, firstName(authentication)) : null);
    }

    /** The user's first name: the one stored for them, else the one the identity provider gave at login; null if neither. */
    private String firstName(Authentication authentication) {
        String stored = users.findByUsername(authentication.getName()).map(AppUser::getFirstName).orElse(null);
        if (stored != null && !stored.isBlank()) return stored;
        return authentication.getPrincipal() instanceof OidcUser oidc ? oidc.getGivenName() : null;
    }

    /**
     * Starts a login: redirects to the identity provider. Absolute, because the app is served under a path prefix that
     * the edge proxy strips.
     */
    @GetMapping("/login")
    @Operation(summary = "Start logging in at the identity provider")
    public void login(HttpServletResponse response) throws IOException {
        response.sendRedirect(props.baseUrl() + OidcConfig.AUTHORIZATION_PATH + "/" + OidcConfig.REGISTRATION_ID);
    }
}
