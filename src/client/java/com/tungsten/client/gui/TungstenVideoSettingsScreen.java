package com.tungsten.client.gui;

import com.tungsten.client.platform.BackendGuard;
import com.tungsten.client.profile.ProfileHotkeys;
import com.tungsten.gui.TungstenLabels;
import com.tungsten.platform.TungstenConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.IntConsumer;

/** Custom video settings screen that embeds all Tungsten controls. */
public final class TungstenVideoSettingsScreen extends VideoSettingsScreen {
    private static final int BIG_WIDTH = 310;
    private static final int SMALL_WIDTH = 150;
    private static final int CONTROL_HEIGHT = 20;

    private static final int[][] WORKER_PRESETS = {
            {1, 3},
            {1},
            {2, 3},
            {0, 1, 2, 3}
    };

    private TungstenConfig config;
    private Button advancedFpsButton;

    public TungstenVideoSettingsScreen(Screen lastScreen, Minecraft minecraft, Options options) {
        super(lastScreen, minecraft, options);
    }

    @Override
    protected void addTitle() {
        super.addTitle();
        Component original = this.title;
        this.layout.visitWidgets(widget -> {
            if (widget instanceof StringWidget stringWidget
                    && original != null
                    && original.equals(stringWidget.getMessage())) {
                stringWidget.setMessage(Component.literal(TungstenLabels.TITLE));
            }
        });
    }

