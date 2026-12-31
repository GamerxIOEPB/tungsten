# Tungsten signature and verification audit

Audit date: 2026-12-31

Target: Minecraft 26.3, Fabric Loader 0.20.1, Loom 1.20.2, sponge-mixin
0.17.5+mixin.0.8.7, Java 25, x86-64 Linux, Rust target Skylake.

## Mixin configuration

- `src/main/resources/tungsten.mixins.json`:
  `compatibilityLevel: JAVA_25`, `required: true`, `mixins: []`,
  `injectors.defaultRequire: 1`, `overwrites.requireAnnotations: true`.
- `src/client/resources/tungsten.client.mixins.json`:
  same settings with 21 entries in `client`, package
  `com.tungsten.client.mixin`.
- Every target class has exactly one mixin class.
- No refmap is generated or needed because the Minecraft 26.3 development JARs
  used by Loom are already unobfuscated and match the runtime member names.
- Built mixin classes retain their `@Mixin`, `@Inject`, `@Redirect`,
  `@ModifyVariable`, `@ModifyConstant`, `@Accessor`, and `@Shadow` annotations;
  this was checked with `javap -v` against the packaged classes.

## Mixin target contracts

All descriptors below were checked against the Minecraft 26.3 development JAR,
RenderPearl, JOML, and LWJGL classes on the client classpath.

