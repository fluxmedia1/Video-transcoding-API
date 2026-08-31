package com.streaming.app.dto;

/**
 * Everything a public (unauthenticated) watch/embed page needs. Deliberately
 * excludes owner identity, S3 keys, and internal ids beyond what playback requires.
 */
public record PublicWatchResponse(
        String title,
        Double durationSeconds,
        String sourceResolution,
        String masterUrl,
        String thumbnailUrl,
        long urlExpiresInSeconds) {
}
