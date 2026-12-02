package com.winlator.nlee;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Optional NLEE JNI bridge. A null result means NLEE is unavailable or the
 * Box64 runtime/profile was rejected; callers must preserve Winlator settings.
 */
public final class NleeNativeBridge {
    private static volatile boolean loadAttempted;
    private static volatile boolean libraryLoaded;

    private NleeNativeBridge() {}

    private static native String nativeBuildEnvironment(String detectedVersion, int cpuPolicy);

    private static boolean ensureLibraryLoaded() {
        if (!loadAttempted) {
            synchronized (NleeNativeBridge.class) {
                if (!loadAttempted) {
                    try {
                        System.loadLibrary("nlee_jni");
                        libraryLoaded = true;
                    } catch (UnsatisfiedLinkError | SecurityException ignored) {
                        libraryLoaded = false;
                    } finally {
                        loadAttempted = true;
                    }
                }
            }
        }
        return libraryLoaded;
    }

    /**
     * @param detectedVersion exact token from Box64Utils.extractBinVersion()
     * @param cpuPolicy 0=Conservative, 1=Balanced, 2=Performance
     * @return immutable environment map, or null when NLEE must not be applied
     */
    public static Map<String, String> buildEnvironment(String detectedVersion, int cpuPolicy) {
        if (detectedVersion == null || !ensureLibraryLoaded()) return null;
        final String payload;
        try {
            payload = nativeBuildEnvironment(detectedVersion, cpuPolicy);
        } catch (UnsatisfiedLinkError | RuntimeException ignored) {
            return null;
        }
        if (payload == null || payload.isEmpty()) return null;

        Map<String, String> result = new LinkedHashMap<>();
        for (String line : payload.split("\\n")) {
            int separator = line.indexOf('=');
            if (separator <= 0 || separator == line.length() - 1) return null;
            String key = line.substring(0, separator);
            String value = line.substring(separator + 1);
            if (result.put(key, value) != null) return null;
        }
        return Collections.unmodifiableMap(result);
    }
}