| Mixin class | Target class | Target member / contract | Injection |
| --- | --- | --- | --- |
| `OptionsScreenMixin` | `net.minecraft.client.gui.screens.options.OptionsScreen` | `lambda$init$2()Lnet/minecraft/client/gui/screens/Screen;`; shadow `options:Lnet/minecraft/client/Options;` | `@Inject` HEAD, cancellable; returns `TungstenVideoSettingsScreen` |
| `FramerateLimitTrackerMixin` | `com.mojang.blaze3d.platform.FramerateLimitTracker` | `getFramerateLimit()I` | `@Inject` RETURN, cancellable; applies gated unfocused cap |
| `UtilMixin` | `net.minecraft.util.Util` | `maxAllowedExecutorThreads()I` | `@Inject` static RETURN, cancellable; applies gated thread budget |
| `UtilWorkerThreadMixin` | `net.minecraft.util.Util$2` | `onStart()V` | `@Inject` HEAD; pins worker threads when enabled |
| `GameRendererMixin` | `net.minecraft.client.renderer.GameRenderer` | `render()V`; `useImprovedTransparency()Z` | HEAD pin attempt; HEAD cancellable OIT gate |
| `DebugScreenOverlayMixin` | `net.minecraft.client.gui.components.DebugScreenOverlay` | `extractLines(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Ljava/util/List;ZI)V` | HEAD clears width cache; two `@Redirect` calls for `Font.width(Ljava/lang/String;)I` ordinals 0 and 1 |
| `DynamicGpuDataStorageMappedMixin` | `net.minecraft.client.renderer.DynamicGpuDataStorageMapped` | `<init>(Ljava/lang/String;III)V`; `resizeBuffers(I)V`; shadow `capacity:I` | Redirect `Mth.smallestEncompassingPowerOfTwo(I)I`; modify first resize argument at HEAD |
| `DynamicGpuDataStorageNonMappedMixin` | `net.minecraft.client.renderer.DynamicGpuDataStorageNonMapped` | `<init>(Ljava/lang/String;III)V`; `resizeBuffers(I)V`; shadow `capacity:I` | Same contracts as mapped storage |
| `ParticleGroupMixin` | `net.minecraft.client.particle.ParticleGroup` | `add(Lnet/minecraft/client/particle/Particle;)Z`; shadow `size()I` | HEAD cancellable particle cap check |
| `EntityRendererMixin` | `net.minecraft.client.renderer.entity.EntityRenderer` | `shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDDF)Z` | Three `@Redirect` calls for `Frustum.isVisible(Lnet/minecraft/world/phys/AABB;)Z` ordinals 0, 1, 2 |
| `FrustumAccessor` | `net.minecraft.client.renderer.culling.Frustum` | `intersection:Lorg/joml/FrustumIntersection;`, `camX:D`, `camY:D`, `camZ:D` | `@Accessor` getters |
| `FrustumIntersectionAccessor` | `org.joml.FrustumIntersection` (remap disabled) | `planes:[Lorg/joml/Vector4f;` | `@Accessor` getter |
| `VulkanDeviceMixin` | `com.mojang.renderpearl.backend.vulkan.VulkanDevice` (remap disabled) | `close()V`; shadow `vkDevice:Lorg/lwjgl/vulkan/VkDevice;` | HEAD shutdown flushes/saves and destroys pipeline cache |
| `VulkanGpuSurfaceMixin` | `com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface` (remap disabled) | `configure(Lcom/mojang/renderpearl/api/device/GpuSurface$Configuration;)V`; shadow `supportedPresentModes:Ljava/util/Set;` | HEAD/RETURN state setup and cleanup; redirect cap query `vkGetPhysicalDeviceSurfaceCapabilitiesKHR`; redirect swapchain creation `vkCreateSwapchainKHR` with gated tuning and unmodified retry |
| `VulkanRenderPipelineMixin` | `com.mojang.renderpearl.backend.vulkan.VulkanRenderPipeline` (remap disabled) | `compile(Lcom/mojang/renderpearl/backend/vulkan/VulkanDevice;Lcom/mojang/renderpearl/backend/api/BackendRenderPipeline$CreateInfo;)Lcom/mojang/renderpearl/backend/vulkan/VulkanRenderPipeline;` | HEAD pipeline-cache prepare; two redirects for `VK12.vkCreateGraphicsPipelines` ordinals 0 and 1 |
| `VulkanTransientMemoryMixin` | `com.mojang.renderpearl.backend.vulkan.VulkanTransientMemory` (remap disabled) | `<init>(Lcom/mojang/renderpearl/backend/vulkan/VulkanDevice;Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;)V`; `allocateGpuMappedVulkanBlock(J)Lcom/mojang/renderpearl/backend/vulkan/VulkanTransientMemory$TransferPair;` | `@ModifyConstant` for `524288L` in both places, resolved through `TransientMemoryTuning.blockSize` |
| `GlslCompilerMixin` | `com.mojang.renderpearl.frontend.shaders.GlslCompiler` (remap disabled) | `compileToSpv(Ljava/lang/String;Ljava/lang/String;Lcom/mojang/renderpearl/api/pipeline/ShaderType;Lnet/minecraft/client/renderer/ShaderDefines;Lcom/mojang/renderpearl/api/pipeline/ShaderSource;)Lcom/mojang/renderpearl/backend/api/SpvModule;`; shadows `isZeroToOne:Z`, `shaderDrawParameters:Z` | HEAD cancellable cache lookup; RETURN cache store |
| `MinecraftMixin` | `net.minecraft.client.Minecraft` | `runTick(Z)V`; `tick()V` | HEAD frame hook for profiler/HUD sampling; RETURN client-tick hook for profiler ticks and hotkey polling |
| `MinecraftServerMixin` | `net.minecraft.server.MinecraftServer` | `tickServer(Ljava/util/function/BooleanSupplier;)V` | HEAD/RETURN tick timing for profiler MSPT/TPS when hosting an integrated server |
| `HudMixin` | `net.minecraft.client.gui.Hud` | `extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V` | RETURN renders the diagnostic FPS/recording overlay |
| `ChatScreenMixin` | `net.minecraft.client.gui.screens.ChatScreen` | `handleChatInput(Ljava/lang/String;Z)V` | HEAD cancellable local command interception via `ClientCommandRegistry` |

The mixin config injector default requires all injection points to resolve.
Runtime gates are inside each handler: every optimization checks the relevant
config toggle and a confirmed Vulkan backend before changing behavior. The
diagnostic hooks (`MinecraftMixin`, `MinecraftServerMixin`, `HudMixin`,
`ChatScreenMixin`) drive the FPS HUD, profiler, and local commands without
consulting the Vulkan gate or the master optimization switch, and add no
non-Vulkan optimization behavior.

## Native ABI contract

