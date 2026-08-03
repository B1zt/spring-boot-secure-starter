package com.b1zt.secureapi.controller;

import com.b1zt.secureapi.domain.Role;
import com.b1zt.secureapi.dto.AuthDtos.UserResponse;
import com.b1zt.secureapi.exception.ApiExceptions.NotFoundException;
import com.b1zt.secureapi.repository.UserAccountRepository;
import com.b1zt.secureapi.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Administration", description = "User and role management; ADMIN only")
public class AdminController {

    private final UserAccountRepository users;

    public AdminController(UserAccountRepository users) {
        this.users = users;
    }

    @GetMapping("/users")
    @Operation(summary = "List every account")
    @Transactional(readOnly = true)
    public List<UserResponse> listUsers() {
        return users.findAll().stream().map(AuthService::toUserResponse).toList();
    }

    @PutMapping("/users/{id}/roles")
    @Operation(summary = "Replace the roles assigned to an account")
    @Transactional
    public UserResponse setRoles(@PathVariable Long id, @RequestBody Set<Role> roles) {
        var user = users.findById(id).orElseThrow(() -> new NotFoundException("User " + id + " was not found"));
        user.setRoles(roles.isEmpty() ? EnumSet.of(Role.USER) : EnumSet.copyOf(roles));
        return AuthService.toUserResponse(user);
    }

    @PutMapping("/users/{id}/enabled")
    @Operation(summary = "Enable or disable an account")
    @Transactional
    public UserResponse setEnabled(@PathVariable Long id, @RequestBody boolean enabled) {
        var user = users.findById(id).orElseThrow(() -> new NotFoundException("User " + id + " was not found"));
        user.setEnabled(enabled);
        return AuthService.toUserResponse(user);
    }

    @GetMapping("/stats")
    @Operation(summary = "Return a role breakdown across all accounts")
    @Transactional(readOnly = true)
    public java.util.Map<String, Long> stats() {
        return users.findAll().stream()
                .flatMap(u -> u.getRoles().stream())
                .collect(Collectors.groupingBy(Role::name, Collectors.counting()));
    }
}
