package com.bervan.projectmgmtapp.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record TaskCommentRequest(
        @NotBlank String body,
        @NotNull UUID idempotencyKey
) {
}
