package com.tungsten.client.profile;

import com.mojang.blaze3d.platform.InputConstants;

import java.util.Locale;

/** Maps persisted profiler hotkey names to input key codes. */
public final class ProfileHotkeys {
    public static final String DEFAULT = "F9";
    public static final String OFF = "OFF";
    private static final String[] CYCLE = {
            "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12", OFF
    };

    private ProfileHotkeys() {
    }

    public static int keyCode(String name) {
        if (name == null) {
            return -1;
        }
        switch (name.trim().toUpperCase(Locale.ROOT)) {
            case "F1":
                return InputConstants.KEY_F1;
            case "F2":
                return InputConstants.KEY_F2;
            case "F3":
                return InputConstants.KEY_F3;
            case "F4":
                return InputConstants.KEY_F4;
            case "F5":
                return InputConstants.KEY_F5;
            case "F6":
                return InputConstants.KEY_F6;
            case "F7":
                return InputConstants.KEY_F7;
            case "F8":
                return InputConstants.KEY_F8;
            case "F9":
                return InputConstants.KEY_F9;
            case "F10":
                return InputConstants.KEY_F10;
            case "F11":
                return InputConstants.KEY_F11;
            case "F12":
                return InputConstants.KEY_F12;
            default:
                return -1;
        }
    }

    public static String normalize(String name) {
        if (name == null) {
            return DEFAULT;
        }
        String upper = name.trim().toUpperCase(Locale.ROOT);
        if (OFF.equals(upper)) {
            return OFF;
        }
        for (String candidate : CYCLE) {
            if (candidate.equals(upper)) {
                return candidate;
            }
        }
        return DEFAULT;
    }

    public static String next(String current) {
        String normalized = normalize(current);
        for (int i = 0; i < CYCLE.length; i++) {
            if (CYCLE[i].equals(normalized)) {
                return CYCLE[(i + 1) % CYCLE.length];
            }
        }
        return DEFAULT;
    }
}
