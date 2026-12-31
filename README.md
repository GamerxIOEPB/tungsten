# tungsten

Clean-room Vulkan-focused performance and memory tuning mod for Minecraft 26.3
on compact laptops. The reference target is an Intel i5-7200U (Kaby Lake,
Skylake ISA baseline), NVIDIA GeForce 920MX, and 6 GB RAM, but the build runs
on any x86-64 Linux machine with AVX2 and FMA support.

The single runtime artifact is `build/libs/tungsten-1.0.0.jar`. It contains the
Java mod, 21 client mixins/accessors, metadata, and the bundled Rust native
library `libcore.so`, which is loaded through Java 25's Foreign Function &
Memory API (FFM). The mod combines Vulkan-focused performance tuning with an
independent diagnostic FPS HUD, profiler, and public API for companion tools
such as Tungsten Bench.

## Design rules

- **Vulkan only:** every optimization is gated by configuration and
  `BackendGuard.isVulkan()`. On a confirmed non-Vulkan backend, tungsten logs
  one warning and leaves behavior neutral; callers either receive vanilla
  values or fall back to the vanilla implementation.
- **No extra mod dependencies:** only Fabric Loader is required. The bundled
  Mixin runtime is used directly; no Fabric API, configuration library, or
  third-party mod API is referenced.
- **Rust target locked to Skylake:** `.cargo/config.toml` and CI set
  `-C target-cpu=skylake` so binaries built on newer machines remain valid on
  the i5-7200U.
- **Atomic persistence:** native extraction, configuration, SPIR-V cache
  entries, and the Vulkan pipeline cache are written through
  `AtomicFiles.writeAtomically` (temporary sibling, fsync, atomic rename).
- **One mixin class per target class:** all 21 client mixins/accessors live in
  `com.tungsten.client.mixin`; the main mixin configuration is empty.
- **Diagnostics stay independent:** the FPS HUD, profiler, and public API are
  diagnostic features. They work regardless of the Vulkan backend gate and the
  master optimization switch, and they add no non-Vulkan optimization behavior.
- **Defensive native boundary:** all eight native entry points validate
  pointers, lengths, counts, and numeric ranges and return negative error codes
  instead of trusting Java callers.

## Requirements

- Minecraft 26.3
- Fabric Loader 0.20.1 or newer
- Java 25 (64-bit)
- Linux x86-64 with AVX2 and FMA
- A working Vulkan device (the optimizations stay neutral otherwise)

For Java 25, add `--enable-native-access=ALL-UNNAMED` to the game's JVM
arguments if your launcher does not already enable native access; this avoids
the restricted-method warning from `System.load` and is required by future
releases that enforce native access.

## Build

Prerequisites: JDK 25, a stable Rust toolchain, and network access on the first
Gradle run so Loom can fetch Minecraft 26.3 and its dependencies. Gradle is
capped at `-Xmx1536m` and runs without a daemon.

```bash
export JAVA_HOME=/path/to/jdk-25
export RUSTFLAGS="-C target-cpu=skylake"

(cd native && cargo test --locked && cargo build --release --locked)

mkdir -p src/main/resources/natives
cp native/target/release/libcore.so src/main/resources/natives/libcore.so

./gradlew build --no-daemon --console=plain
```

The local `./gradlew build` task compiles both split source sets (`src/main` and
`src/client`), tests that the Rust library builds, and produces:

- `build/libs/tungsten-1.0.0.jar` — runtime mod JAR with `natives/libcore.so`
- `build/libs/tungsten-1.0.0-sources.jar` — sources JAR

`src/main/resources/natives/libcore.so` is intentionally ignored by Git; the
build and CI regenerate it from Rust before packaging.

## GitHub Actions

`.github/workflows/build.yml` runs on pushes, pull requests, and manual
dispatches. It:

