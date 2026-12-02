package com.winlator.nlee;

import android.content.Context;
import android.os.StatFs;
import android.system.Os;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorInputStream;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Staged installer for optional TAR.ZST runtimes.
 *
 * The archive is copied into app-private storage, hashed and verified there,
 * then extracted into a fresh staging directory. The previous active runtime
 * is not touched until the staged directory is complete. Activation is an
 * atomic rename of a small pointer file on the same filesystem.
 */
public final class NleeRuntimeInstaller {
    private static final int BUFFER_SIZE = 64 * 1024;
    private static final long MAX_ENTRIES = 200000;
    private static final long MAX_ENTRY_BYTES = 16L * 1024L * 1024L * 1024L;
    private static final long MAX_TOTAL_BYTES = 64L * 1024L * 1024L * 1024L;
    private static final long MAX_COMPRESSED_ARCHIVE_BYTES = 16L * 1024L * 1024L * 1024L;
    private static final long STORAGE_RESERVE_BYTES = 64L * 1024L * 1024L;

    public static final class Result {
        public final boolean installed;
        public final String message;
        public final File runtimeDirectory;

        private Result(boolean installed, String message, File runtimeDirectory) {
            this.installed = installed;
            this.message = message;
            this.runtimeDirectory = runtimeDirectory;
        }
    }

    private NleeRuntimeInstaller() {}

    /**
     * Installs a manually selected package. componentId/version/abi/dependencies
     * must come from trusted package metadata; archive contents are untrusted.
     * No container files or active Winlator rootfs paths are modified.
     */
    public static Result installTarZst(Context context, File selectedArchive,
            String expectedSha256, String componentId, String version, String abi,
            String targetAbi, List<String> dependencies) {
        if (context == null || !validToken(componentId) || !validToken(version)) {
            return fail("Invalid runtime identity");
        }
        if (!("arm64-v8a".equals(abi) || "any".equals(abi))
                || !"arm64-v8a".equals(targetAbi) || !("any".equals(abi) || abi.equals(targetAbi))) {
            return fail("Runtime ABI is incompatible with this ARM64 device");
        }
        if (!validComponent(componentId)) return fail("Unsupported runtime component");
        if ("box64".equals(componentId) && !"0.4.4".equals(version)) {
            return fail("NLEE currently accepts only the audited Box64 0.4.4 runtime");
        }
        if (dependencies == null) return fail("Runtime dependency metadata is missing");

        File store = new File(context.getFilesDir(), "nlee-runtimes");
        File componentDir = new File(store, componentId);
        File snapshot = new File(store, ".package-" + UUID.randomUUID() + ".tar.zst");
        File staging = new File(componentDir, ".staging-" + UUID.randomUUID());
        File destination = new File(componentDir, version);
        File activePointer = new File(componentDir, "active");
        File pointerTemp = new File(componentDir, ".active-" + UUID.randomUUID());

        try {
            ensureDirectory(store);
            ensureDirectory(componentDir);
            recoverStaleArtifacts(store);
            validateDependencies(store, dependencies, componentId);
            if (destination.exists()) return fail("This runtime version is already installed");

            copyAndHash(selectedArchive, snapshot, expectedSha256);
            NleeRuntimePackageVerifier.Result verification =
                    NleeRuntimePackageVerifier.verifyTarZst(snapshot, expectedSha256);
            if (!verification.valid) return fail(verification.reason);

            ensureDirectory(staging);
            extractVerified(snapshot, staging);
            if ("box64".equals(componentId)) {
                NleeBox64RuntimeLayout.Result layout = NleeBox64RuntimeLayout.inspect(staging);
                if (!layout.valid) throw new IOException("Invalid Box64 package: " + layout.reason);
            }
            writeSynced(pointerTemp, version + "\n");

            // Keep the old active pointer intact until the new version directory
            // is fully extracted and atomically published.
            NleeInstallTransaction.publishAndActivate(staging, destination,
                    pointerTemp, activePointer, new NleeInstallTransaction.FileOperations() {
                        @Override public void rename(File source, File target) throws IOException {
                            try {
                                Os.rename(source.getAbsolutePath(), target.getAbsolutePath());
                            } catch (android.system.ErrnoException error) {
                                throw new IOException("Atomic runtime rename failed", error);
                            }
                        }
                        @Override public void deleteTree(File target) {
                            NleeRuntimeInstaller.deleteTree(target);
                        }
                    });
            return new Result(true, "Runtime installed and activated", destination);
        } catch (Exception error) {
            deleteTree(staging);
            deleteTree(pointerTemp);
            return fail(error.getMessage() == null ? "Runtime installation failed" : error.getMessage());
        } finally {
            deleteTree(snapshot);
        }
    }

