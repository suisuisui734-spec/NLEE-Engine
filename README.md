# NLEE Engine

Minimal ARM64 Box64 policy core.

The active scope is intentionally limited to:
- execution profile validation;
- Box64 0.4.4 compatibility gating;
- Box64 environment-option validation;
- JNI adapter for Android ARM64.

Runtime package installation, archive processing, ELF diagnostics, dependency scanning, and dry-run launch resolution were removed because they were not connected to the live Winlator execution path and did not improve game performance.

No FPS or native-performance improvement is claimed. Changes must be benchmarked on real Android hardware before being promoted.
