package com.bervan.projectmgmtapp.service;

import com.bervan.common.user.User;
import com.bervan.projectmgmtapp.api.TaskTimelineEntryDto;
import com.bervan.projectmgmtapp.model.Task;
import com.bervan.projectmgmtapp.model.TaskTimelineEntry;
import com.bervan.projectmgmtapp.repo.TaskRepository;
import com.bervan.projectmgmtapp.repo.TaskTimelineEntryRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TaskTimelineServiceTest {
    private final UUID taskId = UUID.randomUUID();
    private final UUID idempotencyKey = UUID.randomUUID();
    private Task task;
    private User actor;
    private TaskService taskService;
    private TaskRepository taskRepository;
    private TaskTimelineEntryRepository timelineRepository;
    private TaskTimelineService timelineService;

    @BeforeEach
    void setUp() {
        task = new Task();
        task.setId(taskId);
        task.setStatus("In Progress");
        actor = new User();
        actor.setId(UUID.randomUUID());
        actor.setUsername("reviewer");
        actor.setRole("ROLE_USER");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(actor, null, actor.getAuthorities()));

        taskService = mock(TaskService.class);
        taskRepository = mock(TaskRepository.class);
        timelineRepository = mock(TaskTimelineEntryRepository.class);
        when(taskService.loadById(taskId)).thenReturn(Optional.of(task));
        when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(task));
        when(timelineRepository.save(any(TaskTimelineEntry.class))).thenAnswer(invocation -> invocation.getArgument(0));
        timelineService = new TaskTimelineService(taskService, taskRepository, timelineRepository);
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void savesCommentWithAuthenticatedAuthorAndReturnsExistingEntryForRetry() {
        AtomicReference<TaskTimelineEntry> saved = new AtomicReference<>();
        when(timelineRepository.findByTask_IdAndAuthor_IdAndIdempotencyKey(taskId, actor.getId(), idempotencyKey))
                .thenAnswer(invocation -> Optional.ofNullable(saved.get()));
        when(timelineRepository.save(any(TaskTimelineEntry.class))).thenAnswer(invocation -> {
            TaskTimelineEntry entry = invocation.getArgument(0);
            saved.set(entry);
            return entry;
        });

        TaskTimelineEntryDto first = timelineService.addComment(taskId, "Reviewed the fix.", idempotencyKey);
        TaskTimelineEntryDto retry = timelineService.addComment(taskId, "Reviewed the fix.", idempotencyKey);

        assertEquals("COMMENT", first.type());
        assertEquals("Reviewed the fix.", first.body());
        assertEquals("reviewer", first.authorName());
        assertNotNull(first.createdAt());
        assertEquals(first.id(), retry.id());
        verify(timelineRepository, times(1)).save(any(TaskTimelineEntry.class));
    }

    @Test
    void statusAndReasonAreSavedAsOneTimelineOperationForCloseAndReopen() {
        UUID closeKey = UUID.randomUUID();
        UUID reopenKey = UUID.randomUUID();
        when(timelineRepository.findByTask_IdAndAuthor_IdAndIdempotencyKey(taskId, actor.getId(), closeKey))
                .thenReturn(Optional.empty());
        when(timelineRepository.findByTask_IdAndAuthor_IdAndIdempotencyKey(taskId, actor.getId(), reopenKey))
                .thenReturn(Optional.empty());

        TaskTimelineEntryDto closed = timelineService.changeStatus(taskId, "Done", "Acceptance passed.", closeKey);
        TaskTimelineEntryDto reopened = timelineService.changeStatus(taskId, "Open", "A regression was found.", reopenKey);

        assertEquals("In Progress", closed.previousStatus());
        assertEquals("Done", closed.newStatus());
        assertEquals("Acceptance passed.", closed.body());
        assertEquals("Done", reopened.previousStatus());
        assertEquals("Open", reopened.newStatus());
        assertEquals("A regression was found.", reopened.body());
        assertEquals("Open", task.getStatus());
        verify(taskService, times(2)).save(task);
        verify(timelineRepository, times(2)).save(any(TaskTimelineEntry.class));
    }

    @Test
    void statusRetryWithTheSameKeyReturnsTheSavedTransitionWithoutApplyingItTwice() {
        AtomicReference<TaskTimelineEntry> saved = new AtomicReference<>();
        when(timelineRepository.findByTask_IdAndAuthor_IdAndIdempotencyKey(taskId, actor.getId(), idempotencyKey))
                .thenAnswer(invocation -> Optional.ofNullable(saved.get()));
        when(timelineRepository.save(any(TaskTimelineEntry.class))).thenAnswer(invocation -> {
            TaskTimelineEntry entry = invocation.getArgument(0);
            saved.set(entry);
            return entry;
        });

        TaskTimelineEntryDto first = timelineService.changeStatus(taskId, "Done", "Verified.", idempotencyKey);
        TaskTimelineEntryDto retry = timelineService.changeStatus(taskId, "Done", "Verified.", idempotencyKey);

        assertEquals(first.id(), retry.id());
        assertEquals("In Progress", retry.previousStatus());
        assertEquals("Done", task.getStatus());
        verify(taskService, times(1)).save(task);
        verify(timelineRepository, times(1)).save(any(TaskTimelineEntry.class));
    }

    @Test
    void deniesTimelineAccessWhenTaskIsNotAccessible() {
        when(taskService.loadById(taskId)).thenReturn(Optional.empty());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> timelineService.list(taskId));
        ResponseStatusException writeError = assertThrows(ResponseStatusException.class,
                () -> timelineService.addComment(taskId, "Not allowed.", idempotencyKey));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, writeError.getStatusCode());
        verifyNoInteractions(timelineRepository);
        verify(taskRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void listsTimelineEntriesInRepositoryChronologicalOrder() {
        TaskTimelineEntry earlier = entry("first", java.time.LocalDateTime.of(2026, 1, 1, 10, 0));
        TaskTimelineEntry later = entry("second", java.time.LocalDateTime.of(2026, 1, 1, 11, 0));
        when(timelineRepository.findByTask_IdOrderByCreatedAtAscIdAsc(taskId)).thenReturn(java.util.List.of(earlier, later));

        var result = timelineService.list(taskId);

        assertEquals(java.util.List.of("first", "second"), result.stream().map(TaskTimelineEntryDto::body).toList());
        assertEquals("reviewer", result.get(0).authorName());
    }

    private TaskTimelineEntry entry(String body, java.time.LocalDateTime createdAt) {
        TaskTimelineEntry entry = new TaskTimelineEntry();
        entry.setId(UUID.randomUUID());
        entry.setTask(task);
        entry.setAuthor(actor);
        entry.setType(TaskTimelineEntry.COMMENT);
        entry.setBody(body);
        entry.setCreatedAt(createdAt);
        entry.setIdempotencyKey(UUID.randomUUID());
        return entry;
    }

}
