# NLEE Engine — Winlator Mali

NLEE Engine is the ARM64 optimization and integration layer for a **separate Winlator-based Windows-game runtime**. The target device class is MediaTek + Mali; the initial validation target is Helio G100 / Mali-G57 MC2.

This repository is not a complete Winlator distribution. Wine, Box64, DXVK, VKD3D-Proton, and Vulkan drivers remain external runtime components unless their source and build integration are explicitly added and tested here.

## Architecture

The codebase is organized by responsibility:

- `android/` — Android app/JNI boundary and device capability discovery.
- `core/` — architecture-neutral configuration, validation, and policy.
- `cpu/box64/` — Box64 compatibility gates and CPU-side tuning.
- `runtime/wine/` — Wine runtime selection and prefix integration boundary.
- `graphics/vulkan/` — Vulkan capability discovery; no vendor-driver replacement.
- `graphics/dxvk/` — DXVK and VKD3D-Proton integration boundary.
- `performance/` — frame-time sampling, frame pacing policy, and benchmark data.
- `tests/` — host-side unit tests and Android integration tests.
- `docs/` — architecture, build, and validation notes.

See [Architecture and migration plan](docs/ARCHITECTURE.md).

## Performance rules

1. Prefer measured changes over guessed device-specific flags.
2. Keep Mali and Adreno code paths separated; do not ship Adreno-only components in the Mali target.
3. Keep Wine, Box64, DXVK, and VKD3D-Proton versions explicit and reproducible.
4. Track average FPS together with frame-time percentiles, stutter count, memory use, and thermal state.
5. Do not claim native-equivalent performance without repeatable device benchmarks.

## Current status

The existing Box64 policy/JNI code is a foundation, not a completed Winlator integration. The architecture document records the intended module boundaries and the order for migrating existing code. A folder or interface is not evidence that the corresponding runtime is integrated.

## Target

- Android: `arm64-v8a`
- SoC family: MediaTek
- GPU family: ARM Mali
- Initial device validation: Helio G100 / Mali-G57 MC2
