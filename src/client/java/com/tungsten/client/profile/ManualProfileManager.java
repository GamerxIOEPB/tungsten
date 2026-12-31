package com.tungsten.client.profile;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tungsten.Tungsten;
import com.tungsten.client.api.ClientCommandHandler;
import com.tungsten.client.api.CommandFeedback;
import com.tungsten.client.command.ClientCommandRegistry;
import com.tungsten.profile.ProfileReportWriter;
import com.tungsten.profile.ProfileSummaryFormatter;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Handles the local {@code /tungsten profile} command family and the profiler hotkey. */
public final class ManualProfileManager implements ClientCommandHandler {
    private static final String PREFIX = "[Tungsten] ";
    private static final String ROOT = "tungsten";
    private static final Pattern DURATION_PATTERN =
            Pattern.compile("^([0-9]+(?:\\.[0-9]+)?)([smhSMH]?)$");
    private static final long MAX_DURATION_NANOS = 24L * 60L * 60L * 1_000_000_000L;

    private static ManualProfileManager instance;

    private ManualProfileManager() {
    }

    public static void install() {
        synchronized (ManualProfileManager.class) {
            if (instance == null) {
                instance = new ManualProfileManager();
                ClientCommandRegistry.register(ROOT, instance);
            }
        }
    }

    public static void onHotkeyPressed() {
        if (ClientProfiler.externalOwner() != null) {
            return;
        }
        if (ClientProfiler.isManualCaptureActive()) {
            ClientProfiler.CaptureResult result = ClientProfiler.stopManualCapture();
            if (result != null) {
                announceResult(result);
            }
            return;
        }
        try {
            String safeLabel = ClientProfiler.startManualCapture("profile", 0L);
            sendChat(PREFIX + "Profiling started: label=" + safeLabel
                    + ". Press the hotkey again or use /tungsten profile stop to finish.");
        } catch (IllegalStateException error) {
            sendChat(PREFIX + error.getMessage());
        }
    }

    public static void onAutoStop(ClientProfiler.CaptureResult result) {
        if (result == null) {
            return;
        }
        announceResult(result);
    }

    @Override
    public void handle(String[] args, CommandFeedback feedback) {
        if (args.length == 0 || !"profile".equalsIgnoreCase(args[0])) {
            sendHelp(feedback);
            return;
        }
        if (args.length < 2) {
            sendHelp(feedback);
            return;
        }
        String subcommand = args[1].toLowerCase(Locale.ROOT);
        switch (subcommand) {
            case "start" -> handleStart(args, feedback);
            case "stop" -> handleStop(feedback);
            case "status" -> handleStatus(feedback);
            case "last" -> handleLast(feedback);
            case "list" -> handleList(feedback);
            default -> sendHelp(feedback);
        }
    }

    private static void handleStart(String[] args, CommandFeedback feedback) {
        String owner = ClientProfiler.externalOwner();
        if (owner != null) {
            feedback.error(PREFIX + "Profiler is managed by " + owner + ".");
            return;
        }
        String[] rest = new String[Math.max(0, args.length - 2)];
        if (rest.length > 0) {
            System.arraycopy(args, 2, rest, 0, rest.length);
        }
        long durationNanos = 0L;
        String label = "profile";
        if (rest.length >= 1) {
            if (isDurationToken(rest[0])) {
                durationNanos = parseDurationNanos(rest[0]);
                if (durationNanos <= 0L) {
                    feedback.error(PREFIX + "Invalid duration '" + rest[0]
                            + "'. Use seconds or a suffix such as 30s, 2m, or 1h (max 24h).");
                    return;
                }
                if (rest.length >= 2) {
                    label = rest[1];
                }
                if (rest.length > 2) {
                    feedback.error(PREFIX + "Usage: /tungsten profile start [duration] [label]");
                    return;
                }
            } else {
                label = rest[0];
                if (rest.length > 1) {
                    feedback.error(PREFIX + "Usage: /tungsten profile start [duration] [label]");
                    return;
                }
            }
        }
        try {
            String safeLabel = ClientProfiler.startManualCapture(label, durationNanos);
            String detail = durationNanos > 0L
                    ? ", active duration " + formatDurationNanos(durationNanos)
                    : ", stop with /tungsten profile stop or the hotkey";
            feedback.info(PREFIX + "Profiling started: label=" + safeLabel + detail + ".");
        } catch (IllegalStateException error) {
            feedback.error(PREFIX + error.getMessage());
        }
    }

