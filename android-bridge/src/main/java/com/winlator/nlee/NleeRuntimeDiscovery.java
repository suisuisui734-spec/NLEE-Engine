package com.winlator.nlee;

import android.content.Context;

import com.winlator.box64.Box64Utils;
import com.winlator.container.Container;
import com.winlator.core.WineInfo;
import com.winlator.xenvironment.RootFS;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Read-only discovery of the runtime actually present in a Winlator rootfs
 * and the runtime selected by one container. This class never extracts,
 * changes, or activates runtime files.
 *
 * Package archive hashes are intentionally not fabricated here: discovery
 * fingerprints installed executables, not the original downloadable archive.
 */
public final class NleeRuntimeDiscovery {
    public static final class Record {
        public final String componentId;
        public final String version;
        public final String status;
        public final String source;
        public final String detail;

        private Record(String componentId, String version, String status,
                       String source, String detail) {
            this.componentId = componentId;
            this.version = version;
            this.status = status;
            this.source = source;
            this.detail = detail;
        }
    }

    private NleeRuntimeDiscovery() {}

    public static List<Record> scan(Context context, Container container) {
        if (context == null || container == null || container.getRootDir() == null) {
            return Collections.emptyList();
        }

        RootFS rootFS = RootFS.find(context);
        File root = rootFS.getRootDir();
        List<Record> records = new ArrayList<>();

        File box64 = new File(root, "usr/local/bin/box64");
        if (box64.isFile()) {
            String version = Box64Utils.extractBinVersion(context);
            records.add(new Record("box64", safeVersion(version), "selected",
                    "rootfs:/usr/local/bin/box64",
                    version.isEmpty() ? "Binary exists; version marker was not readable"
                            : "Detected from the installed Box64 binary"));
        } else {
            records.add(new Record("box64", "unknown", "missing",
                    "rootfs:/usr/local/bin/box64", "Box64 binary was not found"));
        }

        addWineRecord(context, rootFS, container, records);
        addGlibcRecord(root, records);
        addDxvkRecord(container, records);
        addVkd3dRecord(container, records);
        return Collections.unmodifiableList(records);
    }

    private static void addWineRecord(Context context, RootFS rootFS,
                                      Container container, List<Record> records) {
        String identifier = container.getWineVersion();
        if (WineInfo.isMainWineVersion(identifier)) {
            String winePath = rootFS.getWinePath();
            File wineBinary = new File(rootFS.getRootDir(),
                    stripLeadingSlash(winePath) + "/bin/wine");
            records.add(new Record("wine", WineInfo.MAIN_WINE_VERSION,
                    wineBinary.isFile() ? "selected" : "missing",
                    "container:" + identifier,
                    wineBinary.isFile() ? "Container selects the built-in Wine runtime"
                            : "Selected Wine executable was not found"));
            return;
        }

        WineInfo info = WineInfo.fromIdentifier(context, identifier);
        File wineBinary = info.path == null ? null : new File(info.path, "bin/wine");
        boolean installed = wineBinary != null && wineBinary.isFile();
        records.add(new Record("wine", safeVersion(info.fullVersion()),
                installed ? "selected" : "missing",
                "container:" + identifier,
                installed ? "Container selects an installed Wine runtime"
                        : "Selected Wine executable was not found"));
    }

    private static void addGlibcRecord(File root, List<Record> records) {
        String[] candidates = {
                "usr/lib/aarch64-linux-gnu/libc.so.6",
                "lib/aarch64-linux-gnu/libc.so.6",
                "usr/lib/libc.so.6",
                "lib/libc.so.6"
        };
        File found = firstFile(root, candidates);
        records.add(new Record("glibc", "unknown",
                found != null ? "installed" : "unknown",
                found != null ? "rootfs:" + relativePath(root, found) : "rootfs",
                found != null ? "glibc shared library found; exact version not inferred"
                        : "Known glibc library locations were not found"));
    }

    private static void addDxvkRecord(Container container, List<Record> records) {
        File prefix = new File(container.getRootDir(), ".wine/drive_c/windows");
        boolean present = new File(prefix, "system32/dxgi.dll").isFile()
                || new File(prefix, "syswow64/dxgi.dll").isFile();
        boolean selected = "dxvk".equalsIgnoreCase(container.getDXWrapper());
        records.add(new Record("dxvk", "unknown",
                selected ? (present ? "selected" : "missing") : (present ? "installed" : "unknown"),
                "container-prefix",
                present ? (selected ? "DXVK DLL detected and selected"
                        : "DXVK-related DLL detected; container does not select DXVK")
                        : "DXVK DLL was not detected in the container prefix"));
    }

    private static void addVkd3dRecord(Container container, List<Record> records) {
        File prefix = new File(container.getRootDir(), ".wine/drive_c/windows");
        boolean present = new File(prefix, "system32/d3d12.dll").isFile()
                || new File(prefix, "syswow64/d3d12.dll").isFile();
        records.add(new Record("vkd3d", "unknown", present ? "installed" : "unknown",
                "container-prefix",
                present ? "Direct3D 12 DLL detected; package version not inferred"
                        : "VKD3D DLL was not detected in the container prefix"));
    }

    private static File firstFile(File root, String[] paths) {
        for (String path : paths) {
            File candidate = new File(root, path);
            if (candidate.isFile()) return candidate;
        }
        return null;
    }

    private static String stripLeadingSlash(String path) {
        if (path == null) return "opt/wine";
        int index = 0;
        while (index < path.length() && path.charAt(index) == '/') index++;
        return path.substring(index);
    }

    private static String relativePath(File root, File file) {
        String rootPath = root.getAbsolutePath();
        String filePath = file.getAbsolutePath();
        return filePath.startsWith(rootPath + File.separator)
                ? filePath.substring(rootPath.length() + 1) : file.getName();
    }

    private static String safeVersion(String version) {
        return version != null && !version.isEmpty() ? version : "unknown";
    }
}