    @Override
    protected void addOptions() {
        super.addOptions();
        this.config = TungstenConfig.get();
        if (BackendGuard.isConfirmedNonVulkan()) {
            this.list.addHeader(Component.literal(TungstenLabels.WARNING_NON_VULKAN));
        }
        this.list.addHeader(Component.literal(TungstenLabels.SECTION));

        Button fpsHudToggle = toggle(
                TungstenLabels.FPS_HUD_ENABLED,
                () -> this.config.fpsHudEnabled,
                value -> this.config.fpsHudEnabled = value,
                () -> {
                    if (this.advancedFpsButton != null) {
                        this.advancedFpsButton.active = this.config.fpsHudEnabled;
                    }
                });
        this.advancedFpsButton = toggle(
                TungstenLabels.FPS_HUD_ADVANCED,
                () -> this.config.fpsHudAdvanced,
                value -> this.config.fpsHudAdvanced = value);
        this.advancedFpsButton.active = this.config.fpsHudEnabled;
        this.list.addSmall(fpsHudToggle, this.advancedFpsButton);
        this.list.addBig(profileHotkeyButton());

        addTogglePair(
                toggle(TungstenLabels.ENABLED,
                        () -> this.config.enabled,
                        value -> this.config.enabled = value),
                toggle(TungstenLabels.UNFOCUSED_FPS_LIMIT_ENABLED,
                        () -> this.config.unfocusedFpsLimitEnabled,
                        value -> this.config.unfocusedFpsLimitEnabled = value));
        addTogglePair(
                toggle(TungstenLabels.THREAD_BUDGET_ENABLED,
                        () -> this.config.threadBudgetEnabled,
                        value -> this.config.threadBudgetEnabled = value),
                toggle(TungstenLabels.CPU_AFFINITY_ENABLED,
                        () -> this.config.cpuAffinityEnabled,
                        value -> this.config.cpuAffinityEnabled = value));
        addTogglePair(
                toggle(TungstenLabels.DYNAMIC_BUFFER_PRESIZE_ENABLED,
                        () -> this.config.dynamicBufferPresizeEnabled,
                        value -> this.config.dynamicBufferPresizeEnabled = value),
                toggle(TungstenLabels.DYNAMIC_BUFFER_GROWTH_ENABLED,
                        () -> this.config.dynamicBufferGrowthEnabled,
                        value -> this.config.dynamicBufferGrowthEnabled = value));
        addTogglePair(
                toggle(TungstenLabels.TRANSIENT_BLOCK_TUNING_ENABLED,
                        () -> this.config.transientBlockTuningEnabled,
                        value -> this.config.transientBlockTuningEnabled = value),
                toggle(TungstenLabels.PIPELINE_CACHE_ENABLED,
                        () -> this.config.pipelineCacheEnabled,
                        value -> this.config.pipelineCacheEnabled = value));
        addTogglePair(
                toggle(TungstenLabels.SPIRV_CACHE_ENABLED,
                        () -> this.config.spirvCacheEnabled,
                        value -> this.config.spirvCacheEnabled = value),
                toggle(TungstenLabels.SWAPCHAIN_TUNING_ENABLED,
                        () -> this.config.swapchainTuningEnabled,
                        value -> this.config.swapchainTuningEnabled = value));
        addTogglePair(
                toggle(TungstenLabels.PREFER_MAILBOX,
                        () -> this.config.preferMailbox,
                        value -> this.config.preferMailbox = value),
                toggle(TungstenLabels.DISABLE_OIT,
                        () -> this.config.disableOit,
                        value -> this.config.disableOit = value));
        addTogglePair(
                toggle(TungstenLabels.DEBUG_WIDTH_CACHE_ENABLED,
                        () -> this.config.debugWidthCacheEnabled,
                        value -> this.config.debugWidthCacheEnabled = value),
                toggle(TungstenLabels.NATIVE_CULLING_ENABLED,
                        () -> this.config.nativeCullingEnabled,
                        value -> this.config.nativeCullingEnabled = value));
        addTogglePair(
                toggle(TungstenLabels.NATIVE_COLLISION_ENABLED,
                        () -> this.config.nativeCollisionEnabled,
                        value -> this.config.nativeCollisionEnabled = value),
                toggle(TungstenLabels.NATIVE_VERTEX_PACKING_ENABLED,
                        () -> this.config.nativeVertexPackingEnabled,
                        value -> this.config.nativeVertexPackingEnabled = value));
        addTogglePair(
                toggle(TungstenLabels.NATIVE_PARTICLE_PACKING_ENABLED,
                        () -> this.config.nativeParticlePackingEnabled,
                        value -> this.config.nativeParticlePackingEnabled = value),
                toggle(TungstenLabels.PARTICLE_CAP_ENABLED,
                        () -> this.config.particleCapEnabled,
                        value -> this.config.particleCapEnabled = value));

        this.list.addBig(new ValueSlider(
                BIG_WIDTH,
                TungstenLabels.UNFOCUSED_FPS_LIMIT,
                1.0, 260.0, 1.0,
                this.config.unfocusedFpsLimit,
                value -> this.config.unfocusedFpsLimit = (int) Math.round(value),
                value -> Integer.toString((int) Math.round(value)),
                this.config));
        this.list.addBig(intSlider(
                TungstenLabels.MAX_BACKGROUND_THREADS,
                1, 64, 1,
                this.config.maxBackgroundThreads,
                value -> this.config.maxBackgroundThreads = value));
        this.list.addBig(intSlider(
                TungstenLabels.RENDER_CPU,
                0, 63, 1,
                this.config.renderCpu,
                value -> this.config.renderCpu = value));
        this.list.addBig(workerCpusButton());
        this.list.addBig(intSlider(
                TungstenLabels.MIN_DYNAMIC_BUFFER_CAPACITY,
                16, 65536, 16,
                this.config.minDynamicBufferCapacity,
                value -> this.config.minDynamicBufferCapacity = value));
        this.list.addBig(new ValueSlider(
                BIG_WIDTH,
                TungstenLabels.DYNAMIC_BUFFER_GROWTH,
                1.0, 8.0, 0.1,
                this.config.dynamicBufferGrowth,
                value -> this.config.dynamicBufferGrowth = Math.round(value * 10.0) / 10.0,
                value -> String.format(Locale.ROOT, "%.1f", value),
                this.config));
        int exponent = transientExponent(this.config.transientBlockSize);
        this.list.addBig(new ValueSlider(
                BIG_WIDTH,
                TungstenLabels.TRANSIENT_BLOCK_SIZE,
                12.0, 24.0, 1.0,
                exponent,
                value -> this.config.transientBlockSize = 1 << ((int) Math.round(value)),
                value -> Integer.toString(1 << ((int) Math.round(value))),
                this.config));
        this.list.addBig(intSlider(
                TungstenLabels.SWAPCHAIN_IMAGES,
                2, 4, 1,
                this.config.swapchainImages,
                value -> this.config.swapchainImages = value));
        this.list.addBig(intSlider(
                TungstenLabels.MAX_PARTICLES_PER_GROUP,
                64, 16384, 64,
                this.config.maxParticlesPerGroup,
                value -> this.config.maxParticlesPerGroup = value));
    }

    @Override
    public void removed() {
        super.removed();
        TungstenConfig.get().save();
    }

    private void addTogglePair(Button first, Button second) {
        this.list.addSmall(first, second);
    }

    private Button toggle(String label, BooleanSupplier getter, Consumer<Boolean> setter) {
        return toggle(label, getter, setter, null);
    }

    private Button toggle(String label, BooleanSupplier getter, Consumer<Boolean> setter, Runnable afterChange) {
        return Button.builder(toggleMessage(label, getter.getAsBoolean()), button -> {
            boolean next = !getter.getAsBoolean();
            setter.accept(next);
            button.setMessage(toggleMessage(label, next));
            if (afterChange != null) {
                afterChange.run();
            }
            this.config.notifyListeners();
        }).size(SMALL_WIDTH, CONTROL_HEIGHT).build();
    }

    private Button profileHotkeyButton() {
        return Button.builder(profileHotkeyMessage(this.config.profileHotkey), button -> {
            this.config.profileHotkey = ProfileHotkeys.next(this.config.profileHotkey);
            button.setMessage(profileHotkeyMessage(this.config.profileHotkey));
            this.config.notifyListeners();
        }).size(BIG_WIDTH, CONTROL_HEIGHT).build();
    }

