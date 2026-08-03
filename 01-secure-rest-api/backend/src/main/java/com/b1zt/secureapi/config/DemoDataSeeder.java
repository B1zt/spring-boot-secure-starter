package com.b1zt.secureapi.config;

import com.b1zt.secureapi.domain.Role;
import com.b1zt.secureapi.domain.Task;
import com.b1zt.secureapi.domain.UserAccount;
import com.b1zt.secureapi.repository.TaskRepository;
import com.b1zt.secureapi.repository.UserAccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.EnumSet;
import java.util.List;

/**
 * Seeds three demo accounts so the API and the UI are usable straight after {@code docker compose up}.
 * Only runs when the user table is empty, and is meant to be switched off outside demos.
 */
@Configuration
@ConditionalOnProperty(name = "app.seed-demo-data", havingValue = "true")
public class DemoDataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    @Bean
    ApplicationRunner seedDemoData(UserAccountRepository users, TaskRepository tasks, PasswordEncoder encoder) {
        return args -> {
            if (users.count() > 0) {
                return;
            }

            String password = encoder.encode("Password123!");
            var admin = new UserAccount("admin@example.com", "Ada Admin", password,
                    EnumSet.of(Role.ADMIN, Role.USER));
            var manager = new UserAccount("manager@example.com", "Marty Manager", password,
                    EnumSet.of(Role.MANAGER, Role.USER));
            var user = new UserAccount("user@example.com", "Uma User", password,
                    EnumSet.of(Role.USER));
            users.saveAll(List.of(admin, manager, user));

            tasks.saveAll(List.of(
                    new Task("Review pull request #42", "Check the refresh token rotation logic", user.getEmail()),
                    new Task("Write API docs", "Document the auth endpoints in OpenAPI", user.getEmail()),
                    new Task("Plan the sprint", "Draft the backlog for next week", manager.getEmail()),
                    new Task("Rotate the signing key", "Quarterly key rotation", admin.getEmail())));

            log.info("Seeded {} demo accounts. Password for all of them: Password123!", users.count());
        };
    }
}
