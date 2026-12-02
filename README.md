# NLEE-Engine

**NativeLike Execution Engine** is a modular ARM64-focused companion engine intended to improve Windows-game execution on Android through measured launch configuration, profiling, and validation.

> Status: Foundation scaffold (0.1). This repository does not yet contain a patched Box64, Wine runtime, or a complete Winlator APK.

## Principles
- Keep official Winlator, Wine, and Box64 as the compatibility foundation.
- Do not duplicate or replace Box64's dynamic recompiler.
- Start with CPU/Box64 launch-policy management and reproducible benchmarks.
- Prefer per-game validated settings over global performance switches.
- Never claim a performance gain without repeatable A/B measurements.

## Layout
- `nlee-core/`: portable C++17 policy and validation core.
- `android-bridge/`: future Android JNI integration.
- `box64-controller/`: version-aware Box64 launch configuration.
- `cpu-profiler/`: lightweight profiling interfaces.
- `translation-cache/`: metadata and policy only; Box64 owns DynaCache.
- `benchmark/`: benchmark protocol.
- `tests/`: portable unit tests.
- `docs/`: architecture notes.

## Build
Requires CMake 3.16+ and a C++17 compiler.

```sh
cmake -S . -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build --parallel
ctest --test-dir build --output-on-failure
```

The initial core does not set Box64 variables automatically. Each option must be checked against the exact Box64 revision bundled by the target Winlator source.

## Next milestone
Audit the exact official Winlator source revision, Gradle/NDK setup, Box64 version, and supported environment options before connecting this core to an APK.
