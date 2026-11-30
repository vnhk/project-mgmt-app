package com.bervan.projectmgmtapp.service;

import com.bervan.common.service.AuthService;
import com.bervan.common.user.User;
import com.bervan.projectmgmtapp.api.TaskTimelineEntryDto;
import com.bervan.projectmgmtapp.model.Task;
import com.bervan.projectmgmtapp.model.TaskTimelineEntry;
import com.bervan.projectmgmtapp.repo.TaskRepository;
import com.bervan.projectmgmtapp.repo.TaskTimelineEntryRepository;
import jakarta.transaction.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class TaskTimelineService {
    private final TaskService taskService;
    private final TaskRepository taskRepository;
    private final TaskTimelineEntryRepository timelineRepository;

    public TaskTimelineService(TaskService taskService, TaskRepository taskRepository,
                               TaskTimelineEntryRepository timelineRepository) {
        this.taskService = taskService;
        this.taskRepository = taskRepository;
        this.timelineRepository = timelineRepository;
    }

    @Transactional
    public TaskTimelineEntryDto addComment(UUID taskId, String body, UUID idempotencyKey) {
        User actor = currentUser();
        Task task = getAccessibleTaskForUpdate(taskId);
        String normalizedBody = body.trim();
        TaskTimelineEntry previous = findByKey(taskId, actor.getId(), idempotencyKey);
        if (previous != null) {
            requireSameRequest(previous, TaskTimelineEntry.COMMENT, normalizedBody, null);
            return TaskTimelineEntryDto.from(previous);
        }

        TaskTimelineEntry entry = newEntry(task, actor, TaskTimelineEntry.COMMENT, normalizedBody, null, null, idempotencyKey);
        return TaskTimelineEntryDto.from(timelineRepository.save(entry));
    }

    @Transactional
    public TaskTimelineEntryDto changeStatus(UUID taskId, String status, String reason, UUID idempotencyKey) {
        User actor = currentUser();
        Task task = getAccessibleTaskForUpdate(taskId);
        String normalizedReason = reason == null || reason.isBlank() ? null : reason.trim();
        TaskTimelineEntry previous = findByKey(taskId, actor.getId(), idempotencyKey);
        if (previous != null) {
            requireSameRequest(previous, TaskTimelineEntry.STATUS_CHANGE, normalizedReason, status);
            return TaskTimelineEntryDto.from(previous);
        }

        String previousStatus = task.getStatus();
        task.setStatus(status);
        task.setModificationDate(LocalDateTime.now());
        taskService.save(task);
        TaskTimelineEntry entry = newEntry(task, actor, TaskTimelineEntry.STATUS_CHANGE,
                normalizedReason, previousStatus, status, idempotencyKey);
        return TaskTimelineEntryDto.from(timelineRepository.save(entry));
    }

    @Transactional
    public List<TaskTimelineEntryDto> list(UUID taskId) {
        requireAccessibleTask(taskId);
        return timelineRepository.findByTask_IdOrderByCreatedAtAscIdAsc(taskId).stream()
                .map(TaskTimelineEntryDto::from)
                .toList();
    }

    private Task getAccessibleTaskForUpdate(UUID taskId) {
        requireAccessibleTask(taskId);
        return taskRepository.findByIdForUpdate(taskId)
                .orElseThrow(() -> inaccessibleTask());
    }

    private void requireAccessibleTask(UUID taskId) {
        if (taskService.loadById(taskId).isEmpty()) throw inaccessibleTask();
    }

    private User currentUser() {
        return AuthService.getLoggedUser().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required"));
    }

    private TaskTimelineEntry findByKey(UUID taskId, UUID actorId, UUID idempotencyKey) {
        return timelineRepository.findByTask_IdAndAuthor_IdAndIdempotencyKey(taskId, actorId, idempotencyKey)
                .orElse(null);
    }

    private TaskTimelineEntry newEntry(Task task, User actor, String type, String body,
                                       String previousStatus, String newStatus, UUID idempotencyKey) {
        TaskTimelineEntry entry = new TaskTimelineEntry();
        entry.setId(UUID.randomUUID());
        entry.setTask(task);
        entry.setAuthor(actor);
        entry.setType(type);
        entry.setBody(body);
        entry.setPreviousStatus(previousStatus);
        entry.setNewStatus(newStatus);
        entry.setCreatedAt(LocalDateTime.now());
        entry.setIdempotencyKey(idempotencyKey);
        return entry;
    }

    private void requireSameRequest(TaskTimelineEntry previous, String type, String body, String newStatus) {
        if (!Objects.equals(previous.getType(), type)
                || !Objects.equals(previous.getBody(), body)
                || (TaskTimelineEntry.STATUS_CHANGE.equals(type)
                    && !Objects.equals(previous.getNewStatus(), newStatus))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Idempotency key was already used for a different request");
        }
    }

    private ResponseStatusException inaccessibleTask() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found");
    }
}
