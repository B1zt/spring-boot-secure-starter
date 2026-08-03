package com.b1zt.authserver.config;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.authorization.InMemoryOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.InMemoryOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.config.annotation.web.configuration.OAuth2AuthorizationServerConfiguration;
import org.springframework.security.oauth2.server.authorization.config.annotation.web.configurers.OAuth2AuthorizationServerConfigurer;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;
import org.springframework.web.cors.CorsConfigurationSource;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Wires the OpenID Connect provider: the protocol endpoints, the registered clients and the signing key.
 *
 * <p>Three clients are registered, because the right token setup depends on whether the client can keep
 * a secret:
 * <ul>
 *   <li>{@code spa-client} is public. It has no secret, so PKCE is mandatory. Spring Authorization
 *       Server deliberately refuses to hand a refresh token to a client authenticated with
 *       {@code none}, so the browser app holds a short lived access token and renews it silently
 *       against the provider session with {@code prompt=none}.</li>
 *   <li>{@code bff-client} is confidential and does get refresh tokens, with rotation on. This is the
 *       shape a server side web app or a backend for frontend uses.</li>
 *   <li>{@code service-client} is confidential and uses the client credentials grant, the shape a
 *       backend job with no user present would use.</li>
 * </ul>
 */
@Configuration
public class AuthorizationServerConfig {

    static final String SPA_CLIENT_ID = "spa-client";
    static final String BFF_CLIENT_ID = "bff-client";
    static final String SERVICE_CLIENT_ID = "service-client";

    /**
     * The protocol endpoints (/oauth2/authorize, /oauth2/token, /oauth2/jwks, the OIDC discovery
     * document and so on). Runs first so it wins over the application's own rules.
     */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    SecurityFilterChain authorizationServerSecurityFilterChain(
            HttpSecurity http, CorsConfigurationSource corsConfigurationSource) throws Exception {
        OAuth2AuthorizationServerConfiguration.applyDefaultSecurity(http);

        // The protocol endpoints live on this chain, not on the application's own chain, so CORS has to
        // be applied here too. Without it a browser based client cannot read the discovery document or
        // call the token endpoint, because the response carries no Access-Control-Allow-Origin header.
        http.cors(cors -> cors.configurationSource(corsConfigurationSource));

        http.getConfigurer(OAuth2AuthorizationServerConfigurer.class)
                .oidc(oidc -> oidc.userInfoEndpoint(Customizer.withDefaults()))
                // A branded consent screen instead of the built in one.
                .authorizationEndpoint(endpoint -> endpoint.consentPage("/oauth2/consent"));

        // Browser requests that need authentication go to the custom login page; API style requests
        // still get a 401 from the default entry point.
        http.exceptionHandling(exceptions -> exceptions.defaultAuthenticationEntryPointFor(
                new LoginUrlAuthenticationEntryPoint("/login"),
                new MediaTypeRequestMatcher(org.springframework.http.MediaType.TEXT_HTML)));

        // The provider validates its own tokens when /userinfo is called.
        http.oauth2ResourceServer(resourceServer -> resourceServer.jwt(Customizer.withDefaults()));

        return http.build();
    }

    /**
     * Issued authorizations and recorded consents. Spring Authorization Server falls back to in-memory
     * stores of its own, but declaring them as beans is what lets the consent controller read them, and
     * it is the seam where a real deployment swaps in the JDBC backed versions so tokens and consents
     * survive a restart and can be shared across instances.
     */
    @Bean
    OAuth2AuthorizationService authorizationService() {
        return new InMemoryOAuth2AuthorizationService();
    }

    @Bean
    OAuth2AuthorizationConsentService authorizationConsentService() {
        return new InMemoryOAuth2AuthorizationConsentService();
    }

