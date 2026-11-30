package com.bervan.projectmgmtapp.api;

import com.bervan.common.config.EntityConfigValidator;
import com.bervan.common.mapper.BervanDTOMapper;
import com.bervan.projectmgmtapp.model.Project;
import com.bervan.projectmgmtapp.model.Task;
import com.bervan.projectmgmtapp.service.ProjectService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProjectStatsTest {
    @Test
    void countsTestingAndCanceledTasksAndExcludesDeletedTasks() {
        UUID projectId = UUID.randomUUID();
        Project project = new Project();
        project.setTasks(List.of("Open", "In Progress", "Testing", "Done", "Canceled").stream()
                .map(status -> task(status, false))
                .collect(java.util.stream.Collectors.toSet()));
        project.getTasks().add(task("Testing", true));

        ProjectService service = mock(ProjectService.class);
        when(service.loadById(projectId)).thenReturn(Optional.of(project));
        ProjectRestController controller = new ProjectRestController(
                service, mock(BervanDTOMapper.class), mock(EntityConfigValidator.class));

        var response = controller.getStats(projectId);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        ProjectRestController.ProjectStatsDto stats = response.getBody();
        assertEquals(5, stats.total());
        assertEquals(1, stats.testing());
        assertEquals(1, stats.canceled());
    }

    private Task task(String status, boolean deleted) {
        Task task = new Task();
        task.setStatus(status);
        task.setDeleted(deleted);
        return task;
    }
}
