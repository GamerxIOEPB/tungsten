# Tungsten runtime checklist

Use this checklist on the target laptop (i5-7200U, GeForce 920MX, 6 GB RAM)
after building or downloading `tungsten-1.0.0.jar` from CI. The local build
audit covered compilation, native unit tests, FFM behavior, and bytecode
metadata; this checklist covers the in-game checks that require a Vulkan
window and a real Minecraft session.

## 1. Preflight

- [ ] Confirm 64-bit Java 25: `java -version`.
- [ ] Confirm Fabric Loader 0.20.1 or newer and Minecraft 26.3 are selected.
- [ ] Confirm the CPU exposes AVX2 and FMA: `grep -m1 flags /proc/cpuinfo`.
- [ ] Confirm a working Vulkan device: `vulkaninfo --summary`.
- [ ] Confirm `mods/` contains `tungsten-1.0.0.jar` and no duplicate tungsten
      JAR.
- [ ] If the launcher does not already pass it, add
      `--enable-native-access=ALL-UNNAMED` to the JVM arguments.
- [ ] Confirm the JAR bundles the native library:
      `unzip -l mods/tungsten-1.0.0.jar | grep natives/libcore.so`.
- [ ] Record the JAR hash for comparison with the CI artifact if desired:
      `sha256sum mods/tungsten-1.0.0.jar`.

## 2. First launch and native handshake

- [ ] Launch the game and wait for the title screen.
- [ ] Confirm the log contains
      `Loaded Tungsten native core (abi 1, ... bytes, sha256 ...)`.
- [ ] Confirm the log contains `Tungsten client initialized` with
      `native=available`.
- [ ] Confirm there is no `Tungsten native core unavailable` warning.
- [ ] Confirm no restricted-method warning mentions `System.load`; if it does,
      add `--enable-native-access=ALL-UNNAMED` to the launcher JVM arguments
      and relaunch.
- [ ] Confirm `config/tungsten.json` exists and contains the expected default
      fields.

## 3. Custom video settings screen

- [ ] Open **Options → Video**.
- [ ] Confirm the screen title is **Tungsten Video Settings** and the
      **Tungsten Performance** section is present.
- [ ] Confirm every toggle and slider renders without overlap at the default
      and maximum GUI scale:
      - master enabled;
      - unfocused FPS toggle and 1–260 slider;
      - thread budget toggle and 1–64 slider;
      - CPU affinity toggle, render CPU 0–63 slider, and worker CPU preset
        button;
      - dynamic buffer presize/growth toggles and their sliders;
      - transient block toggle and power-of-two 4096–16777216 slider;
      - pipeline cache and SPIR-V cache toggles;
      - swapchain tuning toggle, 2–4 image slider, mailbox toggle;
      - OIT toggle;
      - debug overlay width cache toggle;
      - native culling, collision, vertex packing, and particle packing
        toggles;
      - particle cap toggle and 64–16384 slider;
      - FPS in HUD toggle, Advanced FPS view toggle, and profile hotkey
        control (`F1`–`F12` or `OFF`).
- [ ] With FPS in HUD OFF, confirm Advanced FPS view is inactive/greyed out;
      turning FPS in HUD ON re-enables it.
- [ ] Change several values, close the screen, and confirm the new values are
      written to `config/tungsten.json` with no `.tmp-*` file left behind,
      including `fpsHudEnabled`, `fpsHudAdvanced`, and `profileHotkey`.
- [ ] Restart Minecraft and confirm the values persist and appear in the GUI.
- [ ] Set `enabled` to OFF, close the screen, and confirm the config saves
      `"enabled": false`; re-enable it afterward.

## 4. Vulkan optimization checks

Run these on the target Vulkan backend with `enabled` ON.

- [ ] **Unfocused FPS cap:** set the limit to a visibly low value (for example
      5), switch focus away from the window, and confirm the FPS readout drops
      to the cap; refocusing restores normal framerate.
- [ ] **Thread budget:** set max background threads to 1 or 2, restart, and
      confirm chunk/worker activity still functions while thread counts stay
      within the configured cap (for example via the Java process view or
      debug screen).
- [ ] **CPU affinity:** check the log for `Pinned render thread to CPU <n>`.
      On Linux, inspect the render thread with `taskset -pc <tid>` or
      `ps -T -p <pid> -o spid,psr,comm` and confirm it stays on the configured
      render CPU. Changing a CPU setting in the GUI should allow one new pin
      attempt after the next render frame.
- [ ] **Dynamic buffers:** move through dense terrain and change render
      distance to exercise buffer growth; confirm no startup/gameplay crashes
      and no visual corruption on blocks, entities, or particles.
- [ ] **Transient memory:** verify gameplay and UI rendering remain stable
      with the default 262144-byte block setting; optionally test 131072 and
      524288 and confirm both load cleanly.
- [ ] **Pipeline cache:** after a clean game exit, confirm
      `tungsten_cache/pipeline_cache.bin` exists, is non-empty, and has no
      `.tmp-*` sibling. Relaunch and confirm second startup does not log cache
      errors.
