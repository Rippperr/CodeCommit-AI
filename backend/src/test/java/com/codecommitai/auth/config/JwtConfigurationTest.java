package com.codecommitai.auth.config;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import tools.jackson.databind.json.JsonMapper;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

class JwtConfigurationTest {

    private static final String TEST_KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private final ApplicationContextRunner context = new ApplicationContextRunner().withUserConfiguration(JwtConfiguration.class);

    @Test
    void bindsConfigurationAndCreatesHs256EncoderAndDecoder() {
        context.withPropertyValues("codecommit.auth.jwt.secret-base64=" + TEST_KEY).run(started -> {
            assertThat(started).hasSingleBean(JwtEncoder.class).hasSingleBean(JwtDecoder.class);
            var properties = started.getBean(JwtProperties.class);
            assertEquals("codecommit-ai", properties.issuer());
            assertEquals("codecommit-ai-api", properties.audience());
            assertEquals(900, properties.accessTokenLifetime().toSeconds());
            var token = started.getBean(JwtEncoder.class)
                    .encode(JwtEncoderParameters.from(JwtClaimsSet.builder().subject("synthetic").build()));
            assertEquals(JWSAlgorithm.HS256, SignedJWT.parse(token.getTokenValue()).getHeader().getAlgorithm());
            assertFalse(properties.toString().contains(TEST_KEY));
            var json = JsonMapper.builder().build().writeValueAsString(properties);
            assertFalse(json.contains(TEST_KEY));
            assertFalse(json.contains("secretBase64"));
        });
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"malformed!-fixture-key", "YWJj"})
    void rejectsMissingMalformedAndShortKeysWithoutEchoingThem(String value) {
        var candidate = value == null ? context : context.withPropertyValues("codecommit.auth.jwt.secret-base64=" + value);
        candidate.run(failed -> {
            assertThat(failed).hasFailed();
            var cause = org.springframework.core.NestedExceptionUtils.getMostSpecificCause(failed.getStartupFailure());
            assertInstanceOf(IllegalStateException.class, cause);
            assertTrue(cause.getMessage().startsWith("JWT_SECRET_BASE64"));
            if (value != null && !value.isEmpty()) {
                assertFalse(failed.getStartupFailure().toString().contains(value));
                assertFalse(cause.getMessage().contains(value));
            }
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"issuer=invalid issuer", "audience=", "access-token-lifetime=0s",
            "access-token-lifetime=16m"})
    void rejectsInvalidIssuerAudienceOrLifetime(String property) {
        context.withPropertyValues("codecommit.auth.jwt.secret-base64=" + TEST_KEY,
                "codecommit.auth.jwt." + property).run(failed -> {
            assertThat(failed).hasFailed();
            var cause = org.springframework.core.NestedExceptionUtils.getMostSpecificCause(failed.getStartupFailure());
            assertInstanceOf(IllegalStateException.class, cause);
            assertTrue(cause.getMessage().startsWith("JWT "));
            assertFalse(cause.getMessage().contains(TEST_KEY));
        });
    }
}
