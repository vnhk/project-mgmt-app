package com.bervan.projectmgmtapp.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record TaskCommentRequest(
        @NotBlank @Size(max = 5000) String body,
        @NotNull UUID idempotencyKey
) {
}
