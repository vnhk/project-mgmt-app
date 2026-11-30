package com.bervan.projectmgmtapp.api;

import com.bervan.common.config.EntityConfigValidator;
import com.bervan.common.controller.BaseOwnedController;
import com.bervan.common.controller.ImportResult;
import com.bervan.common.controller.ValidationErrorResponse;
import com.bervan.common.mapper.BervanDTOMapper;
import com.bervan.common.search.SearchRequest;
import com.bervan.common.search.model.SearchOperation;
import com.bervan.projectmgmtapp.model.Task;
import com.bervan.projectmgmtapp.model.TaskRelation;
import com.bervan.projectmgmtapp.model.TaskRelationshipType;
import com.bervan.projectmgmtapp.repo.TaskRelationRepository;
import com.bervan.projectmgmtapp.service.TaskService;
import com.bervan.projectmgmtapp.service.TaskTimelineService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/project-management/tasks")
public class TaskRestController extends BaseOwnedController {

    private final TaskService taskService;
    private final TaskRelationRepository taskRelationRepository;
    private final TaskTimelineService taskTimelineService;

    protected TaskRestController(TaskService taskService, BervanDTOMapper mapper,
                                 EntityConfigValidator validator,
                                 TaskRelationRepository taskRelationRepository,
                                 TaskTimelineService taskTimelineService) {
        super(taskService, mapper, validator, "Task");
        this.taskService = taskService;
        this.taskRelationRepository = taskRelationRepository;
        this.taskTimelineService = taskTimelineService;
    }

    @GetMapping
    public ResponseEntity<Page<TaskDto>> list(
            @RequestParam MultiValueMap<String, String> allParams,
            @RequestParam(required = false) UUID projectId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "number") String sort,
            @RequestParam(defaultValue = "asc") String direction) {
        SearchRequest baseRequest = new SearchRequest();
        if (projectId != null) {
            baseRequest.addCriterion("PROJECT", com.bervan.projectmgmtapp.model.Task.class,
                    "project.id", SearchOperation.EQUALS_OPERATION, projectId);
        }
        return super.search(baseRequest, allParams, page, size, TaskDto.class, com.bervan.projectmgmtapp.model.Task.class);
    }

    @GetMapping("/{id}")
    public ResponseEntity<TaskDetailDto> getById(@PathVariable UUID id) {

        return super.getById(id, TaskDetailDto.class);
    }

    @GetMapping("/{id}/comments")
    public ResponseEntity<List<TaskTimelineEntryDto>> listComments(@PathVariable UUID id) {
        return ResponseEntity.ok(taskTimelineService.list(id));
    }

    @PostMapping("/{id}/comments")
    public ResponseEntity<?> addComment(
            @PathVariable UUID id,
            @Valid @RequestBody TaskCommentRequest request
    ) {
        List<EntityConfigValidator.FieldError> errors = validator.validate(
                "TaskCommentRequest", Map.of("body", request.body()));
        if (!errors.isEmpty()) return ResponseEntity.badRequest().body(new ValidationErrorResponse(errors));
        return ResponseEntity.ok(taskTimelineService.addComment(id, request.body(), request.idempotencyKey()));
    }

    @PostMapping("/{id}/status")
    public ResponseEntity<?> changeStatus(
            @PathVariable UUID id,
            @Valid @RequestBody TaskStatusChangeRequest request
    ) {
        List<EntityConfigValidator.FieldError> errors = validator.validate("Task", Map.of("status", request.status()));
        var statusConfig = validator.getEntityConfig("Task").get("status");
        if (statusConfig.getStrValues() != null && !statusConfig.getStrValues().contains(request.status())) {
            errors.add(new EntityConfigValidator.FieldError("status",
                    statusConfig.getDisplayName() + " must be one of: " + String.join(", ", statusConfig.getStrValues())));
        }
        Map<String, Object> statusFields = new HashMap<>();
        statusFields.put("reason", request.reason());
        errors.addAll(validator.validate("TaskStatusChangeRequest", statusFields));
        if (!errors.isEmpty()) return ResponseEntity.badRequest().body(new ValidationErrorResponse(errors));
        return ResponseEntity.ok(taskTimelineService.changeStatus(
                id, request.status(), request.reason(), request.idempotencyKey()));
    }

    @GetMapping("/search")
    public ResponseEntity<List<TaskSearchResultDto>> search(
            @RequestParam UUID projectId,
            @RequestParam(defaultValue = "") String q
    ) {
        List<Task> tasks = taskService.searchByProject(projectId, q);
        List<TaskSearchResultDto> results = tasks.stream()
                .map(t -> new TaskSearchResultDto(t.getId(), t.getNumber(), t.getName(), t.getStatus(), t.getType()))
                .collect(Collectors.toList());
        return ResponseEntity.ok(results);
    }

    @PostMapping
    public ResponseEntity<?> create(@RequestBody TaskCreateRequest req) {
        if (req.getProjectId() == null) {
            return ResponseEntity.badRequest().build();
        }
        return super.create(req, TaskDetailDto.class);
    }

    @PatchMapping("/{id}")
    public ResponseEntity<?> patchUpdate(@PathVariable UUID id, @RequestBody TaskDto req) {
        Optional<Task> existing = taskService.loadById(id);
        if (existing.isEmpty()) return ResponseEntity.notFound().build();

        if (req.getStatus() != null && !java.util.Objects.equals(existing.get().getStatus(), req.getStatus())) {
            return ResponseEntity.badRequest().body("Use the status endpoint to record a status change.");
        }

        req.setId(id);
        return super.patchUpdate(req);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        return super.delete(id);
    }

    @PostMapping("/{id}/relations")
    public ResponseEntity<TaskRelationDto> addRelation(
            @PathVariable UUID id,
            @RequestBody AddRelationRequest req
    ) {
        Optional<Task> parentOpt = taskService.loadById(req.parentTaskId());
        Optional<Task> childOpt = taskService.loadById(req.childTaskId());
        if (parentOpt.isEmpty() || childOpt.isEmpty()) return ResponseEntity.notFound().build();

        Task parent = parentOpt.get();
        Task child = childOpt.get();

        TaskRelation relation = new TaskRelation();
        relation.setId(UUID.randomUUID());
        relation.setParent(parent);
        relation.setChild(child);
        relation.setType(TaskRelationshipType.valueOf(req.type()));

        parent.getParentRelationships().add(relation);
        taskService.save(parent);

        boolean isParent = parent.getId().equals(id);
        Task related = isParent ? child : parent;
        TaskRelationDto dto = new TaskRelationDto(
                relation.getId(),
                isParent ? "PARENT" : "CHILD",
                relation.getType(),
                isParent ? relation.getType().getDisplayName() : relation.getType().getInverseDisplayName(),
                related.getId(), related.getNumber(), related.getName(), related.getStatus(), related.getType(), null, null
        );
        return ResponseEntity.ok(dto);
    }

    @DeleteMapping("/{taskId}/relations/{relationId}")
    public ResponseEntity<Void> deleteRelation(
            @PathVariable UUID taskId,
            @PathVariable UUID relationId
    ) {
        Optional<TaskRelation> relOpt = taskRelationRepository.findById(relationId);
        if (relOpt.isEmpty()) return ResponseEntity.notFound().build();

        TaskRelation rel = relOpt.get();
        rel.setDeleted(true);
        taskRelationRepository.save(rel);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam MultiValueMap<String, String> allParams) {
        return super.exportAll(allParams, TaskDto.class, "tasks", Task.class);
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportResult> importData(@RequestParam("file") MultipartFile file) {
        return super.importAll(file, TaskDto.class);
    }
}
