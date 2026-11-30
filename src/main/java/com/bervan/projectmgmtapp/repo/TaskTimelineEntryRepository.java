package com.bervan.projectmgmtapp.repo;

import com.bervan.history.model.BaseRepository;
import com.bervan.projectmgmtapp.model.TaskTimelineEntry;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaskTimelineEntryRepository extends BaseRepository<TaskTimelineEntry, UUID> {
    Optional<TaskTimelineEntry> findByTask_IdAndAuthor_IdAndIdempotencyKey(UUID taskId, UUID authorId, UUID idempotencyKey);

    List<TaskTimelineEntry> findByTask_IdOrderByCreatedAtAscIdAsc(UUID taskId);
}