    private static void handleStop(CommandFeedback feedback) {
        String owner = ClientProfiler.externalOwner();
        if (owner != null) {
            feedback.error(PREFIX + "Profiler is managed by " + owner + ".");
            return;
        }
        ClientProfiler.CaptureResult result = ClientProfiler.stopManualCapture();
        if (result == null) {
            feedback.info(PREFIX + "No profile is recording.");
            return;
        }
        List<String> lines = ProfileSummaryFormatter.format(result.label, result.stats, result.reportDir);
        for (String line : lines) {
            feedback.info(PREFIX + line);
        }
        logSummary(result.label, lines);
    }

    private static void handleStatus(CommandFeedback feedback) {
        ClientProfiler.CaptureView view = ClientProfiler.activeView();
        String owner = ClientProfiler.externalOwner();
        if (view == null) {
            if (owner != null) {
                feedback.info(PREFIX + "Profiler idle; external session owner: " + owner + ".");
            } else {
                feedback.info(PREFIX + "Profiler idle.");
            }
            return;
        }
        StringBuilder message = new StringBuilder(PREFIX)
                .append("Recording '").append(view.label).append("' [").append(view.owner).append("] ")
                .append(formatDurationNanos(view.elapsedNanos)).append(" active, ")
                .append(view.frameCount).append(" frames");
        if (view.plannedDurationNanos > 0L) {
            message.append(", target ").append(formatDurationNanos(view.plannedDurationNanos));
        }
        if (view.paused) {
            message.append(", paused");
        }
        message.append(view.integratedServer
                ? ", integrated server TPS captured"
                : ", remote server (TPS unavailable)");
        feedback.info(message.toString());
    }

    private static void handleLast(CommandFeedback feedback) {
        List<Path> reports;
        try {
            reports = ProfileReportWriter.listReports(ClientProfiler.profilesRoot());
        } catch (IOException error) {
            feedback.error(PREFIX + "Could not read profile reports: " + error.getMessage());
            return;
        }
        if (reports.isEmpty()) {
            feedback.info(PREFIX + "No profile reports found.");
            return;
        }
        Path latest = reports.get(reports.size() - 1);
        try {
            String json = Files.readString(latest.resolve("summary.json"), StandardCharsets.UTF_8);
            JsonElement rootElement = JsonParser.parseString(json);
            if (!rootElement.isJsonObject()) {
                feedback.info(PREFIX + "Latest report: " + latest);
                return;
            }
            JsonObject root = rootElement.getAsJsonObject();
            JsonObject frames = object(root, "frames");
            JsonObject ticks = object(root, "ticks");
            JsonObject mspt = ticks == null ? null : object(ticks, "mspt");
            feedback.info(PREFIX + "Last report: " + latest.getFileName()
                    + " (label=" + string(root, "label")
                    + ", active=" + number(root, "active_duration_seconds") + " s)");
            feedback.info(PREFIX + "FPS: avg " + number(frames, "average_fps")
                    + ", 1% low " + number(frames, "low_1pct_fps")
                    + ", 10% low " + number(frames, "low_10pct_fps")
                    + " (" + number(frames, "count") + " frames)");
            boolean tpsAvailable = ticks != null && ticks.has("tps_available")
                    && ticks.get("tps_available").isJsonPrimitive()
                    && ticks.get("tps_available").getAsBoolean();
            if (tpsAvailable) {
                feedback.info(PREFIX + "TPS: avg " + number(ticks, "average_tps")
                        + ", 1% low " + number(ticks, "low_1pct_tps")
                        + ", 10% low " + number(ticks, "low_10pct_tps")
                        + "; MSPT avg " + number(mspt, "average")
                        + ", p95 " + number(mspt, "p95")
                        + ", p99 " + number(mspt, "p99")
                        + ", max " + number(mspt, "max"));
            } else {
                feedback.info(PREFIX + "TPS: unavailable (remote server)");
            }
            boolean lowConfidence = root.has("low_confidence")
                    && root.get("low_confidence").isJsonPrimitive()
                    && root.get("low_confidence").getAsBoolean();
            if (lowConfidence) {
                feedback.info(PREFIX + "Low confidence: "
                        + root.get("low_confidence_reasons").toString());
            }
        } catch (IOException | RuntimeException error) {
            feedback.info(PREFIX + "Latest report: " + latest + " (summary unreadable: "
                    + error.getMessage() + ")");
        }
    }

