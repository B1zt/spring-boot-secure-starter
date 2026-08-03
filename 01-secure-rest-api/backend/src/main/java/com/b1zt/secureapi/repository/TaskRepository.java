package com.b1zt.secureapi.repository;

import com.b1zt.secureapi.domain.Task;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskRepository extends JpaRepository<Task, Long> {

    Page<Task> findByOwnerEmailIgnoreCase(String ownerEmail, Pageable pageable);
}