1. Checks out the repository and installs Temurin JDK 25 and stable Rust.
2. Exports `RUSTFLAGS="-C target-cpu=skylake"`.
3. Runs `cargo test --locked` and `cargo build --release --locked`.
4. Verifies the eight exported `tungsten_*` symbols with `nm`.
5. Copies `libcore.so` into `src/main/resources/natives/` and runs
   `./gradlew build --no-daemon --console=plain`.
6. Uploads the runtime JAR (excluding the sources JAR) as the `tungsten-jar`
   artifact.

## Installation and runtime

1. Build the JAR or download it from the CI artifact.
2. Place `tungsten-1.0.0.jar` in the instance's `mods/` directory.
3. Ensure Java 25 and Fabric Loader 0.20.1+ are selected; add
   `--enable-native-access=ALL-UNNAMED` to JVM arguments if needed.
4. Launch Minecraft 26.3 and open **Options → Video** to reach
   **Tungsten Video Settings**.
5. Follow [`docs/runtime-checklist.md`](docs/runtime-checklist.md) for the
   on-target validation steps.

On first launch, tungsten creates `config/tungsten.json` and uses
`<gameDir>/tungsten_cache/` for pipeline/SPIR-V caches and profile reports
under `tungsten_cache/profiles/`. It extracts the
bundled native library to
`${java.io.tmpdir}/tungsten-<sha256>.so` unless an identical file already
exists. Expected log lines include:

```text
Loaded Tungsten native core (abi 1, 389824 bytes, sha256 5e238bc7c79f)
Tungsten client initialized (enabled=true, native=available, ...)
```

If extraction, loading, or the ABI handshake fails, tungsten logs one warning
and every caller keeps using vanilla behavior.

## Features and configuration

All toggles are stored in `config/tungsten.json` and are also exposed in the
custom video settings screen. Closing the screen saves the configuration
atomically. The master `enabled` switch disables every optimization.

| Area | Fields (defaults) | Behavior |
| --- | --- | --- |
| Master | `enabled` (`true`) | Global gate for all features. |
| Unfocused FPS | `unfocusedFpsLimitEnabled` (`true`), `unfocusedFpsLimit` (`20`, 1–260) | Caps framerate while the window is unfocused or iconified. |
| Thread budget | `threadBudgetEnabled` (`true`), `maxBackgroundThreads` (`2`, 1–64) | Caps vanilla executor thread counts on confirmed Vulkan. |
| CPU affinity | `cpuAffinityEnabled` (`true`), `renderCpu` (`0`, 0–1023), `workerCpus` (`[1, 3]`, deduplicated 0–1023) | Pins the render thread once per configuration generation and distributes worker threads across the configured CPU list. |
| Dynamic buffers | `dynamicBufferPresizeEnabled` (`true`), `minDynamicBufferCapacity` (`64`, 1–1048576); `dynamicBufferGrowthEnabled` (`true`), `dynamicBufferGrowth` (`2.0`, 1.0–8.0) | Presizes mapped and non-mapped dynamic GPU storage and rounds growth to powers of two. |
| Transient memory | `transientBlockTuningEnabled` (`true`), `transientBlockSize` (`262144`, power of two 4096–16777216) | Applies one block size consistently to the transient Vulkan memory constructor and block assertion. |
| Shader/pipeline caches | `pipelineCacheEnabled` (`true`), `spirvCacheEnabled` (`true`) | Persists a device-validated Vulkan pipeline cache to `tungsten_cache/pipeline_cache.bin` and compiled modules to `tungsten_cache/spirv/`. |
| Swapchain | `swapchainTuningEnabled` (`true`), `swapchainImages` (`2`, 2–4), `preferMailbox` (`true`) | Clamps the requested image count to surface capabilities and prefers mailbox present mode when supported, retrying vanilla settings on failure. |
| Transparency | `disableOit` (`true`) | Requests the cheaper transparency path on Vulkan. |
| Debug overlay | `debugWidthCacheEnabled` (`true`) | Caches font text widths within each debug overlay extraction pass. |
| Native culling | `nativeCullingEnabled` (`true`) | Replaces per-entity frustum/AABB checks with the AVX2 batch routine. |
| Native collision | `nativeCollisionEnabled` (`true`) | Exposes batched swept-AABB queries through `CollisionSweep`; invalid input, errors, or disabled gates return `null` for vanilla fallback. |
| Native packing | `nativeVertexPackingEnabled` (`true`), `nativeParticlePackingEnabled` (`true`) | 16-byte vertex packing and frustum-culled particle billboard packing with `null` fallback. |
| Particle budget | `particleCapEnabled` (`true`), `maxParticlesPerGroup` (`4096`, 64–16384) | Rejects additions once a particle group reaches the configured cap. |
| FPS HUD | `fpsHudEnabled` (`true`), `fpsHudAdvanced` (`false`) | Diagnostic top-right FPS readout; advanced mode adds rolling 30-second 1% and 10% lows. |
| Profiler hotkey | `profileHotkey` (`"F9"`, `F1`–`F12` or `"OFF"`) | Starts or stops a manual profile capture. |

