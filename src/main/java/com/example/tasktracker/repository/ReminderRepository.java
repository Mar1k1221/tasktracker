package com.example.tasktracker.repository;

import com.example.tasktracker.model.Reminder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReminderRepository extends JpaRepository<Reminder, Long> {

    @EntityGraph(attributePaths = {"task"})
    Page<Reminder> findByOwner_Username(
            String username,
            Pageable pageable
    );
}