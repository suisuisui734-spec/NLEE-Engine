# Android JNI bridge

Planned integration boundary; not yet wired into a Winlator APK. Before integration, inspect the exact app module, namespace, NDK/CMake versions, ABI filters, and native library loading path. The bridge must call Winlator's existing launch path rather than starting a parallel Wine/Box64 launcher.

Initial target ABI: `arm64-v8a`.
