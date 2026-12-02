package com.winlator.nlee;

import java.io.File;
import java.io.IOException;

/** Removes only old, installer-owned temporary artifacts after interrupted installs. */
public final class NleeInstallRecovery {
    public static final long DEFAULT_STALE_AGE_MILLIS = 24L * 60L * 60L * 1000L;

    public interface FileOperations {
        File[] children(File directory);
        boolean exists(File file);
        boolean isDirectory(File file);
        boolean isSymlink(File file);
        long lastModified(File file);
        void deleteTree(File file) throws IOException;
    }

    private NleeInstallRecovery() {}

    public static int cleanup(File store, FileOperations operations, long nowMillis,
            long staleAgeMillis) throws IOException {
        if (store == null || operations == null || staleAgeMillis < 0) {
            throw new IOException("Invalid interrupted-install recovery request");
        }
        if (!operations.exists(store) || operations.isSymlink(store)
                || !operations.isDirectory(store)) return 0;

        int removed = 0;
        File[] storeChildren = operations.children(store);
        if (storeChildren == null) return 0;
        for (File child : storeChildren) {
            String name = child.getName();
            if (name.startsWith(".package-") && name.endsWith(".tar.zst")) {
                if (isStale(child, operations, nowMillis, staleAgeMillis)) {
                    operations.deleteTree(child);
                    removed++;
                }
                continue;
            }
            if (!isSafeComponentName(name) || operations.isSymlink(child)
                    || !operations.isDirectory(child)) continue;

            File[] componentChildren = operations.children(child);
            if (componentChildren == null) continue;
            for (File temporary : componentChildren) {
                String tempName = temporary.getName();
                if (!(tempName.startsWith(".staging-") || tempName.startsWith(".active-"))) continue;
                if (isStale(temporary, operations, nowMillis, staleAgeMillis)) {
                    operations.deleteTree(temporary);
                    removed++;
                }
            }
        }
        return removed;
    }

    private static boolean isStale(File file, FileOperations operations,
            long nowMillis, long staleAgeMillis) {
        if (!operations.exists(file) || operations.isSymlink(file)) return false;
        long modified = operations.lastModified(file);
        if (modified <= 0 || modified > nowMillis) return false;
        return nowMillis - modified >= staleAgeMillis;
    }

    private static boolean isSafeComponentName(String name) {
        return "box64".equals(name) || "wine".equals(name) || "glibc".equals(name)
                || "dxvk".equals(name) || "vkd3d".equals(name)
                || "graphics-driver".equals(name);
    }
}
