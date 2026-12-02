package com.winlator.nlee;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Pure-Java TAR path/tree policy shared by the Android verifier and host tests. */
public final class NleeArchivePathPolicy {
    private final Map<String, Boolean> entries = new HashMap<>();

    public NleeArchivePathPolicy() {}

    public void accept(String path, boolean directory) {
        validatePath(path, directory);
        String key = path.toLowerCase(Locale.ROOT);
        if (key.endsWith("/")) key = key.substring(0, key.length() - 1);
        if (entries.containsKey(key)) {
            throw new IllegalArgumentException("duplicate or case-colliding path: " + path);
        }

        int slash = key.indexOf('/');
        while (slash >= 0) {
            String parent = key.substring(0, slash);
            Boolean parentIsDirectory = entries.get(parent);
            if (Boolean.FALSE.equals(parentIsDirectory)) {
                throw new IllegalArgumentException("regular file used as parent directory: " + path);
            }
            slash = key.indexOf('/', slash + 1);
        }

        if (!directory) {
            String prefix = key + "/";
            for (String existing : entries.keySet()) {
                if (existing.startsWith(prefix)) {
                    throw new IllegalArgumentException(
                            "regular file conflicts with existing directory subtree: " + path);
                }
            }
        }
        entries.put(key, directory);
    }

    static void validatePath(String path, boolean directory) {
        if (path == null || path.isEmpty()
                || path.getBytes(StandardCharsets.UTF_8).length > 4096) {
            throw new IllegalArgumentException("empty or excessively long path");
        }
        if (path.startsWith("/") || path.indexOf('\\') >= 0
                || path.indexOf(':') >= 0 || path.indexOf('\0') >= 0
                || path.contains("//") || directory != path.endsWith("/")) {
            throw new IllegalArgumentException("absolute or malformed path: " + path);
        }
        String[] parts = path.split("/", -1);
        int count = directory ? parts.length - 1 : parts.length;
        for (int i = 0; i < count; i++) {
            String part = parts[i];
            if (part.isEmpty() || ".".equals(part) || "..".equals(part)) {
                throw new IllegalArgumentException("path traversal segment: " + path);
            }
            for (int j = 0; j < part.length(); j++) {
                char c = part.charAt(j);
                if (c < 0x20 || c == 0x7f) {
                    throw new IllegalArgumentException("control character in path");
                }
            }
        }
    }
}
