package com.winlator.nlee;

import org.junit.Test;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class NleeSafeDirectoryTreeTest {
    private static final class Ops implements NleeSafeDirectoryTree.FileOperations {
        File symlinkMarker;
        @Override public boolean exists(File path) { return path.exists() || path.equals(symlinkMarker); }
        @Override public boolean isDirectory(File path) { return path.isDirectory(); }
        @Override public boolean isSymlink(File path) { return path.equals(symlinkMarker); }
        @Override public boolean mkdir(File path) { return path.mkdir(); }
        @Override public String canonicalPath(File path) throws IOException { return path.getCanonicalPath(); }
    }

    @Test public void createsNestedDirectoriesInsideStagingRoot() throws Exception {
        File base = Files.createTempDirectory("nlee-safe-tree").toFile();
        try {
            File root = new File(base, "stage");
            assertTrue(root.mkdir());
            File nested = new File(root, "a/b/c");
            NleeSafeDirectoryTree.ensure(root, nested, new Ops());
            assertTrue(nested.isDirectory());
        } finally { remove(base); }
    }

    @Test public void rejectsSymlinkedParent() throws Exception {
        File base = Files.createTempDirectory("nlee-safe-tree-link").toFile();
        try {
            File root = new File(base, "stage");
            assertTrue(root.mkdir());
            File parent = new File(root, "linked");
            assertTrue(parent.mkdir());
            Ops ops = new Ops();
            ops.symlinkMarker = parent;
            try {
                NleeSafeDirectoryTree.ensure(root, new File(parent, "child"), ops);
                fail("expected symlink rejection");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("Unsafe parent"));
            }
        } finally { remove(base); }
    }

    @Test public void rejectsTargetOutsideStagingRoot() throws Exception {
        File base = Files.createTempDirectory("nlee-safe-tree-out").toFile();
        try {
            File root = new File(base, "stage");
            assertTrue(root.mkdir());
            try {
                NleeSafeDirectoryTree.ensure(root, new File(base, "escape"), new Ops());
                fail("expected root escape rejection");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("escapes"));
            }
        } finally { remove(base); }
    }

    @Test public void failsIfDirectoryCreationIsInterrupted() throws Exception {
        File base = Files.createTempDirectory("nlee-safe-tree-fail").toFile();
        try {
            File root = new File(base, "stage");
            assertTrue(root.mkdir());
            File child = new File(root, "child");
            NleeSafeDirectoryTree.FileOperations failing = new Ops() {
                @Override public boolean mkdir(File path) { return false; }
            };
            try {
                NleeSafeDirectoryTree.ensure(root, child, failing);
                fail("expected mkdir failure");
            } catch (IOException expected) {
                assertFalse(child.exists());
            }
        } finally { remove(base); }
    }

    private static void remove(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) remove(child);
        }
        file.delete();
    }
}
