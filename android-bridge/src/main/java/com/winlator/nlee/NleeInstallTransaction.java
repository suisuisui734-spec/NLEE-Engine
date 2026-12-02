package com.winlator.nlee;

import java.io.File;
import java.io.IOException;

/** Injectable publication boundary for staged runtime installs. */
public final class NleeInstallTransaction {
    public interface FileOperations {
        void rename(File source, File destination) throws IOException;
        void deleteTree(File target) throws IOException;
    }
    private NleeInstallTransaction() {}
    public static void publishAndActivate(File staging, File destination, File pointerTemp,
            File activePointer, FileOperations operations) throws IOException {
        if (staging == null || destination == null || pointerTemp == null
                || activePointer == null || operations == null) {
            throw new IOException("Invalid runtime publication transaction");
        }
        operations.rename(staging, destination);
        try {
            operations.rename(pointerTemp, activePointer);
        } catch (IOException activationFailure) {
            try { operations.deleteTree(destination); }
            catch (IOException cleanupFailure) { activationFailure.addSuppressed(cleanupFailure); }
            throw new IOException("Runtime activation failed; previous runtime retained", activationFailure);
        }
    }
}
