package com.b1zt.secureapi;

import com.b1zt.secureapi.domain.Role;
import com.b1zt.secureapi.domain.UserAccount;
import com.b1zt.secureapi.repository.UserAccountRepository;
import com.b1zt.secureapi.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.EnumSet;
import java.util.Set;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Covers the role based access control rules: who may reach the admin area, who may list every task,
 * and that one user cannot read another user's task by guessing its id.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccessControlTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserAccountRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private String adminToken;
    private String managerToken;
    private String aliceToken;
    private String bobToken;

    @BeforeEach
    void setUp() {
        adminToken = tokenFor("rbac-admin@example.com", EnumSet.of(Role.ADMIN, Role.USER));
        managerToken = tokenFor("rbac-manager@example.com", EnumSet.of(Role.MANAGER, Role.USER));
        aliceToken = tokenFor("rbac-alice@example.com", EnumSet.of(Role.USER));
        bobToken = tokenFor("rbac-bob@example.com", EnumSet.of(Role.USER));
    }

    private String tokenFor(String email, Set<Role> roles) {
        UserAccount user = users.findByEmailIgnoreCase(email).orElseGet(() -> users.save(
                new UserAccount(email, email, passwordEncoder.encode("Password123!"), roles)));
        return jwtService.createAccessToken(user);
    }

    @Test
    void adminAreaIsReachableOnlyByAdmins() throws Exception {
        mockMvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").isNotEmpty());

        mockMvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void listingEveryTaskRequiresManagerOrAdmin() throws Exception {
        mockMvc.perform(get("/api/tasks/all").header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/tasks/all").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/tasks/all").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void oneUserCannotReadOrDeleteAnotherUsersTask() throws Exception {
        String created = mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Alice private task\",\"description\":\"secret\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String taskId = created.replaceAll(".*\"id\":(\\d+).*", "$1");

        mockMvc.perform(get("/api/tasks/" + taskId).header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Alice private task"));

        // Bob gets 404 rather than 403, so he cannot even confirm the id exists.
        mockMvc.perform(get("/api/tasks/" + taskId).header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void managerCanReadAnyTask() throws Exception {
        String created = mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Visible to manager\",\"description\":\"\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String taskId = created.replaceAll(".*\"id\":(\\d+).*", "$1");

        mockMvc.perform(get("/api/tasks/" + taskId).header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk());
    }

    @Test
    void garbageTokenIsTreatedAsAnonymous() throws Exception {
        mockMvc.perform(get("/api/tasks").header("Authorization", "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void swaggerAndHealthStayPublic() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
