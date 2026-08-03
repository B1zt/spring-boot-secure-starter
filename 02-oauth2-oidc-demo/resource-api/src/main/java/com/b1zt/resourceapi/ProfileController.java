package com.b1zt.resourceapi;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * Echoes back what the resource server made of the presented token. Useful for showing that the
 * scopes on the token are exactly the ones approved on the consent screen.
 */
@RestController
@RequestMapping("/api/profile")
@Tag(name = "Profile", description = "What this service sees in your token")
public class ProfileController {

    public record TokenView(
            String subject,
            String issuer,
            List<String> scopes,
            List<String> roles,
            List<String> audience,
            Instant issuedAt,
            Instant expiresAt) {
    }

    @GetMapping
    @Operation(summary = "Return the verified token's subject, scopes and roles")
    public TokenView profile(@AuthenticationPrincipal Jwt jwt, Authentication authentication) {
        List<String> authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .toList();

        return new TokenView(
                jwt.getSubject(),
                jwt.getIssuer() == null ? null : jwt.getIssuer().toString(),
                authorities.stream().filter(a -> a.startsWith("SCOPE_")).map(a -> a.substring(6)).toList(),
                authorities.stream().filter(a -> a.startsWith("ROLE_")).map(a -> a.substring(5)).toList(),
                jwt.getAudience() == null ? List.of() : jwt.getAudience(),
                jwt.getIssuedAt(),
                jwt.getExpiresAt());
    }
}
