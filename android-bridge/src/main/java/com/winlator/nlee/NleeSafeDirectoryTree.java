package com.winlator.nlee;

import java.io.File;
import java.io.IOException;

/** Safe, root-confined directory creation with injectable filesystem checks. */
public final class NleeSafeDirectoryTree {
    public interface FileOperations {
        boolean exists(File path);
        boolean isDirectory(File path);
        boolean isSymlink(File path);
        boolean mkdir(File path);
        String canonicalPath(File path) throws IOException;
    }

    private NleeSafeDirectoryTree() {}

    public static void ensure(File root, File target, FileOperations operations) throws IOException {
        if (root == null || target == null || operations == null) {
            throw new IOException("Invalid staging directory");
        }
        String rootPath = operations.canonicalPath(root);
        String targetPath = operations.canonicalPath(target);
        if (!targetPath.equals(rootPath) && !targetPath.startsWith(rootPath + File.separator)) {
            throw new IOException("Directory path escapes staging root");
        }
        if (operations.isSymlink(root) || !operations.isDirectory(root)) {
            throw new IOException("Staging root is not a safe directory");
        }
        if (targetPath.equals(rootPath)) return;

        String relative = targetPath.substring(rootPath.length() + 1);
        File current = root;
        for (String segment : relative.split(java.util.regex.Pattern.quote(File.separator))) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                throw new IOException("Invalid staging directory segment");
            }
            current = new File(current, segment);
            if (operations.exists(current)) {
                if (operations.isSymlink(current) || !operations.isDirectory(current)) {
                    throw new IOException("Unsafe parent directory in staging tree");
                }
            } else if (!operations.mkdir(current)) {
                throw new IOException("Unable to create safe staging directory");
            }
        }
    }
}
