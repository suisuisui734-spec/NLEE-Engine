package com.winlator.nlee;

import java.io.IOException;

/** Overflow-safe storage and expansion budget checks shared by installer code and JVM tests. */
public final class NleeStorageBudgetPolicy {
    private NleeStorageBudgetPolicy() {}

    public static void requireAvailable(long availableBytes, long nextBytes, long reserveBytes)
            throws IOException {
        if (availableBytes < 0 || nextBytes < 0 || reserveBytes < 0
                || nextBytes > availableBytes || reserveBytes > availableBytes - nextBytes) {
            throw new IOException("Insufficient free storage for runtime package");
        }
    }

    public static long addExpandedBytes(long currentBytes, long nextBytes, long maximumBytes)
            throws IOException {
        if (currentBytes < 0 || nextBytes < 0 || maximumBytes < 0
                || currentBytes > maximumBytes || nextBytes > maximumBytes - currentBytes) {
            throw new IOException("Runtime package expansion limit exceeded");
        }
        return currentBytes + nextBytes;
    }
}
