package com.carle7.portfoliotracker.auth;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;

import java.util.Collection;

/**
 * The logged-in person. Its name is the local user's <em>username</em>, which is what the rest of the app (services,
 * controllers, settings) looks users up by, so none of that code needs to know about the identity provider.
 */
public class AppOidcUser extends DefaultOidcUser {

    private final String username;

    public AppOidcUser(Collection<? extends GrantedAuthority> authorities, OidcIdToken idToken, OidcUserInfo userInfo,
                       String username) {
        super(authorities, idToken, userInfo, "sub");
        this.username = username;
    }

    @Override
    public String getName() {
        return username;
    }
}
