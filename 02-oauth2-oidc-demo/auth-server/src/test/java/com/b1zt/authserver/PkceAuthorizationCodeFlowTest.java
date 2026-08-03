package com.b1zt.authserver;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Walks the whole authorization code flow with PKCE the way a browser does: authorize, consent,
 * exchange the code with the verifier. Also covers the two ways the exchange must fail, and the
 * difference in what a public and a confidential client are allowed to receive.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PkceAuthorizationCodeFlowTest {

    private static final String PUBLIC_CLIENT = "spa-client";
    private static final String CONFIDENTIAL_CLIENT = "bff-client";
    private static final String CONFIDENTIAL_SECRET = "bff-secret";
    private static final String REDIRECT_URI = "http://127.0.0.1:5174/callback";
    private static final String SCOPE = "openid profile messages.read";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void discoveryDocumentAdvertisesTheExpectedIssuerAndPkceSupport() throws Exception {
        mockMvc.perform(get("/.well-known/openid-configuration"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issuer").value("http://127.0.0.1:9000"))
                .andExpect(jsonPath("$.authorization_endpoint").exists())
                .andExpect(jsonPath("$.token_endpoint").exists())
                .andExpect(jsonPath("$.userinfo_endpoint").exists())
                .andExpect(jsonPath("$.jwks_uri").exists())
                .andExpect(jsonPath("$.code_challenge_methods_supported[0]").value("S256"));
    }

    @Test
    void jwkSetExposesAPublicSigningKeyAndNoPrivateMaterial() throws Exception {
        String jwks = mockMvc.perform(get("/oauth2/jwks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andReturn().getResponse().getContentAsString();

        // "d" is the RSA private exponent. It must never appear on the public endpoint.
        assertThat(jwks).doesNotContain("\"d\"");
    }

    @Test
    void publicClientGetsIdAndAccessTokensThroughPkce() throws Exception {
        String codeVerifier = "a-code-verifier-long-enough-to-satisfy-the-spec-1234567890";
        String code = authorizeAndConsent(PUBLIC_CLIENT, s256(codeVerifier), "alice");

        String tokenResponse = mockMvc.perform(post("/oauth2/token")
                        .param("grant_type", "authorization_code")
                        .param("code", code)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("client_id", PUBLIC_CLIENT)
                        .param("code_verifier", codeVerifier)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").isNotEmpty())
                .andExpect(jsonPath("$.id_token").isNotEmpty())
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                // Spring Authorization Server refuses to issue a refresh token to a client that
                // authenticated with "none". A browser app cannot protect one, so it does not get one.
                .andExpect(jsonPath("$.refresh_token").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        Map<String, Object> claims = decodeJwtPayload(
                objectMapper.readTree(tokenResponse).get("access_token").asText());
        assertThat(claims.get("sub")).isEqualTo("alice");
        assertThat(claims.get("iss")).isEqualTo("http://127.0.0.1:9000");
        assertThat(claims.get("roles").toString()).contains("USER");
        assertThat(claims.get("scope").toString()).contains("messages.read");
    }

    @Test
    void confidentialClientGetsARefreshTokenAndEachUseRotatesIt() throws Exception {
        String codeVerifier = "another-code-verifier-that-is-plenty-long-0987654321";
        String code = authorizeAndConsent(CONFIDENTIAL_CLIENT, s256(codeVerifier), "bob");

        String tokenResponse = mockMvc.perform(post("/oauth2/token")
                        .header("Authorization", basicAuth(CONFIDENTIAL_CLIENT, CONFIDENTIAL_SECRET))
                        .param("grant_type", "authorization_code")
                        .param("code", code)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("code_verifier", codeVerifier)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refresh_token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        JsonNode tokens = objectMapper.readTree(tokenResponse);
        String refreshToken = tokens.get("refresh_token").asText();

        String refreshed = mockMvc.perform(post("/oauth2/token")
                        .header("Authorization", basicAuth(CONFIDENTIAL_CLIENT, CONFIDENTIAL_SECRET))
                        .param("grant_type", "refresh_token")
                        .param("refresh_token", refreshToken)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        // reuseRefreshTokens(false) means every refresh hands back a new one.
        String rotated = objectMapper.readTree(refreshed).get("refresh_token").asText();
        assertThat(rotated).isNotEqualTo(refreshToken);

        // The token that was already exchanged must not work a second time.
        mockMvc.perform(post("/oauth2/token")
                        .header("Authorization", basicAuth(CONFIDENTIAL_CLIENT, CONFIDENTIAL_SECRET))
                        .param("grant_type", "refresh_token")
                        .param("refresh_token", refreshToken)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(status().isBadRequest());
    }

    @Test
    void clientCredentialsGrantWorksForTheServiceClient() throws Exception {
        mockMvc.perform(post("/oauth2/token")
                        .header("Authorization", basicAuth("service-client", "service-secret"))
                        .param("grant_type", "client_credentials")
                        .param("scope", "messages.read")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").isNotEmpty())
                // No user is involved in this grant, so there is no id token.
                .andExpect(jsonPath("$.id_token").doesNotExist());
    }

    @Test
    void tokenExchangeFailsWhenTheVerifierDoesNotMatchTheChallenge() throws Exception {
        String code = authorizeAndConsent(PUBLIC_CLIENT,
                s256("the-real-verifier-that-was-used-at-authorize-time"), "alice");

        mockMvc.perform(post("/oauth2/token")
                        .param("grant_type", "authorization_code")
                        .param("code", code)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("client_id", PUBLIC_CLIENT)
                        .param("code_verifier", "a-completely-different-verifier-value-1234567890")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(status().isBadRequest());
    }

    @Test
    void authorizationCodeCannotBeReplayed() throws Exception {
        String codeVerifier = "replay-test-verifier-that-is-long-enough-here-123456";
        String code = authorizeAndConsent(PUBLIC_CLIENT, s256(codeVerifier), "alice");

        MockHttpServletRequestBuilder exchange = post("/oauth2/token")
                .param("grant_type", "authorization_code")
                .param("code", code)
                .param("redirect_uri", REDIRECT_URI)
                .param("client_id", PUBLIC_CLIENT)
                .param("code_verifier", codeVerifier)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);

        mockMvc.perform(exchange).andExpect(status().isOk());
        mockMvc.perform(exchange).andExpect(status().isBadRequest());
    }

    @Test
    void authorizeIsRejectedWhenPkceParametersAreMissing() throws Exception {
        // The client is registered with requireProofKey(true), so a plain code request is refused.
        MvcResult result = mockMvc.perform(get(authorizeUri(PUBLIC_CLIENT, null, null))
                        .with(user("alice").roles("USER")))
                .andReturn();

        String location = result.getResponse().getRedirectedUrl();
        assertThat(location).as("a PKCE-less request should bounce back to the client with an error")
                .isNotNull();
        assertThat(location).contains("error=invalid_request");
    }

    @Test
    void unknownClientIsRejected() throws Exception {
        // An unknown client id must not cause a redirect, because the redirect target cannot be trusted.
        mockMvc.perform(get(authorizeUri("not-a-registered-client",
                        s256("verifier-value-that-is-long-enough-here-1234567890"), null))
                        .with(user("alice").roles("USER")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void loginPageRendersWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/login")).andExpect(status().isOk());
    }

    /**
     * The protocol endpoints sit on their own filter chain. If CORS is only configured on the
     * application's chain, a browser client cannot read the discovery document or call the token
     * endpoint at all, and the failure looks like an unrelated network error in the client.
     */
    @Test
    void protocolEndpointsAnswerBrowserClientsWithCorsHeaders() throws Exception {
        mockMvc.perform(get("/.well-known/openid-configuration").header("Origin", "http://127.0.0.1:8082"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://127.0.0.1:8082"));

        mockMvc.perform(options("/oauth2/token")
                        .header("Origin", "http://127.0.0.1:5174")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://127.0.0.1:5174"));
    }

    @Test
    void anUnknownOriginIsNotGrantedCors() throws Exception {
        mockMvc.perform(options("/oauth2/token")
                        .header("Origin", "https://somewhere-else.example.com")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }

    /**
     * Performs the authorize request, approves the consent screen when one is shown, and returns the
     * authorization code from the redirect back to the client.
     *
     * <p>Consent is remembered per user and per client, so a later call in the same context skips the
     * consent screen and lands straight on the client redirect. Both paths are handled here rather than
     * making the tests depend on the order they run in.
     */
    private String authorizeAndConsent(String clientId, String codeChallenge, String username)
            throws Exception {
        MockHttpSession session = new MockHttpSession();

        MvcResult authorizeResult = mockMvc.perform(get(authorizeUri(clientId, codeChallenge, null))
                        .session(session)
                        .with(user(username).roles(username.equals("bob") ? "ADMIN" : "USER")))
                .andReturn();

        String redirect = authorizeResult.getResponse().getRedirectedUrl();
        assertThat(redirect).as("authorize should have redirected somewhere").isNotNull();

        if (redirect.startsWith(REDIRECT_URI)) {
            return requireCode(redirect);
        }

        assertThat(redirect).as("expected the consent page").contains("/oauth2/consent");
        String consentState = queryParam(redirect, "state");

        MvcResult consentResult = mockMvc.perform(post("/oauth2/authorize")
                        .param("client_id", clientId)
                        .param("state", consentState)
                        .param("scope", "profile")
                        .param("scope", "messages.read")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .session(session)
                        .with(user(username).roles(username.equals("bob") ? "ADMIN" : "USER")))
                .andReturn();

        String clientRedirect = consentResult.getResponse().getRedirectedUrl();
        assertThat(clientRedirect).as("expected a redirect back to the client").startsWith(REDIRECT_URI);
        return requireCode(clientRedirect);
    }

    private static String requireCode(String clientRedirect) {
        return Objects.requireNonNull(queryParam(clientRedirect, "code"),
                "no authorization code in " + clientRedirect);
    }

    /**
     * The authorization endpoint reads GET parameters out of the real query string rather than the
     * servlet parameter map, so these requests have to be built as a full URI.
     */
    private static URI authorizeUri(String clientId, String codeChallenge, String prompt) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath("/oauth2/authorize")
                .queryParam("response_type", "code")
                .queryParam("client_id", clientId)
                .queryParam("redirect_uri", REDIRECT_URI)
                .queryParam("scope", SCOPE)
                .queryParam("state", "client-state-value");
        if (codeChallenge != null) {
            builder.queryParam("code_challenge", codeChallenge).queryParam("code_challenge_method", "S256");
        }
        if (prompt != null) {
            builder.queryParam("prompt", prompt);
        }
        return builder.build().encode().toUri();
    }

    /**
     * Reads one query parameter out of a redirect URL. The value has to be percent decoded: state
     * values and authorization codes are Base64 URL strings that can carry '=' padding, and handing the
     * still encoded form back to the server would not match what it stored.
     */
    private static String queryParam(String url, String name) {
        var params = UriComponentsBuilder.fromUriString(url).build().getQueryParams();
        assertThat(params).as("no query string on " + url).isNotEmpty();
        String raw = params.getFirst(name);
        return raw == null ? null : URLDecoder.decode(raw, StandardCharsets.UTF_8);
    }

    private static String basicAuth(String clientId, String secret) {
        return "Basic " + Base64.getEncoder()
                .encodeToString((clientId + ":" + secret).getBytes(StandardCharsets.UTF_8));
    }

    private static String s256(String verifier) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(verifier.getBytes(StandardCharsets.US_ASCII));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> decodeJwtPayload(String jwt) throws Exception {
        String payload = new String(Base64.getUrlDecoder().decode(jwt.split("\\.")[1]), StandardCharsets.UTF_8);
        return objectMapper.readValue(payload, Map.class);
    }
}
