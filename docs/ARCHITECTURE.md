# NLEE architecture

Winlator remains the application and runtime host. Box64 translates x86_64 guest code to ARM64; Wine provides Windows compatibility. NLEE is a small policy adapter and does not replace either component.

## Current scope

1. Validate an execution profile.
2. Reject Box64 versions that have not been audited.
3. Validate the Box64 options before returning them through JNI.
4. Preserve Winlator's original settings when NLEE is unavailable.

## Performance gate

The current policy adapter is not evidence of a performance improvement. Do not enable aggressive options or claim faster execution until each option is verified against the exact Box64 source revision and repeatable A/B benchmarks are collected on the target Android device.
