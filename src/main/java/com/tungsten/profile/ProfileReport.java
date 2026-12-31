package com.tungsten.profile;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Metadata and statistics for a completed capture that is ready to write. */
public final class ProfileReport {
    public final String label;
    public final long startedEpochMillis;
    public final long endedEpochMillis;
    public final ProfileStats stats;
    public final Map<String, Object> context;
    public final Map<String, Object> config;

    public ProfileReport(
            String label,
            long startedEpochMillis,
            long endedEpochMillis,
            ProfileStats stats,
            Map<String, Object> context,
            Map<String, Object> config) {
        this.label = label == null ? "" : label;
        this.startedEpochMillis = startedEpochMillis;
        this.endedEpochMillis = Math.max(startedEpochMillis, endedEpochMillis);
        this.stats = stats;
        this.context = immutableCopy(context);
        this.config = immutableCopy(config);
    }

    private static Map<String, Object> immutableCopy(Map<String, Object> input) {
        if (input == null || input.isEmpty()) {
            return Collections.emptyMap();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(input));
    }
}
