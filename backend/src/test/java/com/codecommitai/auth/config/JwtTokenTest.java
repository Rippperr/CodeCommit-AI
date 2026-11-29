package com.codecommitai.auth.config;

import com.codecommitai.auth.dto.AuthenticatedUser;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.service.JwtService;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class JwtTokenTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final UUID USER_ID = UUID.fromString("12345678-1234-4321-8765-123456789abc");
    private static final String ISSUER = "codecommit-ai";
    private static final String AUDIENCE = "codecommit-ai-api";
    private final byte[] key = new byte[64];
    private final JwtProperties properties = new JwtProperties(Base64.getEncoder().encodeToString(key),
            ISSUER, AUDIENCE, Duration.ofMinutes(15));
    private final JwtConfiguration configuration = new JwtConfiguration();
    private final JwtDecoder decoder = configuration.jwtDecoder(configuration.jwtSigningKey(properties), properties, CLOCK);

    @Test
    void issuesOnlyExpectedClaimsAndDecodesWithHs256() throws Exception {
        var service = new JwtService(configuration.jwtEncoder(configuration.jwtSigningKey(properties)), properties, CLOCK);
        var response = service.issue(new AuthenticatedUser(USER_ID, "fixture@example.com", Role.USER));
        var token = decoder.decode(response.accessToken());
        assertEquals(JWSAlgorithm.HS256, SignedJWT.parse(response.accessToken()).getHeader().getAlgorithm());
        assertEquals("Bearer", response.tokenType());
        assertEquals(900, response.expiresIn());
        assertEquals(USER_ID.toString(), token.getSubject());
        assertEquals(ISSUER, token.getClaimAsString("iss"));
        assertEquals(List.of(AUDIENCE), token.getAudience());
        assertEquals("USER", token.getClaimAsString("role"));
        assertEquals(NOW, token.getIssuedAt());
        assertEquals(NOW.plusSeconds(900), token.getExpiresAt());
        assertEquals(response.expiresIn(), Duration.between(token.getIssuedAt(), token.getExpiresAt()).toSeconds());
        assertEquals(Set.of("iss", "aud", "sub", "iat", "exp", "role"), token.getClaims().keySet());
        assertFalse(response.toString().contains(response.accessToken()));
    }

    @Test
    void rejectsTamperingWrongKeyUnsignedMalformedAndOtherAlgorithms() throws Exception {
        String signed = sign(claims(), key, JWSAlgorithm.HS256);
        var parts = signed.split("\\.");
        var changed = claims();
        changed.put("sub", UUID.randomUUID().toString());
        String changedPayload = sign(changed, key, JWSAlgorithm.HS256).split("\\.")[1];
        assertRejected(parts[0] + "." + changedPayload + "." + parts[2]);
        char replacement = parts[2].charAt(0) == 'A' ? 'B' : 'A';
        assertRejected(parts[0] + "." + parts[1] + "." + replacement + parts[2].substring(1));
        byte[] wrongKey = key.clone();
        wrongKey[0] = 1;
        assertRejected(sign(claims(), wrongKey, JWSAlgorithm.HS256));
        assertRejected(sign(claims(), key, JWSAlgorithm.HS512));
        String none = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertRejected(none + "." + parts[1] + ".");
        assertRejected("malformed-token");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidClaims")
    void rejectsInvalidSignedClaims(ClaimCase testCase) throws Exception {
        var claims = claims();
        testCase.change().accept(claims);
        assertRejected(sign(claims, key, JWSAlgorithm.HS256));
    }

    @Test
    void allowsFiveSecondsOfFutureSkewButExpirationIsStrict() throws Exception {
        var claims = claims();
        claims.put("iat", NOW.plusSeconds(5).getEpochSecond());
        claims.put("nbf", NOW.plusSeconds(5).getEpochSecond());
        assertNotNull(decoder.decode(sign(claims, key, JWSAlgorithm.HS256)));
        claims.put("iat", NOW.minusSeconds(900).getEpochSecond());
        claims.put("exp", NOW.getEpochSecond());
        claims.remove("nbf");
        assertRejected(sign(claims, key, JWSAlgorithm.HS256));
    }

    private static Stream<ClaimCase> invalidClaims() {
        return Stream.of(
                new ClaimCase("expired", c -> { c.put("iat", NOW.minusSeconds(20).getEpochSecond()); c.put("exp", NOW.minusSeconds(1).getEpochSecond()); }),
                new ClaimCase("missing exp", c -> c.remove("exp")),
                new ClaimCase("missing iat", c -> c.remove("iat")),
                new ClaimCase("future iat", c -> c.put("iat", NOW.plusSeconds(6).getEpochSecond())),
                new ClaimCase("future nbf", c -> c.put("nbf", NOW.plusSeconds(6).getEpochSecond())),
                new ClaimCase("wrong issuer", c -> c.put("iss", "another-issuer")),
                new ClaimCase("wrong audience", c -> c.put("aud", List.of("another-api"))),
                new ClaimCase("missing issuer", c -> c.remove("iss")),
                new ClaimCase("missing audience", c -> c.remove("aud")),
                new ClaimCase("invalid subject", c -> c.put("sub", "123")),
                new ClaimCase("noncanonical subject", c -> c.put("sub", USER_ID.toString().toUpperCase(java.util.Locale.ROOT))),
                new ClaimCase("missing subject", c -> c.remove("sub")),
                new ClaimCase("unsupported role", c -> c.put("role", "ADMIN")),
                new ClaimCase("missing role", c -> c.remove("role")),
                new ClaimCase("excessive lifetime", c -> c.put("exp", NOW.plusSeconds(901).getEpochSecond())),
                new ClaimCase("expiration precedes issuance", c -> c.put("iat", c.get("exp"))),
                new ClaimCase("wrong role type", c -> c.put("role", List.of("USER"))),
                new ClaimCase("wrong subject type", c -> c.put("sub", 123)),
                new ClaimCase("wrong issuer type", c -> c.put("iss", 123)),
                new ClaimCase("wrong audience type", c -> c.put("aud", List.of(AUDIENCE, 123))),
                new ClaimCase("wrong exp type", c -> c.put("exp", c.get("exp").toString())),
                new ClaimCase("wrong iat type", c -> c.put("iat", c.get("iat").toString())),
                new ClaimCase("wrong nbf type", c -> c.put("nbf", "invalid")),
                new ClaimCase("null nbf", c -> c.put("nbf", null)),
                new ClaimCase("fractional iat", c -> c.put("iat", NOW.getEpochSecond() + 0.5)),
                new ClaimCase("overflowing exp", c -> c.put("exp", NOW.plusSeconds(900).getEpochSecond() + (1L << 61))));
    }

    private Map<String, Object> claims() {
        return new HashMap<>(Map.of("iss", ISSUER, "aud", List.of(AUDIENCE), "sub", USER_ID.toString(),
                "role", "USER", "iat", NOW.getEpochSecond(), "exp", NOW.plusSeconds(900).getEpochSecond()));
    }

    private String sign(Map<String, Object> claims, byte[] signingKey, JWSAlgorithm algorithm) throws Exception {
        var jws = new JWSObject(new JWSHeader.Builder(algorithm).type(JOSEObjectType.JWT).build(), new Payload(claims));
        jws.sign(new MACSigner(signingKey));
        return jws.serialize();
    }

    private void assertRejected(String token) {
        var failure = assertThrows(JwtException.class, () -> decoder.decode(token));
        assertEquals("Invalid access token", failure.getMessage());
        assertNull(failure.getCause());
    }

    private record ClaimCase(String name, Consumer<Map<String, Object>> change) {
        @Override public String toString() { return name; }
    }
}
