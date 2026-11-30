package com.bervan.projectmgmtapp.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record TaskStatusChangeRequest(
        @NotBlank @Size(max = 20) String status,
        @Size(max = 2000) String reason,
        @NotNull UUID idempotencyKey
) {
}
