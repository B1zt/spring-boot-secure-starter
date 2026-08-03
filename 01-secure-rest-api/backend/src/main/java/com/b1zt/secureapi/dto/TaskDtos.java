package com.b1zt.secureapi.dto;

import com.b1zt.secureapi.domain.Task;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class TaskDtos {

    private TaskDtos() {
    }

    public record CreateTaskRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 2000) String description) {
    }

    public record UpdateTaskRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 2000) String description,
            @NotNull Task.Status status) {
    }

    public record TaskResponse(
            Long id,
            String title,
            String description,
            Task.Status status,
            String ownerEmail,
            Instant createdAt,
            Instant updatedAt) {

        public static TaskResponse from(Task task) {
            return new TaskResponse(task.getId(), task.getTitle(), task.getDescription(), task.getStatus(),
                    task.getOwnerEmail(), task.getCreatedAt(), task.getUpdatedAt());
        }
    }
}