    /** Returns the active installed version, or an empty string when none is active. */
    public static String getActiveVersion(Context context, String componentId) {
        if (context == null || !validComponent(componentId)) return "";
        File componentDir = new File(new File(context.getFilesDir(), "nlee-runtimes"), componentId);
        File pointer = new File(componentDir, "active");
        try {
            if (isSymlinkNoFollow(pointer) || !pointer.isFile()) return "";
            String version = readSmallText(pointer).trim();
            File selected = new File(componentDir, version);
            if (!validToken(version) || isSymlinkNoFollow(selected) || !selected.isDirectory()) return "";
            return version;
        } catch (IOException error) {
            return "";
        }
    }

    /** Lists valid installed version directories without following symbolic links. */
    public static List<String> getInstalledVersions(Context context, String componentId) {
        java.util.ArrayList<String> versions = new java.util.ArrayList<>();
        if (context == null || !validComponent(componentId)) return versions;
        File componentDir = new File(new File(context.getFilesDir(), "nlee-runtimes"), componentId);
        if (isSymlinkNoFollow(componentDir) || !componentDir.isDirectory()) return versions;
        File[] entries = componentDir.listFiles();
        if (entries == null) return versions;
        for (File entry : entries) {
            String name = entry.getName();
            if (validToken(name) && !isSymlinkNoFollow(entry) && entry.isDirectory()) {
                versions.add(name);
            }
        }
        java.util.Collections.sort(versions);
        return versions;
    }

    /**
     * Atomically switches the NLEE package-store pointer to an already installed
     * version. This does not alter a Winlator container or its active rootfs.
     */
    public static Result activateInstalledVersion(Context context, String componentId, String version) {
        if (context == null || !validComponent(componentId) || !validToken(version)) {
            return fail("Invalid runtime selection");
        }
        File componentDir = new File(new File(context.getFilesDir(), "nlee-runtimes"), componentId);
        File target = new File(componentDir, version);
        File activePointer = new File(componentDir, "active");
        File pointerTemp = new File(componentDir, ".active-" + UUID.randomUUID());
        try {
            if (isSymlinkNoFollow(componentDir) || !componentDir.isDirectory()
                    || isSymlinkNoFollow(target) || !target.isDirectory()) {
                return fail("Selected runtime version is not installed");
            }
            writeSynced(pointerTemp, version + "\n");
            Os.rename(pointerTemp.getAbsolutePath(), activePointer.getAbsolutePath());
            return new Result(true, "NLEE runtime selection updated", target);
        } catch (Exception error) {
            deleteTree(pointerTemp);
            return fail(error.getMessage() == null ? "Unable to update runtime selection" : error.getMessage());
        }
    }

    private static void recoverStaleArtifacts(File store) throws IOException {
        NleeInstallRecovery.cleanup(store, new NleeInstallRecovery.FileOperations() {
            @Override public File[] children(File directory) { return directory.listFiles(); }
            @Override public boolean exists(File file) { return file.exists(); }
            @Override public boolean isDirectory(File file) { return file.isDirectory(); }
            @Override public boolean isSymlink(File file) { return isSymlinkNoFollow(file); }
            @Override public long lastModified(File file) { return file.lastModified(); }
            @Override public void deleteTree(File file) throws IOException {
                if (isSymlinkNoFollow(file)) {
                    if (!file.delete()) throw new IOException("Unable to remove stale symlink artifact");
                    return;
                }
                File[] children = file.isDirectory() ? file.listFiles() : null;
                if (children != null) for (File child : children) deleteTree(child);
                if (file.exists() && !file.delete()) throw new IOException("Unable to remove stale install artifact");
            }
        }, System.currentTimeMillis(), NleeInstallRecovery.DEFAULT_STALE_AGE_MILLIS);
    }

