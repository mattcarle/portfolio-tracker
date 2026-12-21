package com.carle7.portfoliotracker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @DefaultValue("https://localhost:5176") String baseUrl,
        @DefaultValue Oidc oidc) {

    /** The shared identity provider (Keycloak realm). The defaults match the dev realm in carle7-auth. */
    public record Oidc(
            @DefaultValue("http://localhost:8180/realms/carle7") String issuer,
            @DefaultValue("portfolio-tracker") String clientId,
            @DefaultValue("dev-secret-portfolio-tracker") String clientSecret) {
    }
}
