package org.example.portfoliotracker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @DefaultValue("https://localhost:5176") String baseUrl,
        @DefaultValue Auth auth,
        @DefaultValue Mail mail) {

    public record Auth(
            @DefaultValue("24h") Duration verificationTokenTtl,
            @DefaultValue("1h") Duration resetTokenTtl) {
    }

    public record Mail(
            @DefaultValue("no-reply@portfolio-tracker.local") String from,
            @DefaultValue("false") boolean logLinks) {
    }
}
