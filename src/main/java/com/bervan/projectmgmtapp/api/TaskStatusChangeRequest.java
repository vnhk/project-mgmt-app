package com.bervan.projectmgmtapp.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record TaskStatusChangeRequest(
        @NotBlank String status,
        String reason,
        @NotNull UUID idempotencyKey
) {
}
