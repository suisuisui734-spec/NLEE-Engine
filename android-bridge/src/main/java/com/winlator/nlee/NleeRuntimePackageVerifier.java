package com.winlator.nlee;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorInputStream;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/** Read-only verifier for optional .tar.zst runtime packages. */
public final class NleeRuntimePackageVerifier {
    private static final int BUFFER_SIZE = 64 * 1024;
    private static final long MAX_ENTRIES = 200000;
    private static final long MAX_ENTRY_BYTES = 16L * 1024L * 1024L * 1024L;
    private static final long MAX_TOTAL_BYTES = 64L * 1024L * 1024L * 1024L;

    public static final class Result {
        public final boolean valid;
        public final String reason;
        public final String actualSha256;

        private Result(boolean valid, String reason, String actualSha256) {
            this.valid = valid;
            this.reason = reason;
            this.actualSha256 = actualSha256;
        }
    }

    private NleeRuntimePackageVerifier() {}

    public static Result verifyTarZst(File archive, String expectedSha256) {
        if (archive == null || !archive.isFile() || !archive.canRead()) {
            return fail("Runtime package is not a readable file", "");
        }
        if (!isDigest(expectedSha256)) {
            return fail("Expected SHA-256 must contain 64 hexadecimal characters", "");
        }

        final String actual;
        try {
            actual = sha256(archive);
        } catch (IOException | NoSuchAlgorithmException error) {
            return fail("Unable to calculate package SHA-256", "");
        }
        if (!actual.equalsIgnoreCase(expectedSha256)) {
            return fail("Runtime package SHA-256 mismatch", actual);
        }

        try {
            inspectTarZst(archive);
            return new Result(true, "SHA-256 and archive structure accepted", actual);
        } catch (IOException | IllegalArgumentException error) {
            return fail("Unsafe or invalid runtime archive: " + error.getMessage(), actual);
        }
    }

    private static void inspectTarZst(File archive) throws IOException {
        NleeArchivePathPolicy pathPolicy = new NleeArchivePathPolicy();
        long entries = 0;
        long totalBytes = 0;
        try (InputStream file = new BufferedInputStream(new FileInputStream(archive), BUFFER_SIZE);
             InputStream zstd = new ZstdCompressorInputStream(file);
             TarArchiveInputStream tar = new TarArchiveInputStream(zstd)) {
            TarArchiveEntry entry;
            while ((entry = tar.getNextTarEntry()) != null) {
                if (++entries > MAX_ENTRIES) throw new IOException("too many archive entries");
                if (!tar.canReadEntryData(entry)) throw new IOException("unsupported TAR entry type");
                if (entry.isSymbolicLink() || entry.isLink()) {
                    throw new IOException("symbolic and hard links are not allowed");
                }
                if (!entry.isDirectory() && !entry.isFile()) {
                    throw new IOException("special filesystem entries are not allowed");
                }

                try {
                    pathPolicy.accept(entry.getName(), entry.isDirectory());
                } catch (IllegalArgumentException invalidPath) {
                    throw new IOException(invalidPath.getMessage(), invalidPath);
                }

                long size = entry.getSize();
                if (size < 0 || (entry.isDirectory() && size != 0)) {
                    throw new IOException("invalid entry size: " + entry.getName());
                }
                if (size > MAX_ENTRY_BYTES) throw new IOException("entry exceeds size limit: " + entry.getName());
                if (size > MAX_TOTAL_BYTES - totalBytes) {
                    throw new IOException("expanded archive exceeds size limit");
                }
                totalBytes += size;
            }
        }
        if (entries == 0) throw new IOException("archive is empty");
    }

    private static String sha256(File file) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[BUFFER_SIZE];
        try (InputStream input = new BufferedInputStream(new FileInputStream(file), BUFFER_SIZE)) {
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        StringBuilder result = new StringBuilder(64);
        for (byte value : digest.digest()) {
            result.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        }
        return result.toString();
    }

    private static boolean isDigest(String value) {
        if (value == null || value.length() != 64) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F'))) return false;
        }
        return true;
    }

    private static Result fail(String reason, String actual) {
        return new Result(false, reason, actual);
    }
}
