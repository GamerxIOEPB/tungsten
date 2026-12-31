package com.tungsten.gui;

/** Plain text labels for the client settings screen. */
public final class TungstenLabels {
    private TungstenLabels() {
    }

    public static final String TITLE = "Tungsten Video Settings";
    public static final String SECTION = "Tungsten Performance";
    public static final String WARNING_NON_VULKAN =
            "Non-Vulkan backend active: Tungsten optimizations are disabled.";

    public static final String FPS_HUD_ENABLED = "FPS in HUD";
    public static final String FPS_HUD_ADVANCED = "Advanced FPS view";
    public static final String PROFILE_HOTKEY = "Profiler Hotkey";
    public static final String ENABLED = "Tungsten Enabled";
    public static final String UNFOCUSED_FPS_LIMIT_ENABLED = "Cap FPS When Unfocused";
    public static final String UNFOCUSED_FPS_LIMIT = "Unfocused FPS Limit";
    public static final String THREAD_BUDGET_ENABLED = "Background Thread Budget";
    public static final String MAX_BACKGROUND_THREADS = "Max Background Threads";
    public static final String CPU_AFFINITY_ENABLED = "CPU Affinity";
    public static final String RENDER_CPU = "Render Thread CPU";
    public static final String WORKER_CPUS = "Worker CPUs";
    public static final String DYNAMIC_BUFFER_PRESIZE_ENABLED = "Dynamic Buffer Presize";
    public static final String MIN_DYNAMIC_BUFFER_CAPACITY = "Min Dynamic Buffer Capacity";
    public static final String DYNAMIC_BUFFER_GROWTH_ENABLED = "Dynamic Buffer Growth";
    public static final String DYNAMIC_BUFFER_GROWTH = "Dynamic Buffer Growth Factor";
    public static final String TRANSIENT_BLOCK_TUNING_ENABLED = "Transient Memory Tuning";
    public static final String TRANSIENT_BLOCK_SIZE = "Transient Block Size";
    public static final String PIPELINE_CACHE_ENABLED = "Pipeline Cache";
    public static final String SPIRV_CACHE_ENABLED = "SPIR-V Shader Cache";
    public static final String SWAPCHAIN_TUNING_ENABLED = "Swapchain Tuning";
    public static final String SWAPCHAIN_IMAGES = "Swapchain Images";
    public static final String PREFER_MAILBOX = "Prefer Mailbox Present Mode";
    public static final String DISABLE_OIT = "Disable OIT Transparency";
    public static final String DEBUG_WIDTH_CACHE_ENABLED = "Debug Overlay Width Cache";
    public static final String NATIVE_CULLING_ENABLED = "Native Frustum Culling";
    public static final String NATIVE_COLLISION_ENABLED = "Native Collision Sweep";
    public static final String NATIVE_VERTEX_PACKING_ENABLED = "Native Vertex Packing";
    public static final String NATIVE_PARTICLE_PACKING_ENABLED = "Native Particle Packing";
    public static final String PARTICLE_CAP_ENABLED = "Particle Cap";
    public static final String MAX_PARTICLES_PER_GROUP = "Max Particles Per Group";
}
