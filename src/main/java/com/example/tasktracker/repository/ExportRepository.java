package com.example.tasktracker.repository;

import com.example.tasktracker.export.Export;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ExportRepository extends JpaRepository<Export, Long> {

    Optional<Export> findByIdAndOwner_Username(
            Long id,
            String username
    );
}