# NLEE architecture

## Execution chain
Android UI / Winlator launcher -> JNI bridge -> NLEE portable core -> existing Winlator launch path -> Box64 -> Wine -> Windows game.

NLEE is a policy and measurement layer, not a replacement for Wine or Box64.

## CPU-first strategy
1. Identify the exact Box64 revision and supported options.
2. Define conservative per-game profiles.
3. Pass validated settings at process launch through Winlator's existing mechanism.
4. Measure CPU time, frame pacing, memory, stability, and thermal behavior.
5. Promote a setting only when repeated A/B tests support it.

## Android constraints
On ordinary unrooted Android, CPU frequency and arbitrary thread affinity are not generally under application control. Thermal state can be observed through supported APIs. Avoid aggressive RAM-cleaning claims or privileged scheduler assumptions.

## Integration gate
Do not connect this scaffold to an APK until the target official Winlator source revision and native build configuration have been inspected. Keep Wine runtime packaging and Box64 binaries owned by the Winlator build to avoid duplicate payloads.