The release library is built from `native/` as `libcore.so`, an ELF 64-bit
x86-64 shared object, and packaged at `src/main/resources/natives/libcore.so`.
`nm -D --defined-only` verifies these exported symbols:

| Symbol | Java descriptor | Contract |
| --- | --- | --- |
| `tungsten_health_check` | `()I` | Returns `0x54554E47` (`TUNG`). |
| `tungsten_abi_version` | `()I` | Returns `1`. |
| `tungsten_current_cpu` | `()I` | Returns the calling thread's current CPU, or `-1` on failure. |
| `tungsten_pin_current_thread` | `(ADDRESS, LONG)I` | Applies a CPU set; returns `0` on success or negative errno-style code. |
| `tungsten_cull_frustum_batch_avx2` | `(ADDRESS, LONG, ADDRESS, LONG, ADDRESS, LONG)I` | Returns visible count, or negative error. |
| `tungsten_aabb_sweep_batch` | `(ADDRESS, LONG, ADDRESS, LONG, ADDRESS, ADDRESS)I` | Returns hit count, or negative error; outputs earliest times and box indices. |
| `tungsten_pack_vertices_16b` | `(ADDRESS, LONG, ADDRESS, LONG)I` | Returns written byte count, or negative error. |
| `tungsten_pack_particles` | `(ADDRESS, LONG, ADDRESS, LONG, ADDRESS, ADDRESS, LONG, ADDRESS, LONG, ADDRESS)I` | Returns written byte count, or negative error; outputs emitted particle count. |

`NativeBridge` validates the health magic and ABI version before exposing any
downcall handle. Extraction uses `AtomicFiles.writeAtomically` to
`${java.io.tmpdir}/tungsten-<sha256>.so`, and any failure leaves the bridge
unavailable with neutral vanilla fallbacks.

## Verification record

Commands run from the repository root with the known-good Microsoft OpenJDK
25.0.5.1 build:

1. `RUSTFLAGS="-C target-cpu=skylake" (cd native && cargo test --offline)`
   - Result: **12 passed, 0 failed**.
   - Coverage: health magic/ABI, affinity validation and allowed-CPU pin,
     frustum visibility/culling/edge cases, swept-AABB hits and validation, and
     vertex/particle packing quantization and bounds.
2. `RUSTFLAGS="-C target-cpu=skylake" (cd native && cargo build --release --offline)`
   - Result: succeeded; `libcore.so` copied to `src/main/resources/natives/`.
   - `file` confirmed ELF 64-bit x86-64 shared object; `nm -D` confirmed all
     eight exports. Current bundled SHA-256:
     `5e238bc7c79fe519c6fea47829c022f03e6c5ec4d1c2215b183589b6ee84f72a`.
3. `JAVA_HOME=... ./gradlew compileJava compileClientJava --no-daemon --console=plain --offline`
   - Result: **BUILD SUCCESSFUL**.
4. `JAVA_HOME=... ./gradlew build --no-daemon --console=plain` (and the final
   rebuild with `--offline`)
   - Result: **BUILD SUCCESSFUL** (first run needed network for uncached Loom
     test-runtime artifacts; after the fix below, the full build succeeded
     offline).
   - `build/libs/tungsten-1.0.0.jar` (333081 bytes, SHA-256
     `de5727fe52266e0acf50bbb6baa187f904a9b9c179e2050de179f6ed74429c85`)
     includes all main/client classes, all 21 mixin/accessor classes, both
     mixin JSONs, `fabric.mod.json`, icon, license, profiler/HUD/API classes,
     and `natives/libcore.so`; the sources JAR is also produced.
5. JAR inspection:
   - `unzip -l build/libs/tungsten-1.0.0.jar` confirmed all classes,
     resources, and native library are present and no refmap is present.
   - `javap -v` on packaged mixin classes confirmed target classes, member
     descriptors, injection annotations, shadow/accessor annotations, and
     compatibility metadata.
   - Injection point counts matched the target bytecode: 2 `Font.width` calls
     in `DebugScreenOverlay.extractLines`, 3 `Frustum.isVisible` calls in
     `EntityRenderer.shouldRender`, 2 `vkCreateGraphicsPipelines` calls in
     `VulkanRenderPipeline.compile`, 1 power-of-two call in each dynamic
     storage constructor, and 1 capability query + 1 swapchain call in
     `VulkanGpuSurface.configure`.
