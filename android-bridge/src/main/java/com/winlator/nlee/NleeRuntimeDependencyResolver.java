package com.winlator.nlee;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.Set;

/**
 * Conservative static dependency preflight for a packaged AArch64 ELF runtime.
 * It never loads or executes the inspected files.
 */
public final class NleeRuntimeDependencyResolver {
    private static final int MAX_LIBRARIES = 512;
    private static final int MAX_DEPTH = 32;
    private static final List<String> DEFAULT_LIBRARY_DIRS = Collections.unmodifiableList(
            Arrays.asList("usr/lib", "usr/lib64", "usr/lib/aarch64-linux-gnu",
                    "usr/local/lib", "lib", "lib64"));

    public static final class Result {
        public final boolean ready;
        public final List<String> resolved;
        public final List<String> missing;
        public final List<String> incompatible;
        public final List<String> unsafe;
        public final String interpreterStatus;

        private Result(boolean ready, List<String> resolved, List<String> missing,
                List<String> incompatible, List<String> unsafe, String interpreterStatus) {
            this.ready = ready;
            this.resolved = immutable(resolved);
            this.missing = immutable(missing);
            this.incompatible = immutable(incompatible);
            this.unsafe = immutable(unsafe);
            this.interpreterStatus = interpreterStatus;
        }
    }

    private NleeRuntimeDependencyResolver() {}

    public static Result inspect(File runtimeRoot, File executable,
            List<File> approvedSystemLibraryRoots) {
        List<String> resolved = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        List<String> incompatible = new ArrayList<>();
        List<String> unsafe = new ArrayList<>();
        String interpreterStatus = "not-required";
        try {
            File root = canonicalDirectory(runtimeRoot);
            File binary = canonicalFileInside(root, executable);
            ElfHeader mainHeader = readHeader(binary);
            if (mainHeader.machine != 183) unsafe.add("Box64 is not AArch64");
            if (mainHeader.type != 2 && mainHeader.type != 3) {
                unsafe.add("Box64 is not ET_EXEC/ET_DYN");
            }
            NleeElfDynamicInfo main = NleeElfDynamicInfo.inspect(binary);

            if (main.interpreter != null) {
                File interpreter = resolveInterpreter(root, main.interpreter, approvedSystemLibraryRoots);
                if (interpreter == null) {
                    missing.add("interpreter:" + main.interpreter);
                    interpreterStatus = "missing-or-not-approved";
                } else {
                    try {
                        ElfHeader loaderHeader = readHeader(interpreter);
                        if (loaderHeader.machine != 183 || loaderHeader.type != 3) {
                            throw new IOException("interpreter ABI mismatch");
                        }
                        interpreterStatus = "found:" + main.interpreter;
                        resolved.add("interpreter:" + main.interpreter);
                    } catch (IOException invalid) {
                        incompatible.add("interpreter:" + main.interpreter);
                        interpreterStatus = "incompatible";
                    }
                }
            }

            Queue<Pending> queue = new ArrayDeque<>();
            Set<String> visited = new HashSet<>();
            List<String> mainSearchDirs = collectSearchDirs(root, binary.getParentFile(), main, unsafe);
            for (String name : main.neededLibraries) queue.add(new Pending(name, 1, mainSearchDirs));
            while (!queue.isEmpty()) {
                Pending pending = queue.remove();
                if (pending.depth > MAX_DEPTH) {
                    unsafe.add("dependency-depth-limit");
                    continue;
                }
                String name = pending.name;
                if (!validLibraryName(name)) {
                    unsafe.add("invalid-library-name:" + safeLabel(name));
                    continue;
                }
                if (!visited.add(name)) continue;
                if (visited.size() > MAX_LIBRARIES) {
                    unsafe.add("dependency-count-limit");
                    break;
                }
                File library = findLibrary(root, pending.searchDirs, name, unsafe);
                if (library == null) {
                    missing.add(name);
                    continue;
                }
                ElfHeader header;
                try {
                    header = readHeader(library);
                } catch (IOException invalid) {
                    incompatible.add(name + ":not-valid-ELF64-AArch64");
                    continue;
                }
                if (header.machine != 183 || header.type != 3) {
                    incompatible.add(name + ":wrong-ABI-or-ELF-type");
                    continue;
                }
                resolved.add(name + ":" + relative(root, library));
                NleeElfDynamicInfo child = NleeElfDynamicInfo.inspect(library);
                List<String> childSearchDirs = collectSearchDirs(root, library.getParentFile(), child, unsafe);
                for (String childName : child.neededLibraries) {
                    queue.add(new Pending(childName, pending.depth + 1, childSearchDirs));
                }
                if (child.interpreter != null) {
                    unsafe.add(name + ":shared-library-declares-interpreter");
                }
            }
        } catch (IOException error) {
            unsafe.add("inspection-failed:" + error.getMessage());
        }
        boolean ready = missing.isEmpty() && incompatible.isEmpty() && unsafe.isEmpty();
        return new Result(ready, resolved, missing, incompatible, unsafe, interpreterStatus);
    }

    private static List<String> collectSearchDirs(File root, File binaryParent,
            NleeElfDynamicInfo info, List<String> unsafe) throws IOException {
        LinkedHashSet<String> dirs = new LinkedHashSet<>();
        dirs.add(binaryParent.getCanonicalPath());
        addDynamicPaths(root, binaryParent, info.rpath, dirs, unsafe);
        addDynamicPaths(root, binaryParent, info.runpath, dirs, unsafe);
        for (String path : DEFAULT_LIBRARY_DIRS) {
            File candidate = new File(root, path);
            if (candidate.isDirectory() && isSafeInside(root, candidate)) dirs.add(candidate.getCanonicalPath());
        }
        List<String> result = new ArrayList<>();
        for (String dir : dirs) result.add(dir);
        return result;
    }

