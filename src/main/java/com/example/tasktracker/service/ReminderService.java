package com.example.tasktracker.service;

import com.example.tasktracker.dto.ReminderResponse;
import com.example.tasktracker.repository.ReminderRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReminderService {

    private final ReminderRepository reminderRepository;

    public ReminderService(ReminderRepository reminderRepository) {
        this.reminderRepository = reminderRepository;
    }

    @Transactional(readOnly = true)
    public Page<ReminderResponse> findMyReminders(
            String username,
            int page,
            int size
    ) {
        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Direction.DESC, "createdAt")
        );

        return reminderRepository
                .findByOwner_Username(username, pageable)
                .map(ReminderResponse::new);
    }
}