6. Out-of-tree Java behavior harnesses against `build/classes` and the
   extracted client runtime classpath:
   - Optimization/regression harness (`VerifyHarness`): **122 checks passed**
     with `--enable-native-access=ALL-UNNAMED`. The same harness also passes
     without the flag on this JDK, emitting the expected Java 25
     restricted-method warning for `System.load`; the flag is recommended for
     runtime.
   - Profiler/HUD/API harness (`ProfileHarness`): **178 checks passed** with
     `--enable-native-access=ALL-UNNAMED`.
   - Optimization coverage: config defaults, clamping/sanitization, malformed
     JSON fallback, listener notification, atomic config save and temp cleanup,
     atomic file replacement, native availability/health/ABI/CPU/pin, native
     culling visible/culled/short-buffer cases, native sweep hit/time/index,
     exact 16-byte vertex quantization bytes, particle culling/packing/normal
     octets, power-of-two sizing, SPIR-V header/alignment/size validation,
     pipeline cache header encode/match/mismatch/size limits, all gated helper
     paths, disabled and invalid-input fallbacks, unknown-backend neutrality,
     thread budget, particle budget, swapchain range clamping, and transient
     block tuning.
   - Profiler coverage: metric math (average FPS, 1%/10% lows, TPS buckets,
     MSPT percentiles), session active-time/pause/auto-stop behavior, low
     confidence reasons, rolling HUD windows and 4 Hz caching, report
     JSON/CSV formatting and atomic writes, label sanitization, local command
     parsing/registry ownership, external capture lifecycle/options, config
     HUD/hotkey defaults and sanitization, hotkey parsing, and API version/
     owner behavior.
7. Real Prism Launcher launch on the target hardware (CachyOS Linux, i5-7200U,
   GeForce 920MX, Java 25.0.1, Minecraft 26.3, Fabric Loader 0.20.1, Vulkan
   1.4.312 NVIDIA 580.196.11):
   - The first launch caught and fixed a runtime-only Mixin error:
     `VulkanRenderPipelineMixin.tungsten$preparePipelineCache` used
     `CallbackInfo` while `VulkanRenderPipeline.compile` returns a pipeline;
     it now uses `CallbackInfoReturnable<VulkanRenderPipeline>`.
   - After rebuilding and re-copying the JAR, launches produced **no Mixin
     apply errors and no new crash report**. Logs confirmed:
     `Loaded Tungsten native core (abi 1, 389824 bytes, sha256 5e238bc7c79f)`,
     `Tungsten initialized`, `Tungsten client initialized`, Vulkan backend on
     NVIDIA GeForce 920MX, `Pinned render thread to CPU 0`, and progression
     through integrated-server world play.
   - The optimization run created `config/tungsten.json` and 240 SPIR-V files
     under `tungsten_cache/spirv/` with zero `.tmp-*` leftovers.
   - Phase 1 runtime validation in an isolated temporary Prism instance
     confirmed: basic HUD (`FPS: 70`) and advanced HUD (`FPS: 48`, `1% low:
     16`, `10% low: 28`); hotkey captures auto-paused when unfocused; a
     `/tungsten profile start 10s test` capture auto-stopped at 10.0 active
     seconds with 640 frames, 199 ticks, 10 full one-second buckets, normal
     confidence, and valid `summary.json`, `frames.csv`, and `ticks.csv`; a
     30-second active capture produced 30 full buckets. The generated
     `summary.json` included Vulkan/GPU/driver/options/world context and the
     persisted config snapshot (including HUD/hotkey fields). The temporary
     instance was deleted afterward and the user's real instance world was
     left untouched; interactive GUI checks remain in the runtime checklist.

The full in-game checklist, including the custom video screen and manual
interaction checks, is in [`runtime-checklist.md`](runtime-checklist.md).
