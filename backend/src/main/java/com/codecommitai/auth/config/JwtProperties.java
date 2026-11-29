package com.codecommitai.auth.config;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties("codecommit.auth.jwt")
public record JwtProperties(
        @JsonIgnore String secretBase64,
        @DefaultValue("codecommit-ai") String issuer,
        @DefaultValue("codecommit-ai-api") String audience,
        @DefaultValue("15m") Duration accessTokenLifetime
) {
    @Override
    public String toString() {
        return "JwtProperties[secretBase64=<redacted>]";
    }
}
