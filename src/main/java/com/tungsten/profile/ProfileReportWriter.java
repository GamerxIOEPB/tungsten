package com.tungsten.profile;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.tungsten.platform.AtomicFiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Writes a profile directory with atomic summary JSON and per-frame/tick CSV files. */
public final class ProfileReportWriter {
    public static final String SCHEMA = "tungsten-profile";
    public static final int SCHEMA_VERSION = 1;

    private static final DateTimeFormatter DIRECTORY_TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .serializeNulls()
            .create();

    private ProfileReportWriter() {
    }

    public static String sanitizeLabel(String raw) {
        if (raw == null) {
            return "profile";
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return "profile";
        }
        StringBuilder builder = new StringBuilder(Math.min(trimmed.length(), 48));
        for (int i = 0; i < trimmed.length() && builder.length() < 48; i++) {
            char ch = trimmed.charAt(i);
            boolean safe = (ch >= 'a' && ch <= 'z')
                    || (ch >= 'A' && ch <= 'Z')
                    || (ch >= '0' && ch <= '9')
                    || ch == '.' || ch == '_' || ch == '-';
            builder.append(safe ? ch : '_');
        }
        String cleaned = builder.toString();
        return cleaned.isEmpty() ? "profile" : cleaned;
    }

    public static Path write(Path profilesRoot, ProfileReport report, ProfileData data) throws IOException {
        if (profilesRoot == null) {
            throw new IllegalArgumentException("profilesRoot");
        }
        if (report == null || report.stats == null) {
            throw new IllegalArgumentException("report");
        }
        ProfileData samples = data == null ? new ProfileData(null, null, null) : data;
        Files.createDirectories(profilesRoot);
        String label = sanitizeLabel(report.label);
        String baseName = DIRECTORY_TIMESTAMP.format(Instant.ofEpochMilli(report.startedEpochMillis)) + "-" + label;
        Path reportDir = reserveDirectory(profilesRoot, baseName);

        byte[] summary = GSON.toJson(buildSummary(report, label)).getBytes(StandardCharsets.UTF_8);
        byte[] framesCsv = buildFramesCsv(samples).getBytes(StandardCharsets.UTF_8);
        byte[] ticksCsv = buildTicksCsv(samples).getBytes(StandardCharsets.UTF_8);

        AtomicFiles.writeAtomically(reportDir.resolve("frames.csv"), framesCsv);
        AtomicFiles.writeAtomically(reportDir.resolve("ticks.csv"), ticksCsv);
        AtomicFiles.writeAtomically(reportDir.resolve("summary.json"), summary);
        return reportDir;
    }

    private static Path reserveDirectory(Path root, String baseName) throws IOException {
        Path candidate = root.resolve(baseName);
        int suffix = 2;
        while (Files.exists(candidate)) {
            candidate = root.resolve(baseName + "-" + suffix);
            suffix++;
        }
        return Files.createDirectories(candidate);
    }

