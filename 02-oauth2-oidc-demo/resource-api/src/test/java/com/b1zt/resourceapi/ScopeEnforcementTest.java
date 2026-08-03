package com.b1zt.resourceapi;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The point of these tests is that the scopes on the token, which come from what the user ticked on
 * the consent screen, decide what the caller can do.
 *
 * <p>Note that the {@code jwt()} post processor derives authorities itself rather than running the
 * application's {@link ResourceServerConfig#jwtAuthenticationConverter()}, so the role authorities are
 * passed in explicitly here. The claim to authority mapping is covered by
 * {@link JwtAuthenticationConverterTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ScopeEnforcementTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void anonymousCallerIsRejected() throws Exception {
        mockMvc.perform(get("/api/messages")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/profile")).andExpect(status().isUnauthorized());
    }

    @Test
    void readScopeCanListButNotPost() throws Exception {
        var token = jwt().jwt(builder -> builder.subject("alice").claim("scope", "openid messages.read"));

        mockMvc.perform(get("/api/messages").with(token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].text").isNotEmpty());

        mockMvc.perform(post("/api/messages").with(token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"should not be allowed\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void writeScopeCanPost() throws Exception {
        var token = jwt().jwt(builder -> builder.subject("alice")
                .claim("scope", "openid messages.read messages.write"));

        mockMvc.perform(post("/api/messages").with(token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"hello from a scoped token\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.text").value("hello from a scoped token"))
                .andExpect(jsonPath("$.author").value("alice"));
    }

    @Test
    void deleteNeedsBothTheWriteScopeAndTheAdminRole() throws Exception {
        var writerWithoutAdmin = jwt()
                .jwt(builder -> builder.subject("alice").claim("scope", "messages.read messages.write"))
                .authorities(new SimpleGrantedAuthority("SCOPE_messages.read"),
                        new SimpleGrantedAuthority("SCOPE_messages.write"),
                        new SimpleGrantedAuthority("ROLE_USER"));

        mockMvc.perform(delete("/api/messages/1").with(writerWithoutAdmin))
                .andExpect(status().isForbidden());

        var adminWithoutWriteScope = jwt()
                .jwt(builder -> builder.subject("bob").claim("scope", "messages.read"))
                .authorities(new SimpleGrantedAuthority("SCOPE_messages.read"),
                        new SimpleGrantedAuthority("ROLE_ADMIN"));

        mockMvc.perform(delete("/api/messages/1").with(adminWithoutWriteScope))
                .andExpect(status().isForbidden());

        var admin = jwt()
                .jwt(builder -> builder.subject("bob").claim("scope", "messages.read messages.write"))
                .authorities(new SimpleGrantedAuthority("SCOPE_messages.read"),
                        new SimpleGrantedAuthority("SCOPE_messages.write"),
                        new SimpleGrantedAuthority("ROLE_ADMIN"));

        mockMvc.perform(delete("/api/messages/1").with(admin))
                .andExpect(status().isNoContent());
    }

    @Test
    void profileReportsTheScopesAndRolesTakenFromTheToken() throws Exception {
        var token = jwt()
                .jwt(builder -> builder.subject("bob").claim("scope", "openid profile messages.read"))
                .authorities(new SimpleGrantedAuthority("SCOPE_openid"),
                        new SimpleGrantedAuthority("SCOPE_profile"),
                        new SimpleGrantedAuthority("SCOPE_messages.read"),
                        new SimpleGrantedAuthority("ROLE_USER"),
                        new SimpleGrantedAuthority("ROLE_ADMIN"));

        mockMvc.perform(get("/api/profile").with(token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("bob"))
                .andExpect(jsonPath("$.scopes").value(org.hamcrest.Matchers.containsInAnyOrder(
                        "openid", "profile", "messages.read")))
                .andExpect(jsonPath("$.roles").value(org.hamcrest.Matchers.containsInAnyOrder(
                        "USER", "ADMIN")));
    }

    @Test
    void validationRejectsAnEmptyMessage() throws Exception {
        var token = jwt().jwt(builder -> builder.subject("alice")
                .claim("scope", "messages.read messages.write"));

        mockMvc.perform(post("/api/messages").with(token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"  \"}"))
                .andExpect(status().isBadRequest());
    }
}
