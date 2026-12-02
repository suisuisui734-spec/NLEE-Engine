package com.winlator.nlee;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/**
 * Read-only validation of the expected Box64 package layout.
 * It never executes, copies, or activates the candidate binary.
 */
public final class NleeBox64RuntimeLayout {
    public static final String EXPECTED_RELATIVE_PATH = "usr/local/bin/box64";
    private static final int ELF_HEADER_MIN_SIZE = 64;
    private static final int ELFCLASS64 = 2;
    private static final int ELFDATA2LSB = 1;
    private static final int EM_AARCH64 = 183;

    public static final class Result {
        public final boolean valid;
        public final File executable;
        public final String reason;
        public final NleeElfDynamicInfo dynamicInfo;

        private Result(boolean valid, File executable, String reason, NleeElfDynamicInfo dynamicInfo) {
            this.valid = valid;
            this.executable = executable;
            this.reason = reason;
            this.dynamicInfo = dynamicInfo;
        }
    }

    private NleeBox64RuntimeLayout() {}

    public static Result inspect(File versionDirectory) {
        if (versionDirectory == null || !versionDirectory.isDirectory()) {
            return invalid("Runtime version directory is missing or unsafe");
        }
        try {
            String root = versionDirectory.getCanonicalPath();
            if (!sameCanonicalAndAbsolute(versionDirectory)) {
                return invalid("Runtime version directory is a symbolic link");
            }
            File usr = new File(versionDirectory, "usr");
            File local = new File(usr, "local");
            File bin = new File(local, "bin");
            File executable = new File(bin, "box64");
            if (!sameCanonicalAndAbsolute(usr) || !sameCanonicalAndAbsolute(local)
                    || !sameCanonicalAndAbsolute(bin) || !sameCanonicalAndAbsolute(executable)) {
                return invalid("Box64 package contains a symbolic-link path");
            }
            String candidate = executable.getCanonicalPath();
            if (!candidate.startsWith(root + File.separator)
                    || !executable.isFile() || !executable.canRead()
                    || !executable.canExecute()) {
                return invalid("Expected executable usr/local/bin/box64 is missing or unsafe");
            }
            try (FileInputStream input = new FileInputStream(executable)) {
                byte[] header = new byte[ELF_HEADER_MIN_SIZE];
                int offset = 0;
                while (offset < header.length) {
                    int count = input.read(header, offset, header.length - offset);
                    if (count < 0) return invalid("Box64 ELF header is truncated");
                    offset += count;
                }
                if ((header[0] & 0xff) != 0x7f || header[1] != 'E'
                        || header[2] != 'L' || header[3] != 'F') {
                    return invalid("Box64 executable is not an ELF binary");
                }
                if ((header[4] & 0xff) != ELFCLASS64
                        || (header[5] & 0xff) != ELFDATA2LSB) {
                    return invalid("Box64 executable is not little-endian ELF64");
                }
                int type = littleEndian16(header, 16);
                int machine = littleEndian16(header, 18);
                if ((type != 2 && type != 3) || machine != EM_AARCH64) {
                    return invalid("Box64 executable is not an AArch64 ELF executable");
                }
            }
            NleeElfDynamicInfo dynamicInfo = NleeElfDynamicInfo.inspect(executable);
            return new Result(true, executable, "Valid ARM64 Box64 ELF layout", dynamicInfo);
        } catch (IOException error) {
            return invalid("Unable to inspect Box64 executable");
        }
    }

    private static int littleEndian16(byte[] bytes, int offset) {
        return (bytes[offset] & 0xff) | ((bytes[offset + 1] & 0xff) << 8);
    }

    private static boolean sameCanonicalAndAbsolute(File file) throws IOException {
        return file.getCanonicalFile().equals(file.getAbsoluteFile());
    }

    private static Result invalid(String reason) {
        return new Result(false, null, reason, null);
    }
}