    public static Map<String, Object> buildSummary(ProfileReport report, String sanitizedLabel) {
        ProfileStats stats = report.stats;
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("schema", SCHEMA);
        root.put("schema_version", SCHEMA_VERSION);
        root.put("tool", "tungsten");
        root.put("label", sanitizedLabel);
        root.put("started_at", Instant.ofEpochMilli(report.startedEpochMillis).toString());
        root.put("ended_at", Instant.ofEpochMilli(report.endedEpochMillis).toString());
        root.put("started_epoch_ms", report.startedEpochMillis);
        root.put("ended_epoch_ms", report.endedEpochMillis);
        root.put("active_duration_seconds", number(stats.activeNanos / (double) ProfileMath.NANOS_PER_SECOND, 6));

        Map<String, Object> frames = new LinkedHashMap<>();
        frames.put("count", stats.frameCount);
        frames.put("average_fps", number(stats.averageFps, 4));
        frames.put("low_1pct_fps", number(stats.low1Fps, 4));
        frames.put("low_10pct_fps", number(stats.low10Fps, 4));
        frames.put("low_1pct_sample_count", stats.low1FrameSamples);
        frames.put("low_10pct_sample_count", stats.low10FrameSamples);
        Map<String, Object> frameStutters = new LinkedHashMap<>();
        frameStutters.put("over_50ms", stats.framesOver50Ms);
        frameStutters.put("over_100ms", stats.framesOver100Ms);
        frameStutters.put("over_250ms", stats.framesOver250Ms);
        frames.put("stutters", frameStutters);
        root.put("frames", frames);

        Map<String, Object> ticks = new LinkedHashMap<>();
        ticks.put("integrated_server", stats.integratedServer);
        ticks.put("tps_available", stats.tpsAvailable);
        ticks.put("count", stats.tickCount);
        ticks.put("average_tps", number(stats.averageTps, 4));
        ticks.put("low_1pct_tps", number(stats.low1Tps, 4));
        ticks.put("low_10pct_tps", number(stats.low10Tps, 4));
        ticks.put("low_1pct_bucket_count", stats.low1TpsBuckets);
        ticks.put("low_10pct_bucket_count", stats.low10TpsBuckets);
        ticks.put("full_second_buckets", stats.fullSecondBuckets);
        Map<String, Object> mspt = new LinkedHashMap<>();
        mspt.put("average", number(stats.msptAverage, 4));
        mspt.put("p95", number(stats.msptP95, 4));
        mspt.put("p99", number(stats.msptP99, 4));
        mspt.put("max", number(stats.msptMax, 4));
        ticks.put("mspt", mspt);
        ticks.put("over_50ms_count", stats.ticksOver50Ms);
        root.put("ticks", ticks);

        Map<String, Object> stutters = new LinkedHashMap<>();
        stutters.put("frames_over_50ms", stats.framesOver50Ms);
        stutters.put("frames_over_100ms", stats.framesOver100Ms);
        stutters.put("frames_over_250ms", stats.framesOver250Ms);
        stutters.put("ticks_over_50ms", stats.ticksOver50Ms);
        root.put("stutters", stutters);

        root.put("low_confidence", stats.lowConfidence);
        root.put("low_confidence_reasons", new ArrayList<>(stats.lowConfidenceReasons));
        root.put("context", report.context);
        root.put("config", report.config);
        return root;
    }

    private static Object number(double value, int decimals) {
        if (!Double.isFinite(value)) {
            return null;
        }
        double factor = Math.pow(10.0, decimals);
        double rounded = Math.round(value * factor) / factor;
        if (rounded == 0.0) {
            return 0.0;
        }
        return rounded;
    }

    static String buildFramesCsv(ProfileData data) {
        long[] frames = data.framesNanos();
        StringBuilder builder = new StringBuilder(Math.max(64, frames.length * 34));
        builder.append("frame_index,active_time_ns,frame_time_ns,frame_time_ms\n");
        long cumulative = 0L;
        for (int i = 0; i < frames.length; i++) {
            long duration = frames[i];
            cumulative += duration;
            builder.append(i).append(',')
                    .append(cumulative).append(',')
                    .append(duration).append(',');
            appendMillis(builder, duration);
            builder.append('\n');
        }
        return builder.toString();
    }

    static String buildTicksCsv(ProfileData data) {
        long[] active = data.tickActiveNanos();
        long[] durations = data.tickDurationNanos();
        int count = Math.min(active.length, durations.length);
        StringBuilder builder = new StringBuilder(Math.max(64, count * 36));
        builder.append("tick_index,active_time_ns,tick_time_ns,tick_time_ms\n");
        for (int i = 0; i < count; i++) {
            long duration = durations[i];
            builder.append(i).append(',')
                    .append(active[i]).append(',')
                    .append(duration).append(',');
            appendMillis(builder, duration);
            builder.append('\n');
        }
        return builder.toString();
    }

    private static void appendMillis(StringBuilder builder, long nanos) {
        long safe = Math.max(0L, nanos);
        long whole = safe / 1_000_000L;
        long fraction = safe % 1_000_000L;
        builder.append(whole).append('.');
        if (fraction < 100_000L) {
            builder.append('0');
        }
        if (fraction < 10_000L) {
            builder.append('0');
        }
        if (fraction < 1_000L) {
            builder.append('0');
        }
        if (fraction < 100L) {
            builder.append('0');
        }
        if (fraction < 10L) {
            builder.append('0');
        }
        builder.append(fraction);
    }

    /** Lists report directory names sorted lexicographically (oldest first). */
    public static List<Path> listReports(Path profilesRoot) throws IOException {
        List<Path> reports = new ArrayList<>();
        if (profilesRoot == null || !Files.isDirectory(profilesRoot)) {
            return reports;
        }
        try (var stream = Files.list(profilesRoot)) {
            stream.filter(Files::isDirectory)
                    .filter(path -> Files.isRegularFile(path.resolve("summary.json")))
                    .sorted((left, right) -> left.getFileName().toString()
                            .compareTo(right.getFileName().toString()))
                    .forEach(reports::add);
        }
        return reports;
    }
}
