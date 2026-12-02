package com.winlator.nlee;

import java.io.File;
import java.io.IOException;

/**
 * Read-only Android execution-environment preflight for a packaged Box64 ELF.
 * A positive result means only "eligible for a controlled device test"; it
 * does not prove SELinux permission, linker compatibility, or successful exec.
 */
public final class NleeRuntimeExecutionPreflight {
    public enum Status { ELIGIBLE_FOR_DEVICE_TEST, BLOCKED, UNKNOWN }

    public static final class Result {
        public final Status status;
        public final String reason;
        public final String mountPoint;
        public final String interpreter;

        private Result(Status status, String reason, String mountPoint, String interpreter) {
            this.status = status;
            this.reason = reason;
            this.mountPoint = mountPoint;
            this.interpreter = interpreter;
        }
    }

    private NleeRuntimeExecutionPreflight() {}

    public static Result inspect(File appFilesDir, File runtimeRoot, File executable,
            String mountInfo) {
        if (appFilesDir == null || runtimeRoot == null || executable == null) {
            return result(Status.UNKNOWN, "Required path is unavailable", "", "");
        }
        try {
            File appRoot = appFilesDir.getCanonicalFile();
            File root = runtimeRoot.getCanonicalFile();
            File binary = executable.getCanonicalFile();
            if (!appFilesDir.getAbsoluteFile().equals(appRoot)
                    || !runtimeRoot.getAbsoluteFile().equals(root)
                    || !executable.getAbsoluteFile().equals(binary)) {
                return result(Status.BLOCKED, "Runtime path contains a symbolic link", "", "");
            }
            if (!isWithin(root, appRoot) || !isWithin(binary, root)) {
                return result(Status.BLOCKED, "Runtime or executable escapes app-private storage", "", "");
            }
            if (!runtimeRoot.isDirectory() || !executable.isFile() || !executable.canRead()) {
                return result(Status.BLOCKED, "Runtime directory or executable is missing/unreadable", "", "");
            }
            for (File current = executable; current != null && isWithin(current, root);
                    current = current.getParentFile()) {
                if (!current.canExecute()) {
                    return result(Status.BLOCKED, "A directory or executable lacks execute permission", "", "");
                }
                if (current.equals(root)) break;
            }
            if (!executable.canExecute()) {
                return result(Status.BLOCKED, "Executable permission is absent", "", "");
            }
            Mount mount = findMount(mountInfo, binary.getPath());
            if (mount == null) {
                return result(Status.UNKNOWN, "Could not identify the mount containing the runtime", "", "");
            }
            if (mount.noExec) {
                return result(Status.BLOCKED, "Runtime storage is mounted with noexec", mount.point, "");
            }
            String interpreter = "";
            try {
                NleeElfDynamicInfo info = NleeElfDynamicInfo.inspect(executable);
                interpreter = info.interpreter == null ? "(none; static or unspecified)" : info.interpreter;
            } catch (IOException invalidElf) {
                return result(Status.BLOCKED, "ELF metadata could not be inspected", mount.point, "");
            }
            return result(Status.ELIGIBLE_FOR_DEVICE_TEST,
                    "Filesystem and mode-bit checks passed; SELinux and actual exec remain unverified",
                    mount.point, interpreter);
        } catch (IOException error) {
            return result(Status.UNKNOWN, "Canonical path inspection failed", "", "");
        }
    }

    private static boolean isWithin(File child, File parent) {
        String c = child.getPath();
        String p = parent.getPath();
        return c.equals(p) || c.startsWith(p.endsWith(File.separator) ? p : p + File.separator);
    }

    private static Result result(Status status, String reason, String mount, String interpreter) {
        return new Result(status, reason, mount, interpreter);
    }

    private static Mount findMount(String mountInfo, String target) {
        if (mountInfo == null || mountInfo.isEmpty() || target == null) return null;
        Mount best = null;
        for (String line : mountInfo.split("\\n")) {
            String[] fields = line.trim().split(" +");
            if (fields.length < 7) continue;
            int separator = -1;
            for (int i = 6; i < fields.length; i++) {
                if ("-".equals(fields[i])) { separator = i; break; }
            }
            if (separator < 0 || fields.length <= separator + 3) continue;
            String point = unescapeMountField(fields[4]);
            if (!(target.equals(point) || target.startsWith(point.endsWith("/") ? point : point + "/"))) continue;
            String options = fields[5] + "," + fields[separator + 3];
            boolean noExec = containsOption(options, "noexec");
            if (best == null || point.length() > best.point.length()) best = new Mount(point, noExec);
        }
        return best;
    }

    private static boolean containsOption(String options, String wanted) {
        for (String option : options.split(",")) if (wanted.equals(option)) return true;
        return false;
    }

    private static String unescapeMountField(String value) {
        return value.replace("\\040", " ").replace("\\011", "\t")
                .replace("\\012", "\n").replace("\\134", "\\");
    }

    private static final class Mount {
        final String point;
        final boolean noExec;
        Mount(String point, boolean noExec) { this.point = point; this.noExec = noExec; }
    }
}
