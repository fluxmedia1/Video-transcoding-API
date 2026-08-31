package com.streaming.app.model;

/**
 * Subscription tiers. Limits are enforced server-side at upload-URL time
 * (see VideoService.assertWithinQuota) — the frontend only mirrors them for display.
 */
public enum Plan {

    FREE(10, 500L * 1024 * 1024, 2L * 1024 * 1024 * 1024, "Free"),
    CREATOR(100, 2L * 1024 * 1024 * 1024, 50L * 1024 * 1024 * 1024, "Creator"),
    SCALE(1000, 10L * 1024 * 1024 * 1024, 500L * 1024 * 1024 * 1024, "Scale");

    private final int monthlyVideoLimit;
    private final long maxFileSizeBytes;
    private final long storageLimitBytes;
    private final String displayName;

    Plan(int monthlyVideoLimit, long maxFileSizeBytes, long storageLimitBytes, String displayName) {
        this.monthlyVideoLimit = monthlyVideoLimit;
        this.maxFileSizeBytes = maxFileSizeBytes;
        this.storageLimitBytes = storageLimitBytes;
        this.displayName = displayName;
    }

    public int getMonthlyVideoLimit() {
        return monthlyVideoLimit;
    }

    public long getMaxFileSizeBytes() {
        return maxFileSizeBytes;
    }

    public long getStorageLimitBytes() {
        return storageLimitBytes;
    }

    public String getDisplayName() {
        return displayName;
    }
}