    private static void validateDependencies(File store, List<String> dependencies,
            String componentId) throws IOException {
        Set<String> seen = new HashSet<>();
        for (String dependency : dependencies) {
            if (!validComponent(dependency) || dependency.equals(componentId)
                    || !seen.add(dependency)) {
                throw new IOException("Invalid runtime dependency metadata");
            }
            File dependencyDir = new File(store, dependency);
            File active = new File(dependencyDir, "active");
            if (isSymlinkNoFollow(dependencyDir) || !dependencyDir.isDirectory()
                    || isSymlinkNoFollow(active) || !active.isFile()) {
                throw new IOException("Missing or unsafe dependency: " + dependency);
            }
            String selected = readSmallText(active).trim();
            File selectedDir = new File(dependencyDir, selected);
            if (!validToken(selected) || isSymlinkNoFollow(selectedDir)
                    || !selectedDir.isDirectory()) {
                throw new IOException("Dependency is not safely installed: " + dependency);
            }
        }
    }

    private static void copyAndHash(File source, File snapshot, String expected)
            throws Exception {
        if (source == null || !source.isFile() || !source.canRead()
                || expected == null || !expected.matches("(?i)[0-9a-f]{64}")) {
            throw new IOException("Select a readable package and provide its SHA-256");
        }
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[BUFFER_SIZE];
        long copied = 0;
        StatFs storage = new StatFs(snapshot.getParentFile().getAbsolutePath());
        try (InputStream in = new BufferedInputStream(new FileInputStream(source), BUFFER_SIZE);
             FileOutputStream raw = new FileOutputStream(snapshot);
             BufferedOutputStream out = new BufferedOutputStream(raw, BUFFER_SIZE)) {
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (count > MAX_COMPRESSED_ARCHIVE_BYTES - copied) {
                    throw new IOException("Compressed runtime package exceeds size limit");
                }
                NleeStorageBudgetPolicy.requireAvailable(
                        storage.getAvailableBytes(), count, STORAGE_RESERVE_BYTES);
                digest.update(buffer, 0, count);
                out.write(buffer, 0, count);
                copied += count;
            }
            out.flush();
            raw.getFD().sync();
        }
        if (!hex(digest.digest()).equalsIgnoreCase(expected)) {
            throw new IOException("Package SHA-256 mismatch");
        }
    }

    private static void extractVerified(File archive, File staging) throws Exception {
        String root = staging.getCanonicalPath() + File.separator;
        Set<String> paths = new HashSet<>();
        long entries = 0;
        long total = 0;
        try (InputStream file = new BufferedInputStream(new FileInputStream(archive), BUFFER_SIZE);
             InputStream zstd = new ZstdCompressorInputStream(file);
             TarArchiveInputStream tar = new TarArchiveInputStream(zstd)) {
            TarArchiveEntry entry;
            byte[] buffer = new byte[BUFFER_SIZE];
            while ((entry = tar.getNextTarEntry()) != null) {
                if (++entries > MAX_ENTRIES || !tar.canReadEntryData(entry)
                        || entry.isSymbolicLink() || entry.isLink()
                        || (!entry.isDirectory() && !entry.isFile())) {
                    throw new IOException("Unsupported or unsafe TAR entry");
                }
                String name = entry.getName();
                validateEntryPath(name, entry.isDirectory());
                String key = name.toLowerCase(Locale.ROOT);
                if (key.endsWith("/")) key = key.substring(0, key.length() - 1);
                if (!paths.add(key)) throw new IOException("Duplicate archive path: " + name);

                long size = entry.getSize();
                if (size < 0 || size > MAX_ENTRY_BYTES
                        || (entry.isDirectory() && size != 0)) {
                    throw new IOException("Archive size limit or entry size violation");
                }
                total = NleeStorageBudgetPolicy.addExpandedBytes(total, size, MAX_TOTAL_BYTES);
                checkAvailableSpace(staging, size);

                File output = new File(staging, name);
                String canonical = output.getCanonicalPath();
                if (!canonical.startsWith(root)) throw new IOException("Archive path escapes staging directory");
                if (entry.isDirectory()) {
                    ensureSafeDirectories(staging, output);
                    continue;
                }

                File parent = output.getParentFile();
                ensureSafeDirectories(staging, parent);
                try (FileOutputStream raw = new FileOutputStream(output);
                     BufferedOutputStream out = new BufferedOutputStream(raw, BUFFER_SIZE)) {
                    long remaining = size;
                    while (remaining > 0) {
                        int count = tar.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                        if (count < 0) throw new IOException("Truncated TAR entry: " + name);
                        out.write(buffer, 0, count);
                        remaining -= count;
                    }
                    out.flush();
                    raw.getFD().sync();
                }
                int mode = entry.getMode() & 0777; // discard setuid/setgid/sticky bits
                output.setReadable((mode & 0444) != 0, false);
                output.setWritable((mode & 0222) != 0, true);
                output.setExecutable((mode & 0111) != 0, false);
            }
        }
        if (entries == 0) throw new IOException("Runtime archive is empty");
    }

    private static void validateEntryPath(String path, boolean directory) throws IOException {
        if (path == null || path.isEmpty()
                || path.getBytes(StandardCharsets.UTF_8).length > 4096
                || path.startsWith("/") || path.indexOf('\\') >= 0
                || path.indexOf(':') >= 0 || path.indexOf('\0') >= 0
                || path.contains("//") || directory != path.endsWith("/")) {
            throw new IOException("Invalid archive path");
        }
        String[] parts = path.split("/", -1);
        int count = directory ? parts.length - 1 : parts.length;
        for (int i = 0; i < count; i++) {
            String part = parts[i];
            if (part.isEmpty() || ".".equals(part) || "..".equals(part)) {
                throw new IOException("Archive path traversal rejected");
            }
            for (int j = 0; j < part.length(); j++) {
                char c = part.charAt(j);
                if (c < 0x20 || c == 0x7f) throw new IOException("Control character in archive path");
            }
        }
    }

    private static void ensureSafeDirectories(File root, File target) throws IOException {
        NleeSafeDirectoryTree.ensure(root, target, new NleeSafeDirectoryTree.FileOperations() {
            @Override public boolean exists(File path) { return path.exists(); }
            @Override public boolean isDirectory(File path) { return path.isDirectory(); }
            @Override public boolean isSymlink(File path) { return isSymlinkNoFollow(path); }
            @Override public boolean mkdir(File path) { return path.mkdir(); }
        });
    }

    private static void checkAvailableSpace(File directory, long nextFileBytes) throws IOException {
        StatFs stat = new StatFs(directory.getAbsolutePath());
        NleeStorageBudgetPolicy.requireAvailable(
                stat.getAvailableBytes(), nextFileBytes, STORAGE_RESERVE_BYTES);
    }

    private static boolean isSymlinkNoFollow(File file) {
        try {
            return android.system.OsConstants.S_ISLNK(Os.lstat(file.getAbsolutePath()).st_mode);
        } catch (android.system.ErrnoException error) {
            // Fail closed: an unreadable path is never traversed or accepted.
            return true;
        }
    }

    private static void ensureDirectory(File directory) throws IOException {
        if (directory == null) throw new IOException("Invalid destination directory");
        if (directory.exists()) {
            if (!directory.isDirectory() || isSymlinkNoFollow(directory)) {
                throw new IOException("Destination is not a safe directory");
            }
            return;
        }
        if (!directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("Unable to create staging directory");
        }
    }

    private static void writeSynced(File file, String value) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(value.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
    }

    private static String readSmallText(File file) throws IOException {
        if (file.length() > 128) throw new IOException("Invalid runtime activation record");
        byte[] bytes = new byte[(int) file.length()];
        try (FileInputStream in = new FileInputStream(file)) {
            int offset = 0;
            while (offset < bytes.length) {
                int count = in.read(bytes, offset, bytes.length - offset);
                if (count < 0) throw new IOException("Truncated runtime activation record");
                offset += count;
            }
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static boolean validToken(String value) {
        return value != null && value.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");
    }

    private static boolean validComponent(String value) {
        return "box64".equals(value) || "wine".equals(value) || "glibc".equals(value)
                || "dxvk".equals(value) || "vkd3d".equals(value)
                || "graphics-driver".equals(value);
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        return result.toString();
    }

    private static Result fail(String message) {
        return new Result(false, message, null);
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory() && !isSymlinkNoFollow(file)) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteTree(child);
        }
        file.delete();
    }
}
