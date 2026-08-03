package com.b1zt.secureapi.service;

import com.b1zt.secureapi.domain.Task;
import com.b1zt.secureapi.dto.TaskDtos.CreateTaskRequest;
import com.b1zt.secureapi.dto.TaskDtos.TaskResponse;
import com.b1zt.secureapi.dto.TaskDtos.UpdateTaskRequest;
import com.b1zt.secureapi.exception.ApiExceptions.NotFoundException;
import com.b1zt.secureapi.repository.TaskRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskService {

    private final TaskRepository tasks;

    public TaskService(TaskRepository tasks) {
        this.tasks = tasks;
    }

    @Transactional(readOnly = true)
    public Page<TaskResponse> listOwn(String ownerEmail, Pageable pageable) {
        return tasks.findByOwnerEmailIgnoreCase(ownerEmail, pageable).map(TaskResponse::from);
    }

    @Transactional(readOnly = true)
    public Page<TaskResponse> listAll(Pageable pageable) {
        return tasks.findAll(pageable).map(TaskResponse::from);
    }

    @Transactional
    public TaskResponse create(String ownerEmail, CreateTaskRequest request) {
        Task task = new Task(request.title(), request.description(), ownerEmail);
        return TaskResponse.from(tasks.save(task));
    }

    @Transactional(readOnly = true)
    public TaskResponse get(Long id, String requesterEmail, boolean isPrivileged) {
        return TaskResponse.from(loadOwned(id, requesterEmail, isPrivileged));
    }

    @Transactional
    public TaskResponse update(Long id, String requesterEmail, boolean isPrivileged, UpdateTaskRequest request) {
        Task task = loadOwned(id, requesterEmail, isPrivileged);
        task.setTitle(request.title());
        task.setDescription(request.description());
        task.setStatus(request.status());
        task.touch();
        return TaskResponse.from(task);
    }

    @Transactional
    public void delete(Long id, String requesterEmail, boolean isPrivileged) {
        tasks.delete(loadOwned(id, requesterEmail, isPrivileged));
    }

    /**
     * Loads a task the caller is allowed to see. A task owned by someone else reports as not found
     * rather than forbidden, so ids belonging to other users are not confirmed to exist.
     */
    private Task loadOwned(Long id, String requesterEmail, boolean isPrivileged) {
        Task task = tasks.findById(id).orElseThrow(() -> new NotFoundException("Task " + id + " was not found"));
        if (!isPrivileged && !task.getOwnerEmail().equalsIgnoreCase(requesterEmail)) {
            throw new NotFoundException("Task " + id + " was not found");
        }
        return task;
    }
}
