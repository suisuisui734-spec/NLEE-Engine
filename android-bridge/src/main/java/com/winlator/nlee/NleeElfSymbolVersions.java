package com.winlator.nlee;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Bounded reader for GNU ELF version requirements (SHT_GNU_verneed).
 * Reports ABI version labels only; it does not prove runtime compatibility.
 */
public final class NleeElfSymbolVersions {
    private static final long SHT_STRTAB = 3;
    private static final long SHT_GNU_VERNEED = 0x6ffffffeL;
    private static final int ELF_HEADER_SIZE = 64;
    private static final int SECTION_HEADER_SIZE = 64;
    private static final int MAX_SECTIONS = 4096;
    private static final int MAX_SECTION_BYTES = 4 * 1024 * 1024;
    private static final int MAX_REQUIREMENTS = 16384;
    private static final int MAX_STRING_BYTES = 4096;

    public final List<String> requirements;

    private NleeElfSymbolVersions(List<String> values) {
        requirements = Collections.unmodifiableList(new ArrayList<>(values));
    }

    public static NleeElfSymbolVersions inspect(File file) throws IOException {
        if (file == null || !file.isFile() || file.length() < ELF_HEADER_SIZE)
            throw new IOException("ELF file is missing or truncated");
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            byte[] h = new byte[ELF_HEADER_SIZE];
            in.readFully(h);
            if ((h[0] & 255) != 0x7f || h[1] != 'E' || h[2] != 'L' || h[3] != 'F'
                    || (h[4] & 255) != 2 || (h[5] & 255) != 1)
                throw new IOException("Expected ELF64 little-endian input");
            long fileSize = in.length();
            long shoff = u64(h, 40);
            int shentsize = u16(h, 58);
            int shnum = u16(h, 60);
            if (shnum == 0) return new NleeElfSymbolVersions(Collections.<String>emptyList());
            if (shnum > MAX_SECTIONS || shentsize < SECTION_HEADER_SIZE
                    || !fits(shoff, (long) shentsize * shnum, fileSize))
                throw new IOException("Invalid ELF section-header table");

            List<String> result = new ArrayList<>();
            for (int i = 0; i < shnum; i++) {
                byte[] sh = readAt(in, shoff + (long) i * shentsize, SECTION_HEADER_SIZE);
                long type = u32(sh, 4);
                if (type != SHT_GNU_VERNEED) continue;
                long offset = u64(sh, 24);
                long size = u64(sh, 32);
                long link = u32(sh, 40);
                if (size > MAX_SECTION_BYTES || !fits(offset, size, fileSize)
                        || link >= shnum)
                    throw new IOException("Invalid GNU version-requirements section");
                byte[] strSh = readAt(in, shoff + link * shentsize, SECTION_HEADER_SIZE);
                if (u32(strSh, 4) != SHT_STRTAB)
                    throw new IOException("GNU version section has no linked string table");
                long strOffset = u64(strSh, 24);
                long strSize = u64(strSh, 32);
                if (strSize < 1 || strSize > MAX_SECTION_BYTES || !fits(strOffset, strSize, fileSize))
                    throw new IOException("Invalid ELF dynamic string table");
                parseVerneed(in, offset, size, strOffset, strSize, result);
            }
            return new NleeElfSymbolVersions(result);
        }
    }

    private static void parseVerneed(RandomAccessFile in, long base, long size,
            long strings, long stringSize, List<String> out) throws IOException {
        long cursor = 0;
        int records = 0;
        while (cursor < size) {
            if (++records > MAX_REQUIREMENTS || size - cursor < 16)
                throw new IOException("Invalid GNU version requirement chain");
            byte[] vn = readAt(in, base + cursor, 16);
            int count = u16(vn, 2);
            long aux = u32(vn, 8);
            long next = u32(vn, 12);
            if (count > MAX_REQUIREMENTS || (count > 0 && (aux < 16 || aux >= size - cursor)))
                throw new IOException("Invalid GNU version auxiliary offset");
            long auxCursor = cursor + aux;
            for (int j = 0; j < count; j++) {
                if (auxCursor < cursor || auxCursor > size - 16)
                    throw new IOException("GNU version auxiliary entry exceeds section");
                byte[] va = readAt(in, base + auxCursor, 16);
                long nameOffset = u32(va, 8);
                String name = readString(in, strings, stringSize, nameOffset);
                if (!out.contains(name)) out.add(name);
                long auxNext = u32(va, 12);
                if (j + 1 < count) {
                    if (auxNext < 16 || auxNext > size - auxCursor)
                        throw new IOException("Invalid GNU version auxiliary chain");
                    auxCursor += auxNext;
                }
            }
            if (next == 0) break;
            if (next < 16 || next > size - cursor)
                throw new IOException("Invalid GNU version requirement chain");
            cursor += next;
        }
    }

    private static String readString(RandomAccessFile in, long base, long size, long relative)
            throws IOException {
        if (relative < 0 || relative >= size) throw new IOException("Invalid ELF version string offset");
        int max = (int) Math.min(MAX_STRING_BYTES, size - relative);
        byte[] bytes = new byte[max];
        in.seek(base + relative);
        int n = 0;
        while (n < max) {
            int c = in.read();
            if (c < 0) throw new IOException("Truncated ELF version string");
            if (c == 0) {
                if (n == 0) throw new IOException("Empty ELF version name");
                return new String(bytes, 0, n, "UTF-8");
            }
            if (c < 0x20 || c > 0x7e) throw new IOException("Invalid ELF version string");
            bytes[n++] = (byte) c;
        }
        throw new IOException("Unterminated ELF version string");
    }

    private static byte[] readAt(RandomAccessFile in, long offset, int length) throws IOException {
        byte[] data = new byte[length];
        in.seek(offset);
        in.readFully(data);
        return data;
    }
    private static boolean fits(long offset, long length, long limit) {
        return offset >= 0 && length >= 0 && offset <= limit && length <= limit - offset;
    }
    private static int u16(byte[] b, int o) {
        return (b[o] & 255) | ((b[o + 1] & 255) << 8);
    }
    private static long u32(byte[] b, int o) {
        return ((long)b[o] & 255) | (((long)b[o+1] & 255) << 8)
                | (((long)b[o+2] & 255) << 16) | (((long)b[o+3] & 255) << 24);
    }
    private static long u64(byte[] b, int o) throws IOException {
        long value = 0;
        for (int i = 7; i >= 0; i--) value = (value << 8) | ((long)b[o+i] & 255);
        if (value < 0) throw new IOException("ELF offset exceeds supported range");
        return value;
    }
}
