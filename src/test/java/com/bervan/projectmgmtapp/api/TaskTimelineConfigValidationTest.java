package com.bervan.projectmgmtapp.api;

import com.bervan.common.config.EntityConfigValidator;
import com.bervan.common.config.ViewAutoConfigLoader;
import com.bervan.common.controller.ValidationErrorResponse;
import com.bervan.common.mapper.BervanDTOMapper;
import com.bervan.projectmgmtapp.repo.TaskRelationRepository;
import com.bervan.projectmgmtapp.service.TaskService;
import com.bervan.projectmgmtapp.service.TaskTimelineService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TaskTimelineConfigValidationTest {
    @Test
    void taskConfigurationIncludesTestingStatus() throws Exception {
        EntityConfigValidator validator = new EntityConfigValidator(
                new ViewAutoConfigLoader(List.of()).viewAutoConfig());

        assertTrue(validator.getEntityConfig("Task").get("status").getStrValues().contains("Testing"));
    }

    @Test
    void validatesDiscussionRequestsAgainstSharedYamlConfiguration() throws Exception {
        EntityConfigValidator validator = new EntityConfigValidator(
                new ViewAutoConfigLoader(List.of()).viewAutoConfig());
        TaskTimelineService timelineService = mock(TaskTimelineService.class);
        TaskRestController controller = new TaskRestController(
                mock(TaskService.class), mock(BervanDTOMapper.class), validator,
                mock(TaskRelationRepository.class), timelineService);

        var commentResult = controller.addComment(UUID.randomUUID(),
                new TaskCommentRequest("x".repeat(5001), UUID.randomUUID()));
        var statusResult = controller.changeStatus(UUID.randomUUID(),
                new TaskStatusChangeRequest("Review", "x".repeat(2001), UUID.randomUUID()));

        assertEquals(HttpStatus.BAD_REQUEST, commentResult.getStatusCode());
        assertTrue(((ValidationErrorResponse) commentResult.getBody()).getErrors().stream()
                .anyMatch(error -> error.field().equals("body")));
        assertEquals(HttpStatus.BAD_REQUEST, statusResult.getStatusCode());
        assertEquals(2, ((ValidationErrorResponse) statusResult.getBody()).getErrors().size());
        verifyNoInteractions(timelineService);
    }
}
