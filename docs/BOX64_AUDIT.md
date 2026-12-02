# Box64 compatibility audit — official Winlator

Audit target:
- Repository: brunodev85/winlator
- App submodule: brunodev85/winlator-app
- App tree commit: a030f552f452158a2db64fdb32b490fa19c0b48d
- Box64 payload: app/src/main/assets/box64/box64-0.4.4.tzst
- Target version: 0.4.4
- Supported UI schema: app/src/main/assets/box64/env_vars.json

Verified integration points:
- com.winlator.box64.Box64PresetManager constructs Stability, Conservative,
  Intermediate, and Performance presets.
- com.winlator.box64.Box64Utils extracts the runtime version from the binary.
- com.winlator.container.Container stores a Box64 preset identifier.
- com.winlator.core.EnvVars represents environment variables.
- com.winlator.core.ProcessHelper launches processes with an environment map.

These are existing integration points, not proof that NLEE is integrated.
The Winlator env_vars.json exposes 11 DynaRec settings. Upstream Box64
documentation describes additional settings/values; NLEE intentionally validates
against the narrower schema of this pinned Winlator app.

Rules: Box64 owns DynaRec and DynaCache. Generate settings before process launch.
Never force a key absent from the pinned schema. Keep Conservative as default
until per-game A/B tests justify another policy. Re-audit on app submodule change.

## Runtime version gate (NLEE 0.2.1)
The portable controller exposes `validate_box64_runtime_version()`. It accepts
exactly Box64 0.4.4 and rejects an unknown, older, or newer version. The Android
integration must call this check before applying generated options. On mismatch,
it must leave the existing Winlator preset/environment untouched.

This is a library-level safeguard only. Runtime detection and fallback are not
active in Winlator until the Android launch bridge calls the gate.
