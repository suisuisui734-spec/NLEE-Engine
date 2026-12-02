package com.winlator.nlee;

import org.junit.Test;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class NleeBox64RuntimeLayoutTest {
    private File createPackage(int elfClass, int data, int machine) throws Exception {
        File root = Files.createTempDirectory("nlee-box64-layout").toFile();
        File binary = new File(root, "usr/local/bin/box64");
        assertTrue(binary.getParentFile().mkdirs());
        byte[] header = new byte[64];
        header[0] = 0x7f; header[1] = 'E'; header[2] = 'L'; header[3] = 'F';
        header[4] = (byte) elfClass;
        header[5] = (byte) data;
        header[16] = 3; header[17] = 0;
        header[18] = (byte) machine; header[19] = (byte) (machine >>> 8);
        try (FileOutputStream out = new FileOutputStream(binary)) {
            out.write(header);
        }
        assertTrue(binary.setExecutable(true, false));
        return root;
    }

    @Test public void acceptsExpectedArm64ElfLayout() throws Exception {
        File root = createPackage(2, 1, 183);
        NleeBox64RuntimeLayout.Result result = NleeBox64RuntimeLayout.inspect(root);
        assertTrue(result.reason, result.valid);
        assertEquals("box64", result.executable.getName());
    }

    @Test public void rejectsMissingExpectedPath() throws Exception {
        File root = Files.createTempDirectory("nlee-box64-empty").toFile();
        assertFalse(NleeBox64RuntimeLayout.inspect(root).valid);
    }

    @Test public void rejectsNonElfFile() throws Exception {
        File root = createPackage(2, 1, 183);
        File binary = new File(root, NleeBox64RuntimeLayout.EXPECTED_RELATIVE_PATH);
        try (FileOutputStream out = new FileOutputStream(binary)) { out.write(new byte[64]); }
        assertFalse(NleeBox64RuntimeLayout.inspect(root).valid);
    }

    @Test public void rejectsWrongArchitecture() throws Exception {
        File root = createPackage(2, 1, 62);
        assertFalse(NleeBox64RuntimeLayout.inspect(root).valid);
    }

    @Test public void rejectsWrongElfClassOrEndianness() throws Exception {
        assertFalse(NleeBox64RuntimeLayout.inspect(createPackage(1, 1, 183)).valid);
        assertFalse(NleeBox64RuntimeLayout.inspect(createPackage(2, 2, 183)).valid);
    }

    @Test public void rejectsSymlinkedExecutablePathWhenSupported() throws Exception {
        File root = Files.createTempDirectory("nlee-box64-link").toFile();
        File outside = new File(root.getParentFile(), "box64-outside-" + System.nanoTime());
        try (FileOutputStream out = new FileOutputStream(outside)) { out.write(new byte[64]); }
        File bin = new File(root, "usr/local/bin");
        assertTrue(bin.mkdirs());
        try {
            Files.createSymbolicLink(new File(bin, "box64").toPath(), outside.toPath());
            assertFalse(NleeBox64RuntimeLayout.inspect(root).valid);
        } catch (UnsupportedOperationException | java.io.IOException | SecurityException ignored) {
            // Symlink creation may be unavailable on the host runner.
        }
    }
}
