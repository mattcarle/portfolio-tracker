package org.example.portfoliotracker.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import org.example.portfoliotracker.auth.api.Dtos.ApiMessage;
import org.example.portfoliotracker.auth.api.Dtos.UserInfo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Session-cookie authentication for a same-origin single-page app.
 * CSRF: Spring sets an XSRF-TOKEN cookie that the SPA echoes back in the X-XSRF-TOKEN header.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    // Scopes the CSRF cookie to this app's path prefix (same as server.servlet.session.cookie.path),
    // since it shares a domain with other apps behind carle7-edge.
    @Value("${app.base-path}")
    private String appBasePath;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectMapper mapper) throws Exception {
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
                // maintaining the securities is for the administrator (everyone can list them, search, add one from a
                // transaction and refresh the latest prices)
                .requestMatchers(HttpMethod.PUT, "/api/securities/*").hasRole("ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/securities/*").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/securities/prices/refresh-history").hasRole("ADMIN")
                .anyRequest().authenticated())
            .formLogin(form -> form
                .loginPage("/login")                       // SPA route; disables Spring's generated login page
                .loginProcessingUrl("/api/auth/login")
                .successHandler((request, response, authentication) ->
                        writeJson(mapper, response, HttpStatus.OK, UserInfo.from(authentication)))
                .failureHandler((request, response, exception) ->
                        writeJson(mapper, response, HttpStatus.UNAUTHORIZED, new ApiMessage(
                                "Invalid user name or password, or the account has not been verified yet.")))
                .permitAll())
            .logout(logout -> logout
                .logoutUrl("/api/auth/logout")
                .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
            // API clients get a 401 instead of a redirect to the login page.
            .exceptionHandling(ex -> ex.defaultAuthenticationEntryPointFor(
                    new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                    request -> request.getRequestURI().startsWith("/api/")
                            || request.getRequestURI().startsWith("/v3/")));
        return http.build();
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
