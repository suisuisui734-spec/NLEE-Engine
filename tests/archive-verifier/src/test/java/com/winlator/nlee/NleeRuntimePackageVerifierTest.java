package com.winlator.nlee;

import static org.junit.Assert.*;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Locale;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class NleeRuntimePackageVerifierTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void acceptsValidTarZstAndTrustedDigest() throws Exception {
        File archive = archive(entry("runtime/bin/box64", TarArchiveEntry.LF_NORMAL, "binary"));
        NleeRuntimePackageVerifier.Result result = verify(archive, sha256(archive));
        assertTrue(result.reason, result.valid);
    }

    @Test public void rejectsChecksumMismatchBeforeParsing() throws Exception {
        File archive = archive(entry("runtime/file", TarArchiveEntry.LF_NORMAL, "ok"));
        NleeRuntimePackageVerifier.Result result = verify(archive, repeat('0', 64));
        assertFalse(result.valid);
        assertTrue(result.reason.contains("mismatch"));
    }

    @Test public void rejectsTruncatedZstdArchive() throws Exception {
        File archive = archive(entry("runtime/file", TarArchiveEntry.LF_NORMAL, "payload"));
        byte[] bytes = Files.readAllBytes(archive.toPath());
        File truncated = temporary.newFile("truncated.tar.zst");
        try (FileOutputStream out = new FileOutputStream(truncated)) {
            out.write(bytes, 0, Math.max(1, bytes.length / 2));
        }
        NleeRuntimePackageVerifier.Result result = verify(truncated, sha256(truncated));
        assertFalse(result.valid);
    }

    @Test public void rejectsSymbolicLink() throws Exception {
        NleeRuntimePackageVerifier.Result result = verify(
            archive(entry("runtime/link", TarArchiveEntry.LF_SYMLINK, "")), nullDigestFromLastArchive());
        assertFalse(result.valid);
        assertTrue(result.reason.contains("SHA-256"));
    }

    @Test public void rejectsHardLink() throws Exception {
        File archive = archive(entry("runtime/link", TarArchiveEntry.LF_LINK, ""));
        NleeRuntimePackageVerifier.Result result = verify(archive, sha256(archive));
        assertFalse(result.valid);
        assertTrue(result.reason.contains("links"));
    }

    @Test public void rejectsTraversalPath() throws Exception {
        File archive = archive(entry("../escape", TarArchiveEntry.LF_NORMAL, "x"));
        NleeRuntimePackageVerifier.Result result = verify(archive, sha256(archive));
        assertFalse(result.valid);
    }

    @Test public void rejectsDuplicateAndCaseCollidingPaths() throws Exception {
        File duplicate = archive(entry("runtime/file", TarArchiveEntry.LF_NORMAL, "a"),
                                 entry("runtime/file", TarArchiveEntry.LF_NORMAL, "b"));
        assertFalse(verify(duplicate, sha256(duplicate)).valid);
        File caseCollision = archive(entry("runtime/File", TarArchiveEntry.LF_NORMAL, "a"),
                                     entry("runtime/file", TarArchiveEntry.LF_NORMAL, "b"));
        assertFalse(verify(caseCollision, sha256(caseCollision)).valid);
    }

    @Test public void rejectsFileDirectoryTreeConflict() throws Exception {
        File fileFirst = archive(entry("runtime", TarArchiveEntry.LF_NORMAL, "x"),
                                 entry("runtime/child", TarArchiveEntry.LF_NORMAL, "y"));
        assertFalse(verify(fileFirst, sha256(fileFirst)).valid);
        File childFirst = archive(entry("runtime/child", TarArchiveEntry.LF_NORMAL, "y"),
                                  entry("runtime", TarArchiveEntry.LF_NORMAL, "x"));
        assertFalse(verify(childFirst, sha256(childFirst)).valid);
    }

    private File archive(Entry... entries) throws Exception {
        File file = temporary.newFile("fixture-" + System.nanoTime() + ".tar.zst");
        try (FileOutputStream raw = new FileOutputStream(file);
             ZstdCompressorOutputStream zstd = new ZstdCompressorOutputStream(raw);
             TarArchiveOutputStream tar = new TarArchiveOutputStream(zstd)) {
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
            for (Entry item : entries) {
                TarArchiveEntry entry = new TarArchiveEntry(item.name);
                entry.setLinkFlag(item.type);
                entry.setSize(item.type == TarArchiveEntry.LF_NORMAL ? item.data.length : 0);
                if (item.type == TarArchiveEntry.LF_SYMLINK || item.type == TarArchiveEntry.LF_LINK) {
                    entry.setLinkName("runtime/target");
                }
                tar.putArchiveEntry(entry);
                if (item.type == TarArchiveEntry.LF_NORMAL) tar.write(item.data);
                tar.closeArchiveEntry();
            }
            tar.finish();
        }
        return file;
    }

    private static Entry entry(String name, byte type, String data) {
        return new Entry(name, type, data.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private NleeRuntimePackageVerifier.Result verify(File file, String digest) {
        return NleeRuntimePackageVerifier.verifyTarZst(file, digest);
    }

    private static String sha256(File file) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file.toPath()));
        StringBuilder value = new StringBuilder();
        for (byte b : bytes) value.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return value.toString();
    }

    private static String repeat(char c, int count) {
        StringBuilder result = new StringBuilder(count);
        for (int i = 0; i < count; i++) result.append(c);
        return result.toString();
    }

    private String nullDigestFromLastArchive() { return repeat('0', 64); }

    private static final class Entry {
        final String name; final byte type; final byte[] data;
        Entry(String name, byte type, byte[] data) { this.name=name; this.type=type; this.data=data; }
    }
}
