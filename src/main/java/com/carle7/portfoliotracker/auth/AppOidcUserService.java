package com.carle7.portfoliotracker.auth;

import com.carle7.portfoliotracker.user.AppUser;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Loads the OIDC user and connects it to the local user row (see IdentityService). Administrators are the accounts with
 * the realm role {@code portfolio-tracker-admin}; a deactivated local user cannot log in.
 */
@Component
public class AppOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    public static final String ADMIN_ROLE = "portfolio-tracker-admin";

    private final OidcUserService delegate = new OidcUserService();
    private final IdentityService identities;

    public AppOidcUserService(IdentityService identities) {
        this.identities = identities;
    }

    @Override
    public OidcUser loadUser(OidcUserRequest request) throws OAuth2AuthenticationException {
        OidcUser oidc = delegate.loadUser(request);
        boolean admin = roles(oidc).contains(ADMIN_ROLE);
        AppUser user;
        try {
            user = identities.resolve(new IdentityService.Identity(oidc.getSubject(), oidc.getEmail(),
                    Boolean.TRUE.equals(oidc.getEmailVerified()), oidc.getGivenName(), oidc.getFamilyName(), admin));
        } catch (IllegalArgumentException e) {
            throw new OAuth2AuthenticationException(new OAuth2Error("account_rejected", e.getMessage(), null));
        }
        if (!user.isActive()) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("account_disabled", "This account has been deactivated.", null));
        }
        List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(admin ? "ROLE_ADMIN" : "ROLE_USER"));
        return new AppOidcUser(authorities, oidc.getIdToken(), oidc.getUserInfo(), user.getUsername());
    }

    private static List<String> roles(OidcUser user) {
        List<String> fromIdToken = user.getIdToken() == null ? null : user.getIdToken().getClaimAsStringList("roles");
        if (fromIdToken != null) {
            return fromIdToken;
        }
        List<String> fromUserInfo = user.getUserInfo() == null ? null : user.getUserInfo().getClaimAsStringList("roles");
        return fromUserInfo == null ? List.of() : fromUserInfo;
    }
}
