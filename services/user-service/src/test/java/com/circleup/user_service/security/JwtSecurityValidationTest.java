package com.circleup.user_service.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;

import com.circleup.user_service.config.SecurityConfig;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

/**
 * Unit tests for JWT configuration validation, HS256 signature verification,
 * algorithm enforcement, claim validation, clock-skew handling, role-to-
 * authority conversion, and Redis token-version validation rules.
 *
 * Uses test-only secrets — never real credentials.
 */
class JwtSecurityValidationTest {

    // Test-only raw UTF-8 secrets (never Base64-decoded, never used in production).
    private static final String TEST_SECRET = "test-only-raw-utf8-secret-key-for-circleup-hs256-signing!";
    private static final String WRONG_SECRET = "different-test-only-secret-key-for-negative-tests-12345!";
    private static final String ISSUER = "circleup-auth-service";
    private static final Instant FIXED_NOW = Instant.parse("2026-12-20T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private JwtProperties properties;
    private JwtDecoder decoder;

    @BeforeEach
    void setUp() {
        properties = defaultProperties(TEST_SECRET);
        TokenVersionStore matchingStore = userId -> Optional.of("3");
        decoder = SecurityConfig.buildJwtDecoder(properties, matchingStore, FIXED_CLOCK);
    }

    private JwtProperties defaultProperties(String secret) {
        return new JwtProperties(
                secret,
                ISSUER,
                "ACCESS",
                "tokenType",
                "roles",
                "ver",
                Duration.ofSeconds(60));
    }

    private JWTClaimsSet.Builder validClaims() {
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject(USER_ID.toString())
                .jwtID(UUID.randomUUID().toString())
                .issueTime(Date.from(FIXED_NOW.minusSeconds(10)))
                .expirationTime(Date.from(FIXED_NOW.plusSeconds(900)))
                .claim("tokenType", "ACCESS")
                .claim("ver", 3L)
                .claim("roles", List.of("ROLE_USER"));
    }

    private String signHs256(JWTClaimsSet claims, String secret) throws Exception {
        return signWithMac(JWSAlgorithm.HS256, claims, secret);
    }

    private String signWithMac(JWSAlgorithm algorithm, JWTClaimsSet claims, String secret) throws Exception {
        SignedJWT jwt = new SignedJWT(new JWSHeader(algorithm), claims);
        JWSSigner signer = new MACSigner(secret.getBytes(StandardCharsets.UTF_8));
        jwt.sign(signer);
        return jwt.serialize();
    }

    private String unsignedAlgNoneToken(JWTClaimsSet claims) {
        String header = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(claims.toString().getBytes(StandardCharsets.UTF_8));
        return header + "." + payload + ".";
    }

    // --- Secret configuration tests ---

    @Test
    void secretValidationRejectsMissingOrShortSecretAndRedactsToString() {
        assertThrows(IllegalStateException.class, () -> defaultProperties(null));
        assertThrows(IllegalStateException.class, () -> defaultProperties("   "));
        assertThrows(IllegalStateException.class, () -> defaultProperties("x".repeat(31)));

        JwtProperties exact32 = defaultProperties("x".repeat(32));
        assertEquals(32, exact32.secretBytes().length);
        assertFalse(exact32.toString().contains("xxxx"), "toString must redact secret");
        assertTrue(exact32.toString().contains("<REDACTED>"));
    }

    @Test
    void secretValidationCountsUtf8BytesAndDoesNotBase64Decode() {
        String utf8ThirtyTwoBytes = "é".repeat(16);
        assertEquals(32, utf8ThirtyTwoBytes.getBytes(StandardCharsets.UTF_8).length);
        assertEquals(32, defaultProperties(utf8ThirtyTwoBytes).secretBytes().length);

        String base64LookingSecret = Base64.getEncoder()
                .encodeToString("a".repeat(24).getBytes(StandardCharsets.UTF_8));
        assertEquals(32, base64LookingSecret.length());
        assertEquals(32, defaultProperties(base64LookingSecret).secretBytes().length);
    }

    // --- Valid token & role conversion ---

    @Test
    void validTokenDecodesAndDoesNotRequireAudienceOrEmail() throws Exception {
        String token = signHs256(validClaims().build(), TEST_SECRET);

        Jwt jwt = decoder.decode(token);

        assertEquals(USER_ID.toString(), jwt.getSubject());
        assertEquals(ISSUER, jwt.getClaimAsString("iss"));
        assertEquals("ACCESS", jwt.getClaimAsString("tokenType"));
        assertEquals(3L, (Long) jwt.getClaim("ver"));
        assertTrue(jwt.getAudience() == null || jwt.getAudience().isEmpty());
        assertNull(jwt.getClaim("email"));
    }

    @Test
    void roleConverterMapsRolesToSpringSecurityAuthorities() throws Exception {
        JWTClaimsSet claims = validClaims()
                .claim("roles", List.of("ROLE_USER", "ROLE_ADMIN"))
                .build();
        Jwt jwt = decoder.decode(signHs256(claims, TEST_SECRET));

        JwtRoleConverter converter = new JwtRoleConverter("roles");
        AbstractAuthenticationToken auth = converter.convert(jwt);

        assertEquals(USER_ID.toString(), auth.getName());
        assertEquals(2, auth.getAuthorities().size());
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> "ROLE_USER".equals(a.getAuthority())));
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())));
    }

    // --- Malformed, signature, algorithm ---

    @Test
    void rejectsMalformedToken() {
        assertThrows(JwtException.class, () -> decoder.decode("not.a.valid.jwt"));
    }

    @Test
    void rejectsInvalidSignature() throws Exception {
        String token = signHs256(validClaims().build(), WRONG_SECRET);
        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsWrongAlgorithmHs384Hs512NoneAndRs256() throws Exception {
        String longSecret = TEST_SECRET + TEST_SECRET;
        JwtDecoder longSecretDecoder = SecurityConfig.buildJwtDecoder(
                defaultProperties(longSecret), userId -> Optional.of("3"), FIXED_CLOCK);

        String hs384Token = signWithMac(JWSAlgorithm.HS384, validClaims().build(), longSecret);
        String hs512Token = signWithMac(JWSAlgorithm.HS512, validClaims().build(), longSecret);
        String noneToken = unsignedAlgNoneToken(validClaims().build());

        KeyPairGenerator keyGen = KeyPairGenerator.getInstance("RSA");
        keyGen.initialize(2048);
        KeyPair keyPair = keyGen.generateKeyPair();
        SignedJWT rsJwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), validClaims().build());
        rsJwt.sign(new RSASSASigner(keyPair.getPrivate()));
        String rs256Token = rsJwt.serialize();

        assertThrows(JwtException.class, () -> longSecretDecoder.decode(hs384Token));
        assertThrows(JwtException.class, () -> longSecretDecoder.decode(hs512Token));
        assertThrows(JwtException.class, () -> longSecretDecoder.decode(noneToken));
        assertThrows(JwtException.class, () -> longSecretDecoder.decode(rs256Token));
    }

    // --- Issuer, expiration, clock skew, iat ---

    @Test
    void rejectsWrongIssuer() throws Exception {
        String token = signHs256(validClaims().issuer("other-service").build(), TEST_SECRET);
        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsExpiredTokenBeyondClockSkewAndAcceptsWithinClockSkew() throws Exception {
        String withinSkew = signHs256(
                validClaims()
                        .issueTime(Date.from(FIXED_NOW.minusSeconds(959)))
                        .expirationTime(Date.from(FIXED_NOW.minusSeconds(59)))
                        .build(),
                TEST_SECRET);
        assertEquals(USER_ID.toString(), decoder.decode(withinSkew).getSubject());

        String beyondSkew = signHs256(
                validClaims()
                        .issueTime(Date.from(FIXED_NOW.minusSeconds(961)))
                        .expirationTime(Date.from(FIXED_NOW.minusSeconds(61)))
                        .build(),
                TEST_SECRET);
        assertThrows(JwtException.class, () -> decoder.decode(beyondSkew));
    }

    @Test
    void rejectsMissingExpAndMissingIatAndFutureIatBeyondSkew() throws Exception {
        String missingExp = signHs256(validClaims().expirationTime(null).build(), TEST_SECRET);
        String missingIat = signHs256(validClaims().issueTime(null).build(), TEST_SECRET);
        String iatWithinSkew = signHs256(
                validClaims().issueTime(Date.from(FIXED_NOW.plusSeconds(59))).build(),
                TEST_SECRET);
        String iatBeyondSkew = signHs256(
                validClaims().issueTime(Date.from(FIXED_NOW.plusSeconds(61))).build(),
                TEST_SECRET);

        assertThrows(JwtException.class, () -> decoder.decode(missingExp));
        assertThrows(JwtException.class, () -> decoder.decode(missingIat));
        assertEquals(USER_ID.toString(), decoder.decode(iatWithinSkew).getSubject());
        assertThrows(JwtException.class, () -> decoder.decode(iatBeyondSkew));
    }

    // --- Token type, sub, jti, ver, roles ---

    @Test
    void rejectsWrongOrMissingTokenType() throws Exception {
        String refresh = signHs256(validClaims().claim("tokenType", "REFRESH").build(), TEST_SECRET);
        String missing = signHs256(validClaims().claim("tokenType", null).build(), TEST_SECRET);
        String nonString = signHs256(validClaims().claim("tokenType", 123).build(), TEST_SECRET);
        String wrongClaimName = signHs256(validClaims().claim("tokenType", null).claim("type", "ACCESS").build(), TEST_SECRET);

        assertThrows(JwtException.class, () -> decoder.decode(refresh));
        assertThrows(JwtException.class, () -> decoder.decode(missing));
        assertThrows(JwtException.class, () -> decoder.decode(nonString));
        assertThrows(JwtException.class, () -> decoder.decode(wrongClaimName));
    }

    @Test
    void rejectsInvalidOrMissingSubjectUuid() throws Exception {
        String missing = signHs256(validClaims().subject(null).build(), TEST_SECRET);
        String bad = signHs256(validClaims().subject("not-a-uuid").build(), TEST_SECRET);
        String loose = signHs256(validClaims().subject("1-2-3-4-5").build(), TEST_SECRET);

        assertThrows(JwtException.class, () -> decoder.decode(missing));
        assertThrows(JwtException.class, () -> decoder.decode(bad));
        assertThrows(JwtException.class, () -> decoder.decode(loose));
    }

    @Test
    void rejectsInvalidOrMissingJtiUuid() throws Exception {
        String missing = signHs256(validClaims().jwtID(null).build(), TEST_SECRET);
        String bad = signHs256(validClaims().jwtID("not-a-uuid").build(), TEST_SECRET);

        assertThrows(JwtException.class, () -> decoder.decode(missing));
        assertThrows(JwtException.class, () -> decoder.decode(bad));
    }

    @Test
    void rejectsNegativeMissingOrNonIntegerVersion() throws Exception {
        String negative = signHs256(validClaims().claim("ver", -1L).build(), TEST_SECRET);
        String missing = signHs256(validClaims().claim("ver", null).build(), TEST_SECRET);
        String decimal = signHs256(validClaims().claim("ver", 1.5).build(), TEST_SECRET);
        String asString = signHs256(validClaims().claim("ver", "3").build(), TEST_SECRET);

        assertThrows(JwtException.class, () -> decoder.decode(negative));
        assertThrows(JwtException.class, () -> decoder.decode(missing));
        assertThrows(JwtException.class, () -> decoder.decode(decimal));
        assertThrows(JwtException.class, () -> decoder.decode(asString));
    }

    @Test
    void acceptsZeroVersionWhenRedisExplicitlyStoresZero() throws Exception {
        JwtDecoder zeroDecoder = SecurityConfig.buildJwtDecoder(
                properties, userId -> Optional.of("0"), FIXED_CLOCK);
        String zeroToken = signHs256(validClaims().claim("ver", 0L).build(), TEST_SECRET);

        assertEquals(0L, (Long) zeroDecoder.decode(zeroToken).getClaim("ver"));
    }

    @Test
    void rejectsInvalidOrEmptyRoles() throws Exception {
        String missing = signHs256(validClaims().claim("roles", null).build(), TEST_SECRET);
        String empty = signHs256(validClaims().claim("roles", List.of()).build(), TEST_SECRET);
        String unknown = signHs256(validClaims().claim("roles", List.of("ROLE_SUPERADMIN")).build(), TEST_SECRET);
        String unprefixed = signHs256(validClaims().claim("roles", List.of("USER")).build(), TEST_SECRET);
        String singleString = signHs256(validClaims().claim("roles", "ROLE_USER").build(), TEST_SECRET);

        assertThrows(JwtException.class, () -> decoder.decode(missing));
        assertThrows(JwtException.class, () -> decoder.decode(empty));
        assertThrows(JwtException.class, () -> decoder.decode(unknown));
        assertThrows(JwtException.class, () -> decoder.decode(unprefixed));
        assertThrows(JwtException.class, () -> decoder.decode(singleString));
    }

    // --- Redis token version validation contract ---

    @Test
    void rejectsVersionMismatchAsTokenRevoked() throws Exception {
        JwtDecoder mismatchDecoder = SecurityConfig.buildJwtDecoder(
                properties, userId -> Optional.of("4"), FIXED_CLOCK);
        String staleToken = signHs256(validClaims().claim("ver", 3L).build(), TEST_SECRET);

        JwtValidationException ex = assertThrows(JwtValidationException.class,
                () -> mismatchDecoder.decode(staleToken));
        assertTrue(ex.getErrors().stream()
                .anyMatch(e -> TokenVersionJwtValidator.ERROR_TOKEN_REVOKED.equals(e.getErrorCode())));
    }

    @Test
    void rejectsMissingKeyAsTokenRevokedEvenWhenJwtVersionIsZero() throws Exception {
        JwtDecoder missingKeyDecoder = SecurityConfig.buildJwtDecoder(
                properties, userId -> Optional.empty(), FIXED_CLOCK);
        String zeroToken = signHs256(validClaims().claim("ver", 0L).build(), TEST_SECRET);

        JwtValidationException ex = assertThrows(JwtValidationException.class,
                () -> missingKeyDecoder.decode(zeroToken));
        assertTrue(ex.getErrors().stream()
                .anyMatch(e -> TokenVersionJwtValidator.ERROR_TOKEN_REVOKED.equals(e.getErrorCode())));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "DISABLED",
            "disabled",
            "",
            "   ",
            "-1",
            "+3",
            " 3",
            "3 ",
            "3.0",
            "abc",
            "99999999999999999999999999"
    })
    void rejectsDisabledAndInvalidRedisValuesAsTokenRevoked(String storedValue) throws Exception {
        JwtDecoder invalidStoreDecoder = SecurityConfig.buildJwtDecoder(
                properties, userId -> Optional.of(storedValue), FIXED_CLOCK);
        String token = signHs256(validClaims().claim("ver", 3L).build(), TEST_SECRET);

        JwtValidationException ex = assertThrows(JwtValidationException.class,
                () -> invalidStoreDecoder.decode(token));
        assertTrue(ex.getErrors().stream()
                .anyMatch(e -> TokenVersionJwtValidator.ERROR_TOKEN_REVOKED.equals(e.getErrorCode())));
    }

    @Test
    void mapsRedisUnavailableToAuthRevocationUnavailable() throws Exception {
        JwtDecoder downDecoder = SecurityConfig.buildJwtDecoder(
                properties, userId -> { throw new TokenVersionCheckUnavailableException("Redis down"); },
                FIXED_CLOCK);
        JwtDecoder runtimeExDecoder = SecurityConfig.buildJwtDecoder(
                properties, userId -> { throw new RuntimeException("Connection reset"); },
                FIXED_CLOCK);
        String token = signHs256(validClaims().build(), TEST_SECRET);

        JwtValidationException downEx = assertThrows(JwtValidationException.class,
                () -> downDecoder.decode(token));
        assertTrue(downEx.getErrors().stream()
                .anyMatch(e -> TokenVersionJwtValidator.ERROR_REVOCATION_UNAVAILABLE.equals(e.getErrorCode())));

        JwtValidationException runtimeEx = assertThrows(JwtValidationException.class,
                () -> runtimeExDecoder.decode(token));
        assertTrue(runtimeEx.getErrors().stream()
                .anyMatch(e -> TokenVersionJwtValidator.ERROR_REVOCATION_UNAVAILABLE.equals(e.getErrorCode())));
    }

    @Test
    void doesNotCallTokenVersionStoreWhenClaimsAreInvalid() throws Exception {
        boolean[] storeCalled = {false};
        JwtDecoder trackingDecoder = SecurityConfig.buildJwtDecoder(
                properties,
                userId -> {
                    storeCalled[0] = true;
                    return Optional.of("3");
                },
                FIXED_CLOCK);

        String expiredToken = signHs256(
                validClaims()
                        .issueTime(Date.from(FIXED_NOW.minusSeconds(1020)))
                        .expirationTime(Date.from(FIXED_NOW.minusSeconds(120)))
                        .build(),
                TEST_SECRET);

        assertThrows(JwtException.class, () -> trackingDecoder.decode(expiredToken));
        assertFalse(storeCalled[0], "Store must not be queried when core JWT validation fails");
    }
}
