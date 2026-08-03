package com.b1zt.secureapi.controller;

import com.b1zt.secureapi.dto.TaskDtos.CreateTaskRequest;
import com.b1zt.secureapi.dto.TaskDtos.TaskResponse;
import com.b1zt.secureapi.dto.TaskDtos.UpdateTaskRequest;
import com.b1zt.secureapi.service.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tasks")
@Tag(name = "Tasks", description = "Per user task list, protected by role based access control")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @GetMapping
    @Operation(summary = "List the caller's own tasks")
    public Page<TaskResponse> list(@AuthenticationPrincipal String email,
                                   @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return taskService.listOwn(email, pageable);
    }

    @GetMapping("/all")
    @PreAuthorize("hasAnyRole('MANAGER', 'ADMIN')")
    @Operation(summary = "List every task; requires MANAGER or ADMIN")
    public Page<TaskResponse> listAll(@PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return taskService.listAll(pageable);
    }

    @PostMapping
    @Operation(summary = "Create a task owned by the caller")
    public ResponseEntity<TaskResponse> create(@AuthenticationPrincipal String email,
                                              @Valid @RequestBody CreateTaskRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(taskService.create(email, request));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Fetch one task the caller owns")
    public TaskResponse get(@PathVariable Long id, Authentication authentication) {
        return taskService.get(id, authentication.getName(), isPrivileged(authentication));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace one task the caller owns")
    public TaskResponse update(@PathVariable Long id,
                               Authentication authentication,
                               @Valid @RequestBody UpdateTaskRequest request) {
        return taskService.update(id, authentication.getName(), isPrivileged(authentication), request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete one task the caller owns")
    public ResponseEntity<Void> delete(@PathVariable Long id, Authentication authentication) {
        taskService.delete(id, authentication.getName(), isPrivileged(authentication));
        return ResponseEntity.noContent().build();
    }

    /** Managers and admins may act on tasks they do not own. */
    private boolean isPrivileged(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(a -> a.equals("ROLE_ADMIN") || a.equals("ROLE_MANAGER"));
    }
}
