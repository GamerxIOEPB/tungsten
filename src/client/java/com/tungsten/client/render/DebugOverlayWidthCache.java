package com.tungsten.client.render;

import com.tungsten.client.platform.BackendGuard;
import com.tungsten.render.RenderTuning;
import net.minecraft.client.gui.Font;

import java.util.HashMap;
import java.util.Map;

/** Per-frame cache for debug overlay text width measurements. */
public final class DebugOverlayWidthCache {
    private static final ThreadLocal<Map<String, Integer>> CACHE = ThreadLocal.withInitial(HashMap::new);

    private DebugOverlayWidthCache() {
    }

    public static void clear() {
        Map<String, Integer> map = CACHE.get();
        if (!map.isEmpty()) {
            map.clear();
        }
    }

    public static int width(Font font, String text) {
        if (!RenderTuning.debugWidthCacheEnabled() || !BackendGuard.isVulkan()) {
            return font.width(text);
        }
        Map<String, Integer> map = CACHE.get();
        Integer cached = map.get(text);
        if (cached != null) {
            return cached;
        }
        int width = font.width(text);
        map.put(text, width);
        return width;
    }
}