    private static void handleList(CommandFeedback feedback) {
        List<Path> reports;
        try {
            reports = ProfileReportWriter.listReports(ClientProfiler.profilesRoot());
        } catch (IOException error) {
            feedback.error(PREFIX + "Could not read profile reports: " + error.getMessage());
            return;
        }
        if (reports.isEmpty()) {
            feedback.info(PREFIX + "No profile reports found.");
            return;
        }
        feedback.info(PREFIX + "Profile reports (" + reports.size() + "):");
        for (Path report : reports) {
            feedback.info(PREFIX + " - " + report.getFileName());
        }
    }

    private static void sendHelp(CommandFeedback feedback) {
        feedback.info(PREFIX + "Usage: /tungsten profile <start|stop|status|last|list>");
        feedback.info(PREFIX + "  start [duration] [label] - duration e.g. 30s, 2m, 1h; label optional");
        feedback.info(PREFIX + "  stop - stop and write a report");
        feedback.info(PREFIX + "  status, last, list - inspect recording and saved reports");
    }

    private static void announceResult(ClientProfiler.CaptureResult result) {
        List<String> lines = ProfileSummaryFormatter.format(result.label, result.stats, result.reportDir);
        for (String line : lines) {
            sendChat(PREFIX + line);
        }
        logSummary(result.label, lines);
    }

    private static void logSummary(String label, List<String> lines) {
        Tungsten.LOGGER.info("Tungsten profile summary '{}': {}", label, String.join(" | ", lines));
    }

    private static void sendChat(String message) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null && minecraft.gui != null && minecraft.gui.hud != null) {
                minecraft.gui.hud.getChat().addClientSystemMessage(Component.literal(message));
                return;
            }
        } catch (Throwable ignored) {
        }
        Tungsten.LOGGER.info("{}", message);
    }

    private static boolean isDurationToken(String token) {
        return token != null && DURATION_PATTERN.matcher(token).matches();
    }

    static long parseDurationNanos(String token) {
        if (token == null) {
            return -1L;
        }
        Matcher matcher = DURATION_PATTERN.matcher(token.trim());
        if (!matcher.matches()) {
            return -1L;
        }
        double value;
        try {
            value = Double.parseDouble(matcher.group(1));
        } catch (NumberFormatException error) {
            return -1L;
        }
        if (!Double.isFinite(value) || value <= 0.0) {
            return -1L;
        }
        String unit = matcher.group(2).toLowerCase(Locale.ROOT);
        double multiplier = switch (unit) {
            case "m" -> 60.0;
            case "h" -> 3600.0;
            default -> 1.0;
        };
        double seconds = value * multiplier;
        double nanos = seconds * 1_000_000_000.0;
        if (!Double.isFinite(nanos) || nanos < 1.0 || nanos > MAX_DURATION_NANOS) {
            return -1L;
        }
        return Math.round(nanos);
    }

    static String formatDurationNanos(long nanos) {
        if (nanos <= 0L) {
            return "0.0s";
        }
        long wholeSeconds = nanos / 1_000_000_000L;
        if (wholeSeconds >= 3600L) {
            long hours = wholeSeconds / 3600L;
            long minutes = (wholeSeconds % 3600L) / 60L;
            long seconds = wholeSeconds % 60L;
            return String.format(Locale.ROOT, "%dh%02dm%02ds", hours, minutes, seconds);
        }
        if (wholeSeconds >= 60L) {
            long minutes = wholeSeconds / 60L;
            long seconds = wholeSeconds % 60L;
            return String.format(Locale.ROOT, "%dm%02ds", minutes, seconds);
        }
        return String.format(Locale.ROOT, "%.1fs", nanos / 1_000_000_000.0);
    }

    private static JsonObject object(JsonObject parent, String key) {
        if (parent == null || !parent.has(key) || !parent.get(key).isJsonObject()) {
            return null;
        }
        return parent.getAsJsonObject(key);
    }

    private static String string(JsonObject parent, String key) {
        if (parent == null || !parent.has(key) || parent.get(key).isJsonNull()) {
            return "--";
        }
        try {
            return parent.get(key).getAsString();
        } catch (RuntimeException ignored) {
            return "--";
        }
    }

    private static String number(JsonObject parent, String key) {
        if (parent == null || !parent.has(key) || parent.get(key).isJsonNull()) {
            return "--";
        }
        try {
            double value = parent.get(key).getAsDouble();
            if (!Double.isFinite(value)) {
                return "--";
            }
            return String.format(Locale.ROOT, "%.2f", value);
        } catch (RuntimeException ignored) {
            return "--";
        }
    }
}
