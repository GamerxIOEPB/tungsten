package com.tungsten.profile;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Formats a completed capture as short lines for chat and logs. */
public final class ProfileSummaryFormatter {
    private ProfileSummaryFormatter() {
    }

    public static List<String> format(String label, ProfileStats stats, Path reportDir) {
        List<String> lines = new ArrayList<>();
        String safeLabel = label == null || label.isEmpty() ? "profile" : label;
        lines.add("Profile '" + safeLabel + "' complete (active " + seconds(stats.activeSeconds()) + " s)");
        lines.add("FPS: avg " + fps(stats.averageFps)
                + ", 1% low " + fps(stats.low1Fps)
                + ", 10% low " + fps(stats.low10Fps)
                + " (" + stats.frameCount + " frames)");
        lines.add("Frame stutters: >50ms " + stats.framesOver50Ms
                + ", >100ms " + stats.framesOver100Ms
                + ", >250ms " + stats.framesOver250Ms);
        if (!stats.tpsAvailable) {
            lines.add("TPS: unavailable for remote server");
        } else {
            lines.add("TPS: avg " + fps(stats.averageTps)
                    + ", 1% low " + fps(stats.low1Tps)
                    + ", 10% low " + fps(stats.low10Tps)
                    + " (" + stats.tickCount + " ticks, " + stats.fullSecondBuckets + " full 1s buckets)");
            lines.add("MSPT: avg " + millis(stats.msptAverage)
                    + ", p95 " + millis(stats.msptP95)
                    + ", p99 " + millis(stats.msptP99)
                    + ", max " + millis(stats.msptMax)
                    + ", >50ms ticks " + stats.ticksOver50Ms);
        }
        if (stats.lowConfidence) {
            lines.add("Low confidence: " + String.join(", ", stats.lowConfidenceReasons));
        } else {
            lines.add("Confidence: normal");
        }
        if (reportDir != null) {
            lines.add("Report: " + reportDir);
        }
        return lines;
    }

    private static String fps(double value) {
        return Double.isFinite(value) ? String.format(java.util.Locale.ROOT, "%.1f", value) : "--";
    }

    private static String millis(double value) {
        return Double.isFinite(value) ? String.format(java.util.Locale.ROOT, "%.2f ms", value) : "--";
    }

    private static String seconds(double value) {
        return Double.isFinite(value) ? String.format(java.util.Locale.ROOT, "%.1f", value) : "--";
    }
}