Malformed or unreadable JSON falls back to defaults and logs a warning. Values
out of range are clamped or sanitized before saving.

## FPS HUD and profiler

The FPS HUD and profiler are diagnostic tools. They are intentionally not gated
by `enabled` or by `BackendGuard.isVulkan()`: they work on any render backend
and do not modify rendering or gameplay behavior.

### FPS HUD

Enable **FPS in HUD** in Tungsten Video Settings (default ON). The top-right
overlay shows the current recent FPS and updates at roughly 4 Hz. Enable
**Advanced FPS view** (default OFF, inactive and greyed out while the FPS HUD
is off) to add rolling 30-second 1% and 10% lows. Both fields display `--`
until enough samples exist. When a capture is active, the HUD adds a
`REC <mm:ss> <label>` line, with `(paused)` appended while recording is paused.

The HUD is hidden when the HUD is hidden, a screen is open, or no world is
loaded.

### Manual profiler

Press the configured hotkey (default `F9`) to start or stop a profile labeled
`profile`, or use the local command family:

```text
/tungsten profile start [duration] [label]
/tungsten profile stop
/tungsten profile status
/tungsten profile last
/tungsten profile list
```

Durations accept seconds or `s`/`m`/`h` suffixes (for example `30s`, `2m`,
`1h`); omit the duration to record until stopped. When no label is supplied,
`profile` is used. Local commands are handled by the client without being sent
to a server.

Recording advances only while the game window is focused and no menu pauses
play; focus loss or a pause menu automatically pauses the capture, and a
duration limit counts active time only. Stopping writes a report under
`<gameDir>/tungsten_cache/profiles/<UTC timestamp>-<label>/` using atomic
writes:

- `summary.json` — schema `tungsten-profile` version 1 with metrics, stutter
  counts, low-confidence flags, captured environment/options/world context,
  and the Tungsten configuration snapshot.
- `frames.csv` — per-frame active timestamps and frame durations.
- `ticks.csv` — per-tick active timestamps and server tick durations.

Metric definitions:

- **Average FPS:** recorded frames divided by active recording seconds.
- **1% / 10% low FPS:** `k / sum(slowest k frame times)`, where `k` is 1% or
  10% of the recorded frames (rounded to at least one sample).
- **Integrated TPS:** recorded server ticks divided by active seconds, with 1%
  and 10% lows computed over full one-second buckets. Remote-server captures
  report TPS as unavailable.
- **MSPT:** average, p95, p99, and max tick duration plus a `>50 ms` tick count.
- **Low confidence:** flagged when fewer than 100 frames, less than 5 seconds
  active, fewer than 20 ticks, fewer than 3 full one-second buckets, or remote
  TPS is unavailable. Specific reasons are listed in the report and summary.

## Public API