    @Bean
    RegisteredClientRepository registeredClientRepository(
            @Value("${app.spa.redirect-uris}") List<String> spaRedirectUris,
            @Value("${app.spa.post-logout-redirect-uris}") List<String> spaLogoutUris,
            @Value("${app.bff-client.secret}") String bffClientSecret,
            @Value("${app.service-client.secret}") String serviceClientSecret,
            org.springframework.security.crypto.password.PasswordEncoder passwordEncoder) {

        RegisteredClient.Builder spa = RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(SPA_CLIENT_ID)
                .clientName("Demo Single Page App")
                // No secret: a single page app cannot keep one. PKCE takes its place.
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .scope(OidcScopes.OPENID)
                .scope(OidcScopes.PROFILE)
                .scope(OidcScopes.EMAIL)
                .scope("messages.read")
                .scope("messages.write")
                .clientSettings(ClientSettings.builder()
                        .requireProofKey(true)
                        .requireAuthorizationConsent(true)
                        .build())
                // Short lived, because a public client cannot be given a refresh token to fall back on.
                .tokenSettings(TokenSettings.builder()
                        .accessTokenTimeToLive(Duration.ofMinutes(5))
                        .build());
        spaRedirectUris.forEach(spa::redirectUri);
        spaLogoutUris.forEach(spa::postLogoutRedirectUri);

        RegisteredClient.Builder bff = RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(BFF_CLIENT_ID)
                .clientName("Server Side Web App")
                .clientSecret(passwordEncoder.encode(bffClientSecret))
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .scope(OidcScopes.OPENID)
                .scope(OidcScopes.PROFILE)
                .scope(OidcScopes.EMAIL)
                .scope("messages.read")
                .scope("messages.write")
                // PKCE is not only for public clients; it also protects a confidential client against
                // code interception.
                .clientSettings(ClientSettings.builder()
                        .requireProofKey(true)
                        .requireAuthorizationConsent(true)
                        .build())
                .tokenSettings(TokenSettings.builder()
                        .accessTokenTimeToLive(Duration.ofMinutes(5))
                        .refreshTokenTimeToLive(Duration.ofHours(8))
                        // Each refresh issues a brand new refresh token and invalidates the old one.
                        .reuseRefreshTokens(false)
                        .build());
        spaRedirectUris.forEach(bff::redirectUri);
        spaLogoutUris.forEach(bff::postLogoutRedirectUri);

        RegisteredClient service = RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(SERVICE_CLIENT_ID)
                .clientName("Backend Service")
                .clientSecret(passwordEncoder.encode(serviceClientSecret))
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .scope("messages.read")
                .tokenSettings(TokenSettings.builder().accessTokenTimeToLive(Duration.ofMinutes(10)).build())
                .build();

        return new InMemoryRegisteredClientRepository(spa.build(), bff.build(), service);
    }

    /**
     * Copies the user's roles into the access token so a resource server can authorize on them, and
     * puts the display name into the id token.
     */
    @Bean
    OAuth2TokenCustomizer<JwtEncodingContext> tokenCustomizer() {
        return context -> {
            if (context.getPrincipal().getPrincipal() instanceof UserDetails user) {
                List<String> roles = user.getAuthorities().stream()
                        .map(authority -> authority.getAuthority().replaceFirst("^ROLE_", ""))
                        .toList();
                context.getClaims().claim("roles", roles);
            }
        };
    }

    /**
     * Generates an RSA key pair at startup. That is fine for a demo: every restart rolls the key and
     * invalidates old tokens. A real deployment loads a persistent key from a keystore or a secret
     * manager instead, so tokens survive a rolling restart.
     */
    @Bean
    JWKSource<SecurityContext> jwkSource() {
        KeyPair keyPair = generateRsaKey();
        RSAKey rsaKey = new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                .privateKey((RSAPrivateKey) keyPair.getPrivate())
                .keyID(UUID.randomUUID().toString())
                .build();
        JWKSet jwkSet = new JWKSet(rsaKey);
        return (selector, context) -> selector.select(jwkSet);
    }

    private static KeyPair generateRsaKey() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException("Could not generate the RSA signing key", ex);
        }
    }

    @Bean
    JwtDecoder jwtDecoder(JWKSource<SecurityContext> jwkSource) {
        return OAuth2AuthorizationServerConfiguration.jwtDecoder(jwkSource);
    }

    @Bean
    AuthorizationServerSettings authorizationServerSettings(@Value("${app.issuer}") String issuer) {
        return AuthorizationServerSettings.builder().issuer(issuer).build();
    }
}
