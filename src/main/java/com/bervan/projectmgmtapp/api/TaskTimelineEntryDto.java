package com.bervan.projectmgmtapp.api;

import com.bervan.projectmgmtapp.model.TaskTimelineEntry;

import java.time.LocalDateTime;
import java.util.UUID;

public record TaskTimelineEntryDto(
        UUID id,
        String type,
        String body,
        String previousStatus,
        String newStatus,
        String authorName,
        LocalDateTime createdAt
) {
    public static TaskTimelineEntryDto from(TaskTimelineEntry entry) {
        return new TaskTimelineEntryDto(
                entry.getId(), entry.getType(), entry.getBody(), entry.getPreviousStatus(),
                entry.getNewStatus(), entry.getAuthor().getUsername(), entry.getCreatedAt());
    }
}