Companion mods such as Tungsten Bench integrate through
`com.tungsten.client.api.TungstenApi` (API version 1). All methods except pure
capability checks must be called on the client thread. The API provides:

- capability checks: `apiVersion()`, `CORE_MOD_ID`, `isVulkanBackend()`,
  `isRecording()`;
- capture ownership and lifecycle: `claimExternalOwner`,
  `releaseExternalOwner`, `externalOwner`, `startCapture`, and
  `ProfileCapture` (`label`, `owner`, `active`, `stop`, `abort`);
- `CaptureOptions` builders (`pauseWhenInactive`, `writeReport`) for
  programmatic captures;
- live diagnostics: `currentStats()`, `setUnfocusedCapSuspended`,
  `isUnfocusedCapSuspended`;
- integration hooks: `registerClientCommand`/`unregisterClientCommand` for
  top-level local command roots, `addClientTick`/`removeClientTick`, and
  `addProfileListener`/`removeProfileListener`.

Tungsten core owns the `/tungsten ...` command root. Companion mods register
their own top-level roots (for example `/bench ...`) and never depend on
Tungsten internals or mixins.

## Native ABI

`NativeBridge` loads the bundled library once and verifies
`tungsten_health_check() == 0x54554E47` and `tungsten_abi_version() == 1`.

| Export | Purpose |
| --- | --- |
| `tungsten_health_check` | Returns the `TUNG` magic value. |
| `tungsten_abi_version` | Returns ABI revision `1`. |
| `tungsten_current_cpu` | Reports the CPU the calling thread ran on. |
| `tungsten_pin_current_thread` | Applies a CPU affinity set to the calling thread. |
| `tungsten_cull_frustum_batch_avx2` | Tests AABBs against frustum planes using AVX2. |
| `tungsten_aabb_sweep_batch` | Finds earliest swept-AABB hits and box indices. |
| `tungsten_pack_vertices_16b` | Quantizes 12-float vertices into 16 bytes. |
| `tungsten_pack_particles` | Frustum-culls and packs particle billboards. |

The Rust crate is `tungsten_core` with `[lib] name = "core"` and crate type
`cdylib`, producing `libcore.so`. It has 12 unit tests covering the health/ABI
handshake, affinity validation, culling edge cases, collision hits and invalid
arguments, and vertex/particle packing quantization.

## Source layout

- `src/main/java/com/tungsten/platform/` — config, atomic file helper, FFM
  bridge
- `src/main/java/com/tungsten/memory/` — buffer sizing and transient memory
  gates
- `src/main/java/com/tungsten/tick/` — executor thread budget
- `src/main/java/com/tungsten/render/` — render config gates
- `src/main/java/com/tungsten/particles/` — particle budget
- `src/main/java/com/tungsten/gui/` — GUI label constants
- `src/main/java/com/tungsten/profile/` — profiler math, statistics, sessions,
  reports, and HUD metrics
- `src/client/java/com/tungsten/client/` — client entrypoint, helpers, custom
  video screen, `api/`, `command/`, `profile/`, and `mixin/`
- `native/` — Rust crate and tests
- `.cargo/config.toml` — fixed Skylake build target
- `docs/` — hardware dump, Minecraft 26.3 class/signature reconnaissance,
  runtime checklist, and signature audit

## Verification and audit

See [`docs/signature-audit.md`](docs/signature-audit.md) for the mixin target
contracts, FFI export table, and the exact local verification commands and
results. The final JAR was also launched through Prism Launcher on the target
Vulkan laptop: native loading, render-thread affinity, SPIR-V caching, the FPS
HUD (basic and advanced), hotkey capture, and timed `/tungsten profile`
captures were validated with no Mixin errors, and reports contained valid
`summary.json`, `frames.csv`, and `ticks.csv` files. The raw reconnaissance
files in `docs/` are retained as evidence for the audited Minecraft 26.3 and
RenderPearl signatures.

## License

CC0 1.0 Universal. See [`LICENSE`](LICENSE).
