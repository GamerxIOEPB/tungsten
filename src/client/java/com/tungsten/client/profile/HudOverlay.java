package com.tungsten.client.profile;

import com.tungsten.platform.TungstenConfig;
import com.tungsten.profile.HudMetrics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Diagnostic FPS/recording overlay rendered on top of the vanilla HUD. */
public final class HudOverlay {
    private static final int BACKGROUND_COLOR = 0x90000000;
    private static final int FPS_COLOR = 0xFFFFFFFF;
    private static final int LOW_COLOR = 0xFFB8E0FF;
    private static final int REC_COLOR = 0xFFFF7070;
    private static final int MARGIN = 4;

    private HudOverlay() {
    }

    public static void extract(Hud hud, GuiGraphicsExtractor extractor) {
        TungstenConfig config = TungstenConfig.get();
        if (!config.fpsHudEnabled) {
            return;
        }
        if (hud == null || extractor == null || hud.isHidden()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null || minecraft.player == null) {
            return;
        }
        if (minecraft.gui != null && minecraft.gui.screen() != null) {
            return;
        }
        Font font = hud.getFont();
        if (font == null) {
            return;
        }
        HudMetrics.Snapshot snapshot = ClientProfiler.hudSnapshot(config.fpsHudAdvanced);
        List<Line> lines = new ArrayList<>(3);
        lines.add(new Line("FPS: " + formatFps(snapshot.fps), FPS_COLOR));
        if (config.fpsHudAdvanced) {
            lines.add(new Line(
                    "1% low: " + formatFps(snapshot.low1Fps)
                            + "  10% low: " + formatFps(snapshot.low10Fps),
                    LOW_COLOR));
        }
        ClientProfiler.CaptureView capture = ClientProfiler.activeView();
        if (capture != null) {
            String recording = "REC " + formatElapsed(capture.elapsedNanos) + " " + capture.label;
            if (capture.paused) {
                recording += " (paused)";
            }
            lines.add(new Line(recording, REC_COLOR));
        }

        int maxWidth = 0;
        for (Line line : lines) {
            int width = font.width(line.text);
            if (width > maxWidth) {
                maxWidth = width;
            }
        }
        int paddingX = 3;
        int paddingY = 2;
        int lineHeight = font.lineHeight;
        int boxWidth = maxWidth + paddingX * 2;
        int boxHeight = lines.size() * lineHeight + paddingY * 2;
        int x = Math.max(MARGIN, extractor.guiWidth() - boxWidth - MARGIN);
        int y = MARGIN;

        extractor.nextStratum();
        extractor.fill(x, y, x + boxWidth, y + boxHeight, BACKGROUND_COLOR);
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            extractor.text(font, line.text, x + paddingX, y + paddingY + i * lineHeight, line.color);
        }
    }

    static String formatFps(double value) {
        if (!Double.isFinite(value)) {
            return "--";
        }
        return Long.toString(Math.round(value));
    }

    static String formatElapsed(long nanos) {
        long totalSeconds = Math.max(0L, nanos) / 1_000_000_000L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0L) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds);
    }

    private record Line(String text, int color) {
    }
}
