package com.carle7.portfoliotracker.config;

import com.carle7.portfoliotracker.auth.AppOidcUserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Session-cookie authentication for a same-origin single-page app.
 * CSRF: Spring sets an XSRF-TOKEN cookie that the SPA echoes back in the X-XSRF-TOKEN header.
 */
@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(AppProperties.class)
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    // Scopes the CSRF cookie to this app's path prefix (same as server.servlet.session.cookie.path),
    // since it shares a domain with other apps behind carle7-edge.
    @Value("${app.base-path}")
    private String appBasePath;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectMapper mapper, AppProperties props,
                                                   ClientRegistrationRepository registrations,
                                                   AppOidcUserService oidcUserService) throws Exception {
        CookieCsrfTokenRepository csrfTokenRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokenRepository.setCookiePath(appBasePath);

        http
            .csrf(csrf -> csrf
                .csrfTokenRepository(csrfTokenRepository)
                .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
            .addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class)
            .authorizeHttpRequests(auth -> auth
                // public: auth API (the SPA itself is served by the frontend's Caddy, not this app)
                .requestMatchers("/api/auth/**", "/error", "/actuator/health").permitAll()
                .requestMatchers("/api/users", "/api/users/**").hasRole("ADMIN")
                .requestMatchers("/api/demo", "/api/demo/**").hasRole("ADMIN")
                // maintaining the securities is for the administrator (everyone can list them, search, add one from a
                // transaction and refresh the latest prices)
                .requestMatchers(HttpMethod.PUT, "/api/securities/*").hasRole("ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/securities/*").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/securities/prices/refresh-history").hasRole("ADMIN")
                .anyRequest().authenticated())
            .oauth2Login(login -> login
                .authorizationEndpoint(endpoint -> endpoint
                    .baseUri(OidcConfig.AUTHORIZATION_PATH)
                    .authorizationRequestResolver(authorizationRequestResolver(registrations)))
                .redirectionEndpoint(endpoint -> endpoint.baseUri(OidcConfig.CALLBACK_PATH + "/*"))
                .userInfoEndpoint(info -> info.oidcUserService(oidcUserService))
                // Back to the app, under its public base URL (it is served under a path prefix).
                .successHandler((request, response, authentication) ->
                        response.sendRedirect(props.baseUrl() + "/holdings"))
                .failureHandler((request, response, exception) -> {
                    log.warn("Login failed: {}", exception.getMessage());
                    response.sendRedirect(props.baseUrl() + "/login?error=1");
                }))
            .logout(logout -> logout
                .logoutUrl("/api/auth/logout")
                // Also ends the identity provider's session; otherwise "Log in" would sign straight back in.
                // The SPA navigates to the returned URL (a fetch can't follow a cross-site redirect).
                .logoutSuccessHandler((request, response, authentication) -> {
                    String back = props.baseUrl() + "/login";
                    String url = back;
                    if (authentication != null && authentication.getPrincipal() instanceof OidcUser oidc
                            && oidc.getIdToken() != null) {
                        url = props.oidc().issuer() + "/protocol/openid-connect/logout?id_token_hint="
                                + encode(oidc.getIdToken().getTokenValue()) + "&post_logout_redirect_uri=" + encode(back);
                    }
                    writeJson(mapper, response, HttpStatus.OK, Map.of("logoutUrl", url));
                }))
            // API clients get a 401 instead of a redirect to the login page.
            .exceptionHandling(ex -> ex.defaultAuthenticationEntryPointFor(
                    new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                    request -> request.getRequestURI().startsWith("/api/")
                            || request.getRequestURI().startsWith("/v3/")));
        return http.build();
    }

    /** Adds PKCE to the authorization request. */
    private static OAuth2AuthorizationRequestResolver authorizationRequestResolver(ClientRegistrationRepository registrations) {
        DefaultOAuth2AuthorizationRequestResolver resolver =
                new DefaultOAuth2AuthorizationRequestResolver(registrations, OidcConfig.AUTHORIZATION_PATH);
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        return resolver;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static void writeJson(ObjectMapper mapper, HttpServletResponse response, HttpStatus status, Object body)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(response.getWriter(), body);
    }

    /** Spring generates the CSRF token lazily; touching it makes sure the cookie is issued/refreshed. */
    private static final class CsrfCookieFilter extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(jakarta.servlet.http.HttpServletRequest request,
                                        HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
            if (token != null) {
                token.getToken();
            }
            chain.doFilter(request, response);
        }
    }
}