    private static void addDynamicPaths(File root, File binaryParent, String value,
            Set<String> dirs, List<String> unsafe) throws IOException {
        if (value == null || value.isEmpty()) return;
        for (String part : value.split(":", -1)) {
            if (part.isEmpty()) { unsafe.add("empty-RPATH/RUNPATH-entry"); continue; }
            String expanded = part.replace("${ORIGIN}", binaryParent.getCanonicalPath())
                    .replace("$ORIGIN", binaryParent.getCanonicalPath());
            File candidate = new File(expanded);
            if (!candidate.isAbsolute()) candidate = new File(binaryParent, expanded);
            if (!isSafeInside(root, candidate) || !candidate.isDirectory()) {
                unsafe.add("RPATH/RUNPATH-outside-package-or-missing:" + safeLabel(part));
                continue;
            }
            dirs.add(candidate.getCanonicalPath());
        }
    }

    private static File findLibrary(File root, List<String> dirs, String name,
            List<String> unsafe) throws IOException {
        for (String directory : dirs) {
            File candidate = new File(directory, name);
            if (!candidate.exists()) continue;
            if (!isSafeInside(root, candidate) || !candidate.isFile()
                    || !candidate.canRead()
                    || !candidate.getCanonicalFile().equals(candidate.getAbsoluteFile())) {
                unsafe.add("unsafe-library-path:" + safeLabel(candidate.getPath()));
                return null;
            }
            return candidate.getCanonicalFile();
        }
        return null;
    }

    private static File resolveInterpreter(File runtimeRoot, String interpreter,
            List<File> approvedRoots) throws IOException {
        if (interpreter == null || !interpreter.startsWith("/")
                || interpreter.indexOf('\\') >= 0) return null;
        String[] segments = interpreter.substring(1).split("/", -1);
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) return null;
        }

        // PT_INTERP is an absolute guest path. First resolve it against the
        // package root, not the Android host root.
        File packaged = new File(runtimeRoot, interpreter.substring(1));
        if (packaged.exists()) {
            if (!packaged.isFile() || !packaged.getCanonicalFile().equals(packaged.getAbsoluteFile())
                    || !isSafeInside(runtimeRoot, packaged)) return null;
            return packaged.getCanonicalFile();
        }

        // A host interpreter is accepted only beneath an explicitly approved root.
        File requested = new File(interpreter);
        if (!requested.exists() || !requested.isFile()
                || !requested.getCanonicalFile().equals(requested.getAbsoluteFile())) return null;
        String path = requested.getCanonicalPath();
        if (approvedRoots == null) return null;
        for (File approved : approvedRoots) {
            if (approved == null || !approved.isDirectory()) continue;
            String rootPath = approved.getCanonicalPath();
            if (path.startsWith(rootPath + File.separator)) return requested.getCanonicalFile();
        }
        return null;
    }

    private static File canonicalDirectory(File root) throws IOException {
        if (root == null || !root.isDirectory()
                || !root.getCanonicalFile().equals(root.getAbsoluteFile())) {
            throw new IOException("runtime root missing or symlinked");
        }
        return root.getCanonicalFile();
    }

    private static File canonicalFileInside(File root, File file) throws IOException {
        if (file == null || !file.isFile() || !file.canRead()
                || !file.getCanonicalFile().equals(file.getAbsoluteFile())
                || !isSafeInside(root, file)) throw new IOException("executable missing or outside package");
        return file.getCanonicalFile();
    }

    private static boolean isSafeInside(File root, File file) throws IOException {
        String rootPath = root.getCanonicalPath();
        String path = file.getCanonicalPath();
        return path.startsWith(rootPath + File.separator)
                && path.equals(file.getAbsolutePath());
    }

    private static ElfHeader readHeader(File file) throws IOException {
        if (file.length() < 64) throw new IOException("truncated ELF");
        byte[] h = new byte[64];
        try (FileInputStream in = new FileInputStream(file)) {
            int offset = 0;
            while (offset < h.length) {
                int count = in.read(h, offset, h.length - offset);
                if (count < 0) throw new IOException("truncated ELF header");
                offset += count;
            }
        }
        if ((h[0] & 255) != 0x7f || h[1] != 'E' || h[2] != 'L' || h[3] != 'F'
                || (h[4] & 255) != 2 || (h[5] & 255) != 1) {
            throw new IOException("not ELF64 little-endian");
        }
        return new ElfHeader(u16(h, 16), u16(h, 18));
    }

    private static boolean validLibraryName(String name) {
        return name != null && !name.isEmpty() && name.length() <= 255
                && name.matches("[A-Za-z0-9_+.-]+") && !name.equals(".") && !name.equals("..");
    }
    private static String safeLabel(String value) {
        if (value == null) return "null";
        return value.replaceAll("[^A-Za-z0-9_+./$-]", "?");
    }
    private static String relative(File root, File file) throws IOException {
        return file.getCanonicalPath().substring(root.getCanonicalPath().length() + 1);
    }
    private static int u16(byte[] b, int o) {
        return (b[o] & 255) | ((b[o + 1] & 255) << 8);
    }
    private static List<String> immutable(List<String> values) {
        return Collections.unmodifiableList(new ArrayList<>(values));
    }
    private static final class ElfHeader {
        final int type, machine;
        ElfHeader(int type, int machine) { this.type = type; this.machine = machine; }
    }
    private static final class Pending {
        final String name;
        final int depth;
        final List<String> searchDirs;
        Pending(String name, int depth, List<String> searchDirs) {
            this.name = name;
            this.depth = depth;
            this.searchDirs = searchDirs;
        }
    }
}
