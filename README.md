# NLEE-Engine
**NativeLike Execution Engine** is a modular ARM64-focused companion engine
intended to improve Windows-game execution on Android through measured launch
configuration, profiling, and validation.

> Status: Core foundation + Box64 controller with strict runtime-version gate (0.2.1). No patched Box64, Wine runtime, or complete Winlator APK is included yet.

## Principles
- Keep official Winlator, Wine, and Box64 as the compatibility foundation.
- Do not replace Box64 DynaRec or DynaCache.
- Use per-game validated launch profiles, not global performance switches.
- Never claim a performance gain without repeatable A/B measurements.

## Current Box64 target
- Official Winlator app tree: brunodev85/winlator-app at
  a030f552f452158a2db64fdb32b490fa19c0b48d.
- Bundled Box64 payload: box64-0.4.4.tzst.
- Controller accepts only the 11 DynaRec options exposed by that app's
  box64/env_vars.json.
- Runtime version gate accepts exactly 0.4.4; mismatches must preserve the
  host Winlator preset path. See docs/BOX64_AUDIT.md.

## Layout
- nlee-core/: portable C++17 policy, validation, and Box64 controller.
- android-bridge/: future Android JNI integration.
- box64-controller/: version-aware Box64 launch configuration.
- cpu-profiler/: lightweight profiling interfaces.
- translation-cache/: metadata and policy only; Box64 owns DynaCache.
- benchmark/: benchmark protocol.
- tests/: portable unit tests.
- docs/: architecture and source audits.

## Build
Requires CMake 3.16+ and a C++17 compiler.
```sh
cmake -S . -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build --parallel
ctest --test-dir build --output-on-failure
```
The controller generates and validates a configuration string and exposes a
strict Box64 0.4.4 runtime-version gate. It is not connected to Winlator's
Android process-launch path, and no FPS improvement is claimed.