- [ ] **SPIR-V cache:** after shaders compile, confirm
      `tungsten_cache/spirv/` contains `.spv` files and no `.tmp-*` files;
      relaunch and confirm shaders load without compilation errors.
- [ ] **Swapchain:** enter fullscreen, leave fullscreen, resize the window,
      and confirm no swapchain creation errors or black frames. Test both
      `preferMailbox` ON and OFF.
- [ ] **OIT:** with `disableOit` ON, confirm translucent blocks/entities render
      acceptably for normal play; toggle OFF if a visual regression appears.
- [ ] **Debug overlay:** open F3, leave it open for several minutes, and
      confirm debug text stays correct and readable without stale widths.
- [ ] **Native culling:** fly or walk quickly past dense entities; confirm
      entities render consistently at screen edges and do not pop out visibly
      early. Toggle OFF if any visual mismatch appears.
- [ ] **Particle cap:** spawn or trigger dense particles (for example rain,
      explosions, or torches) and confirm gameplay remains responsive and the
      configured cap is enforced without crashes. Higher caps allow more
      particles.
- [ ] **Particle/vertex packing helpers:** these expose gated native providers
      with vanilla fallback and are covered by the behavior harness; if
      another integration calls them in your setup, verify entities and
      particles render normally.

## 5. FPS HUD and profiler checks

These diagnostics should work regardless of the Vulkan backend gate and the
master `enabled` switch.

- [ ] In a loaded world with crosshair/HUD visible and no screen open, confirm
      the top-right HUD displays `FPS: <number>` (or `--` briefly after world
      load). The HUD disappears when the HUD is hidden (F1 or GUI scale/HUD
      option), while a screen is open, or outside a world.
- [ ] Enable **Advanced FPS view**, wait until enough samples accumulate, and
      confirm the HUD adds `1% low: <number>  10% low: <number>` (or `--`
      until at least 100 samples exist). Values update roughly four times per
      second.
- [ ] Disable **FPS in HUD** and confirm the entire overlay disappears.
- [ ] Press the configured profile hotkey (default `F9`) and confirm chat
      reports profiling started, the HUD shows
      `REC <mm:ss> profile`, and pressing the hotkey again stops the capture
      and announces a summary plus report path.
- [ ] Start a timed capture with `/tungsten profile start 10s test` and confirm
      it stops after 10 seconds of active time (not wall time spent paused or
      unfocused). While the game is paused/unfocused, confirm the HUD shows
      `REC ... (paused)` and active elapsed time stops advancing.
- [ ] Run `/tungsten profile status` during a capture and confirm it reports
      owner, active duration, frames, target/paused state, and integrated or
      remote TPS status.
- [ ] Run `/tungsten profile list` and `/tungsten profile last` and confirm
      they list and summarize saved reports.
- [ ] Confirm the report directory
      `tungsten_cache/profiles/<UTC timestamp>-<label>/` contains
      `summary.json`, `frames.csv`, and `ticks.csv`, with no `.tmp-*`
      leftovers. Confirm `summary.json` includes metrics, stutter counts,
      `low_confidence`/`low_confidence_reasons`, `context`, and `config`.
- [ ] Verify a short capture (<5 s, <100 frames) is marked low confidence,
      and a capture on a remote server marks TPS unavailable.
- [ ] On a confirmed non-Vulkan backend, confirm the FPS HUD and profiler
      still work while all optimization toggles remain neutral.

## 6. Failure and neutral-backend checks

These checks verify the safe fallback paths.

- [ ] **Non-Vulkan backend:** launch with a confirmed non-Vulkan render
      backend if your setup exposes one. Confirm exactly one warning containing
      `Confirmed non-Vulkan render backend` is logged, the video screen shows
      the non-Vulkan notice, and all optimization gates remain neutral with no
      native culling/collision/particle changes applied.
- [ ] **Corrupt config:** with the game closed, replace
      `config/tungsten.json` with invalid JSON. Launch and confirm a
      `Could not read ... using defaults` warning, default values in the GUI,
      and no crash. Fix the file through the GUI or delete it before normal
      play.
- [ ] **Missing native library:** on a copy of the JAR, remove
      `natives/libcore.so` and launch. Confirm a single
      `Tungsten native core unavailable` warning and that vanilla behavior
      continues. Restore the real JAR afterward.
- [ ] **Offline caches:** delete `tungsten_cache/` while the game is closed,
      relaunch, and confirm the directory and caches are recreated cleanly.

## 7. Resource and stability checkpoint

- [ ] Play for at least 10 minutes with default settings, including world
      load, chunk travel, mobs, particles, debug overlay, and a window resize.
- [ ] Confirm no crash report, no repeated warning spam, and no stale
      `.tmp-*` files next to config or cache files.
- [ ] On the 6 GB laptop, monitor memory while adjusting render distance and
      cap background threads if needed; CPU affinity and thread budget are the
      primary levers exposed by the GUI.
- [ ] Record GPU/backend details and any failing checklist item with the
      corresponding log excerpt before changing settings.
