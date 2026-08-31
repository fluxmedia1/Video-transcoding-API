package com.streaming.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public final class AccountDtos {

    private AccountDtos() {
    }

    public record UsageResponse(
            String plan,
            String planDisplayName,
            long videosThisMonth,
            int monthlyVideoLimit,
            long storageUsedBytes,
            long storageLimitBytes,
            long maxFileSizeBytes,
            long totalVideos,
            long processedVideos,
            long failedVideos) {
    }

    public record CreateApiKeyRequest(@NotBlank @Size(max = 60) String name) {
    }

    /** plaintextKey is only ever non-null in the creation response. */
    public record ApiKeyResponse(
            Long id,
            String name,
            String prefix,
            boolean revoked,
            LocalDateTime createdAt,
            LocalDateTime lastUsedAt,
            String plaintextKey) {
    }

    public record ChangePlanRequest(@NotBlank String plan) {
    }
}
