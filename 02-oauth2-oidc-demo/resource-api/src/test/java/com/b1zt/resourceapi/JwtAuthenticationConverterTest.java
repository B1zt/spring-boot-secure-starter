package com.b1zt.resourceapi;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the claim to authority mapping directly. The MockMvc {@code jwt()} post processor builds its
 * own authorities and does not run this converter, so without this test the roles mapping would be
 * untested.
 */
class JwtAuthenticationConverterTest {

    private final ResourceServerConfig config =
            new ResourceServerConfig(List.of("http://127.0.0.1:5174"));

    private static Jwt.Builder token() {
        return Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("alice")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300));
    }

    private List<String> authoritiesFor(Jwt jwt) {
        var authentication = config.jwtAuthenticationConverter().convert(jwt);
        assertThat(authentication).isNotNull();
        return authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).sorted().toList();
    }

    @Test
    void mapsScopesToScopePrefixedAuthorities() {
        Jwt jwt = token().claim("scope", "openid messages.read messages.write").build();

        assertThat(authoritiesFor(jwt))
                .containsExactly("SCOPE_messages.read", "SCOPE_messages.write", "SCOPE_openid");
    }

    @Test
    void mapsTheRolesClaimToRolePrefixedAuthorities() {
        Jwt jwt = token()
                .claim("scope", "messages.read")
                .claim("roles", List.of("USER", "ADMIN"))
                .build();

        assertThat(authoritiesFor(jwt))
                .containsExactly("ROLE_ADMIN", "ROLE_USER", "SCOPE_messages.read");
    }

    @Test
    void toleratesATokenWithNeitherScopesNorRoles() {
        assertThat(authoritiesFor(token().claim("sub", "alice").build())).isEmpty();
    }

    @Test
    void keepsScopesAndRolesInSeparateNamespaces() {
        // A scope called "ADMIN" must not become the ADMIN role.
        Jwt jwt = token().claim("scope", "ADMIN").build();

        assertThat(authoritiesFor(jwt)).containsExactly("SCOPE_ADMIN");
    }
}
