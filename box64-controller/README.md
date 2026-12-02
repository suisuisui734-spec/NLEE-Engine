# Box64 controller — milestone 0.2
Pinned to the official Winlator app tree commit a030f552f452158a2db64fdb32b490fa19c0b48d.
- Bundled asset: app/src/main/assets/box64/box64-0.4.4.tzst
- Target Box64 version: 0.4.4
- Supported option schema: app/src/main/assets/box64/env_vars.json
- Existing preset source: com/winlator/box64/Box64PresetManager.java

Conservative mirrors Winlator's built-in Conservative preset. Balanced mirrors
Intermediate. Performance mirrors Performance. The controller emits only the
11 settings exposed by that app schema and rejects unknown keys, unsupported
values, duplicates, and invalid execution profiles.

This module currently generates and validates a launch configuration string.
It is not yet connected to Winlator's Java/JNI process launch path. Do not
apply it to a different Box64 build without checking that build's schema.
Performance policy is not a promise of higher FPS; benchmark each title.
