package com.b1zt.secureapi;

import com.b1zt.secureapi.config.JwtProperties;
import com.b1zt.secureapi.domain.Role;
import com.b1zt.secureapi.domain.UserAccount;
import com.b1zt.secureapi.security.JwtService;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.EnumSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JwtServiceTest {

    private static final String SECRET = "5BQ5QvXy2+lp3NbpzUR8s82bZrKywIbPNNnANmDZIlN9IxgkPJzFpVc+XHBhhYYW";

    private final JwtService jwtService = new JwtService(
            new JwtProperties(SECRET, "test-issuer", Duration.ofMinutes(15), Duration.ofDays(1)));

    private final UserAccount user = new UserAccount(
            "user@example.com", "Uma User", "irrelevant", EnumSet.of(Role.USER, Role.MANAGER));

    @Test
    void createsTokenCarryingSubjectAndRoles() {
        String token = jwtService.createAccessToken(user);

        var claims = jwtService.parse(token).orElseThrow();

        assertThat(claims.getSubject()).isEqualTo("user@example.com");
        assertThat(claims.get("name")).isEqualTo("Uma User");
        assertThat(claims.get("roles", List.class)).containsExactlyInAnyOrder("USER", "MANAGER");
        assertThat(claims.getExpiration()).isAfter(claims.getIssuedAt());
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() {
        var otherKeyService = new JwtService(new JwtProperties(
                "kFeRjQWsqwmqm+Gob/qXbUTLyMSh6QAzD7V+U/cHp6Pqenv130GRTyMoARm3Ox1G",
                "test-issuer", Duration.ofMinutes(15), Duration.ofDays(1)));

        String foreignToken = otherKeyService.createAccessToken(user);

        assertThat(jwtService.parse(foreignToken)).isEmpty();
    }

    @Test
    void rejectsTokenFromAnotherIssuer() {
        var otherIssuerService = new JwtService(
                new JwtProperties(SECRET, "somebody-else", Duration.ofMinutes(15), Duration.ofDays(1)));

        assertThat(jwtService.parse(otherIssuerService.createAccessToken(user))).isEmpty();
    }

    @Test
    void rejectsExpiredToken() {
        var expiringService = new JwtService(
                new JwtProperties(SECRET, "test-issuer", Duration.ofSeconds(-60), Duration.ofDays(1)));

        assertThat(jwtService.parse(expiringService.createAccessToken(user))).isEmpty();
    }

    @Test
    void rejectsTamperedToken() {
        String token = jwtService.createAccessToken(user);
        String tampered = token.substring(0, token.lastIndexOf('.') + 1) + "bm90LWEtc2lnbmF0dXJl";

        assertThat(jwtService.parse(tampered)).isEmpty();
    }
}
