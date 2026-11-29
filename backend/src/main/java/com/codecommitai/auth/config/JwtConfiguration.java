package com.codecommitai.auth.config;

import com.nimbusds.jwt.SignedJWT;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfiguration {

    private static final Duration ACCESS_TOKEN_LIFETIME = Duration.ofMinutes(15);
    private static final Duration CLOCK_SKEW = Duration.ofSeconds(5);
    private static final String INVALID_TOKEN = "Invalid access token";

    @Bean
    public Clock jwtClock() {
        return Clock.systemUTC();
    }

    @Bean
    SecretKey jwtSigningKey(JwtProperties properties) {
        if (!validIdentifier(properties.issuer()) || !validIdentifier(properties.audience())) {
            throw new IllegalStateException("JWT issuer and audience must be nonblank and contain no whitespace");
        }
        if (!ACCESS_TOKEN_LIFETIME.equals(properties.accessTokenLifetime())) {
            throw new IllegalStateException("JWT access token lifetime must be 15 minutes");
        }
        if (properties.secretBase64() == null || properties.secretBase64().isBlank()) {
            throw new IllegalStateException("JWT_SECRET_BASE64 is required");
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(properties.secretBase64());
        } catch (IllegalArgumentException invalidBase64) {
            throw new IllegalStateException("JWT_SECRET_BASE64 must be valid Base64");
        }
        try {
            if (key.length < 32) {
                throw new IllegalStateException("JWT_SECRET_BASE64 must encode at least 32 bytes");
            }
            return new SecretKeySpec(key, "HmacSHA256");
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
        return NimbusJwtEncoder.withSecretKey(jwtSigningKey).algorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey jwtSigningKey, JwtProperties properties, Clock jwtClock) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSigningKey)
                .macAlgorithm(MacAlgorithm.HS256).build();
        var timestamps = new JwtTimestampValidator(CLOCK_SKEW);
        timestamps.setClock(jwtClock);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                timestamps,
                new JwtIssuerValidator(properties.issuer()),
                new JwtAudienceValidator(properties.audience()),
                jwt -> validateAccessClaims(jwt, properties, jwtClock)
        ));
        return token -> {
            try {
                Jwt decoded = decoder.decode(token);
                // Nimbus converts NumericDate to milliseconds. Verify the signed values survived
                // conversion exactly, including an explicitly supplied not-before claim.
                var claims = SignedJWT.parse(token).getPayload().toJSONObject();
                if (claims == null || !matchesNumericDate(claims.get("iat"), decoded.getIssuedAt())
                        || !matchesNumericDate(claims.get("exp"), decoded.getExpiresAt())
                        || (claims.containsKey("nbf") && !matchesNumericDate(claims.get("nbf"), decoded.getNotBefore()))) {
                    throw new BadJwtException(INVALID_TOKEN);
                }
                return decoded;
            } catch (BadJwtException | ParseException | NumberFormatException invalid) {
                throw new BadJwtException(INVALID_TOKEN);
            } catch (JwtException failure) {
                throw new JwtException(INVALID_TOKEN);
            }
        };
    }

    private static boolean matchesNumericDate(Object value, Instant decoded) {
        return decoded != null && value instanceof Number number
                && new BigDecimal(number.toString()).compareTo(BigDecimal.valueOf(decoded.getEpochSecond())) == 0;
    }

    private static OAuth2TokenValidatorResult validateAccessClaims(Jwt jwt, JwtProperties properties, Clock clock) {
        Instant now = clock.instant();
        Instant issuedAt = jwt.getIssuedAt();
        Instant expiresAt = jwt.getExpiresAt();
        if (issuedAt == null || expiresAt == null || !expiresAt.isAfter(now)
                || issuedAt.isAfter(now.plus(CLOCK_SKEW)) || !expiresAt.isAfter(issuedAt)
                || Duration.between(issuedAt, expiresAt).compareTo(properties.accessTokenLifetime()) > 0
                || !isCanonicalUuid(jwt.getSubject()) || !"USER".equals(jwt.getClaims().get("role"))) {
            return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", INVALID_TOKEN, null));
        }
        return OAuth2TokenValidatorResult.success();
    }

    private static boolean isCanonicalUuid(String subject) {
        if (subject == null || subject.length() != 36) {
            return false;
        }
        try {
            return UUID.fromString(subject).toString().equals(subject);
        } catch (IllegalArgumentException invalidUuid) {
            return false;
        }
    }

    private static boolean validIdentifier(String value) {
        return value != null && !value.isBlank()
                && value.codePoints().noneMatch(point -> Character.isWhitespace(point) || Character.isSpaceChar(point));
    }
}
