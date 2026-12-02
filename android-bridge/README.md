# Android JNI bridge (NLEE 0.3)

This directory contains an optional ARM64 JNI adapter. It is a library
boundary, not a complete Winlator integration or APK.

## Contract

- Native library name: `nlee_jni`.
- Java class: `com.winlator.nlee.NleeNativeBridge`.
- ABI target: `arm64-v8a`.
- Policy IDs: `0=Conservative`, `1=Balanced`, `2=Performance`.
- The version input must be the exact token returned by the pinned Winlator
  `Box64Utils.extractBinVersion(context)`. The audited method extracts the
  token after `Box64 arm64 v` and before the next space.
- `buildEnvironment()` returns an immutable map only if runtime version,
  policy, and generated options validate. It returns `null` on mismatch or
  when the native library is unavailable. Null means leave Winlator's
  existing preset/environment unchanged.

## Build

```sh
cmake -S . -B build-android \
  -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a \
  -DANDROID_PLATFORM=android-24 \
  -DCMAKE_BUILD_TYPE=Release
cmake --build build-android --target nlee_jni --parallel
```

## Winlator host-side integration sequence

This is the required integration contract for the pinned Winlator app, not an
applied patch to that separate repository:

1. Bundle this Java class and package `libnlee_jni.so` for `arm64-v8a`.
2. Before finalizing the launch environment, call
   `NleeNativeBridge.buildEnvironment(Box64Utils.extractBinVersion(context), policyId)`.
3. If the result is non-null, merge its entries into the existing `EnvVars`.
   If null, preserve the existing Winlator preset without modification.
4. Pass the same `EnvVars` to the existing `ProcessHelper.exec()` path.

Do not start a parallel Wine/Box64 launcher or modify a running process.

## Limitations

This bridge does not patch Box64, Wine, DynaRec, or DynaCache, and does not
promise FPS gains. The Java class is not yet wired into Winlator's launch
call site. The APK must be built from the Winlator app source after that
host-side integration.