    private static Component profileHotkeyMessage(String hotkey) {
        return Component.literal(TungstenLabels.PROFILE_HOTKEY + ": " + ProfileHotkeys.normalize(hotkey));
    }

    private static Component toggleMessage(String label, boolean enabled) {
        return Component.literal(label + ": " + (enabled ? "ON" : "OFF"));
    }

    private ValueSlider intSlider(
            String label,
            int min,
            int max,
            int step,
            int initial,
            IntConsumer setter) {
        return new ValueSlider(
                BIG_WIDTH,
                label,
                min, max, step,
                initial,
                value -> setter.accept((int) Math.round(value)),
                value -> Integer.toString((int) Math.round(value)),
                this.config);
    }

    private Button workerCpusButton() {
        return Button.builder(workerCpusMessage(this.config.workerCpus), button -> {
            int[] current = this.config.workerCpus;
            this.config.workerCpus = nextWorkerPreset(current);
            this.config.notifyListeners();
            button.setMessage(workerCpusMessage(this.config.workerCpus));
        }).size(BIG_WIDTH, CONTROL_HEIGHT).build();
    }

    private static int[] nextWorkerPreset(int[] current) {
        for (int i = 0; i < WORKER_PRESETS.length; i++) {
            if (matches(current, WORKER_PRESETS[i])) {
                return WORKER_PRESETS[(i + 1) % WORKER_PRESETS.length].clone();
            }
        }
        return WORKER_PRESETS[0].clone();
    }

    private static Component workerCpusMessage(int[] cpus) {
        String list = formatCpus(cpus);
        boolean preset = false;
        for (int[] candidate : WORKER_PRESETS) {
            if (matches(cpus, candidate)) {
                preset = true;
                break;
            }
        }
        if (preset) {
            return Component.literal(TungstenLabels.WORKER_CPUS + ": " + list);
        }
        return Component.literal(TungstenLabels.WORKER_CPUS + ": Custom (" + list + ")");
    }

    private static boolean matches(int[] left, int[] right) {
        if (left == null || right == null || left.length != right.length) {
            return false;
        }
        for (int i = 0; i < left.length; i++) {
            if (left[i] != right[i]) {
                return false;
            }
        }
        return true;
    }

    private static String formatCpus(int[] cpus) {
        if (cpus == null || cpus.length == 0) {
            return "none";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < cpus.length; i++) {
            if (i > 0) {
                builder.append(',');
            }
            builder.append(cpus[i]);
        }
        return builder.toString();
    }

    private static int transientExponent(int blockSize) {
        if (blockSize < 4096 || blockSize > (1 << 24) || (blockSize & (blockSize - 1)) != 0) {
            return 18;
        }
        return Integer.numberOfTrailingZeros(blockSize);
    }

    private static final class ValueSlider extends AbstractSliderButton {
        private final String label;
        private final double min;
        private final double max;
        private final double step;
        private final DoubleConsumer setter;
        private final DoubleFunction<String> formatter;
        private final TungstenConfig config;
        private double raw;

        ValueSlider(
                int width,
                String label,
                double min,
                double max,
                double step,
                double initial,
                DoubleConsumer setter,
                DoubleFunction<String> formatter,
                TungstenConfig config) {
            super(0, 0, width, CONTROL_HEIGHT, Component.empty(), normalize(initial, min, max));
            this.label = label;
            this.min = min;
            this.max = max;
            this.step = step;
            this.setter = setter;
            this.formatter = formatter;
            this.config = config;
            this.raw = quantize(initial);
            updateMessage();
        }

        @Override
        protected void applyValue() {
            if (setter == null || config == null) {
                return;
            }
            double quantized = quantize(this.min + this.value * (this.max - this.min));
            if (Double.compare(quantized, this.raw) == 0) {
                return;
            }
            this.raw = quantized;
            setter.accept(quantized);
            config.notifyListeners();
        }

        @Override
        protected void updateMessage() {
            if (label == null || formatter == null) {
                return;
            }
            setMessage(Component.literal(label + ": " + formatter.apply(this.raw)));
        }

        private double quantize(double value) {
            if (!Double.isFinite(value)) {
                value = min;
            }
            double clamped = Math.max(min, Math.min(max, value));
            if (step <= 0.0 || !Double.isFinite(step)) {
                return clamped;
            }
            double steps = Math.round((clamped - min) / step);
            double result = min + steps * step;
            return Math.max(min, Math.min(max, result));
        }

        private static double normalize(double value, double min, double max) {
            if (!Double.isFinite(value) || max <= min) {
                return 0.0;
            }
            double clamped = Math.max(min, Math.min(max, value));
            return (clamped - min) / (max - min);
        }
    }
}
