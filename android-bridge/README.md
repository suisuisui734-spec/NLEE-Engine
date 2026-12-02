# Android JNI bridge

This is a small ARM64 JNI boundary for the Box64 policy core. It is not a Box64 binary patch and is not currently injected into the clean Winlator APK.

## Contract

- Native library: `nlee_jni`.
- Java entry point: `com.winlator.nlee.NleeNativeBridge`.
- ABI: `arm64-v8a`.
- Policy IDs: `0=Conservative`, `1=Balanced`, `2=Performance`.
- Unknown or unsupported Box64 versions return no environment overrides.
- A null result means the host must preserve Winlator's original environment.

## Build

```sh
cmake -S . -B build-android \
  -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a \
  -DANDROID_PLATFORM=android-24 \
  -DCMAKE_BUILD_TYPE=Release
cmake --build build-android --target nlee_jni --parallel
```

## Status

The bridge is not connected to the APK launch path. The policy options still require controlled A/B measurement on real Android hardware. Do not describe the library as a performance optimization until measurements demonstrate a repeatable improvement.
