package com.winlator.nlee;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Bounded, read-only reader for the ELF64 little-endian program and dynamic
 * tables. It reports loader/dependency metadata; it does not resolve or load it.
 */
public final class NleeElfDynamicInfo {
    private static final int ELF_HEADER_SIZE = 64;
    private static final int PROGRAM_HEADER_SIZE = 56;
    private static final int MAX_PROGRAM_HEADERS = 1024;
    private static final int MAX_DYNAMIC_ENTRIES = 65536;
    private static final int MAX_STRING_BYTES = 4096;
    private static final long PT_LOAD = 1;
    private static final long PT_DYNAMIC = 2;
    private static final long PT_INTERP = 3;
    private static final long DT_NULL = 0;
    private static final long DT_NEEDED = 1;
    private static final long DT_STRTAB = 5;
    private static final long DT_STRSZ = 10;
    private static final long DT_RPATH = 15;
    private static final long DT_RUNPATH = 29;

    public final String interpreter;
    public final List<String> neededLibraries;
    public final String rpath;
    public final String runpath;
    public final boolean dynamicallyLinked;

    private NleeElfDynamicInfo(String interpreter, List<String> needed,
            String rpath, String runpath, boolean dynamicallyLinked) {
        this.interpreter = interpreter;
        this.neededLibraries = Collections.unmodifiableList(new ArrayList<>(needed));
        this.rpath = rpath;
        this.runpath = runpath;
        this.dynamicallyLinked = dynamicallyLinked;
    }

    public static NleeElfDynamicInfo inspect(File file) throws IOException {
        if (file == null || !file.isFile() || file.length() < ELF_HEADER_SIZE) {
            throw new IOException("ELF file is missing or truncated");
        }
        try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
            byte[] header = new byte[ELF_HEADER_SIZE];
            input.readFully(header);
            if ((header[0] & 255) != 0x7f || header[1] != 'E'
                    || header[2] != 'L' || header[3] != 'F'
                    || (header[4] & 255) != 2 || (header[5] & 255) != 1) {
                throw new IOException("Expected ELF64 little-endian input");
            }
            long fileSize = input.length();
            long phoff = u64(header, 32);
            int phentsize = u16(header, 54);
            int phnum = u16(header, 56);
            if (phnum > MAX_PROGRAM_HEADERS || (phnum > 0 && phentsize < PROGRAM_HEADER_SIZE)
                    || !rangeFits(phoff, (long) phentsize * phnum, fileSize)) {
                throw new IOException("Invalid ELF program-header table");
            }

            List<Segment> loads = new ArrayList<>();
            Segment dynamic = null;
            String interpreter = null;
            for (int i = 0; i < phnum; i++) {
                long position = phoff + (long) i * phentsize;
                input.seek(position);
                byte[] ph = new byte[PROGRAM_HEADER_SIZE];
                input.readFully(ph);
                long type = u32(ph, 0);
                long offset = u64(ph, 8);
                long vaddr = u64(ph, 16);
                long filesz = u64(ph, 32);
                if (!rangeFits(offset, filesz, fileSize)) {
                    throw new IOException("ELF segment exceeds file bounds");
                }
                Segment segment = new Segment(offset, vaddr, filesz);
                if (type == PT_LOAD) loads.add(segment);
                else if (type == PT_DYNAMIC) {
                    if (dynamic != null) throw new IOException("Multiple ELF dynamic segments");
                    dynamic = segment;
                } else if (type == PT_INTERP) {
                    if (interpreter != null || filesz < 2 || filesz > MAX_STRING_BYTES) {
                        throw new IOException("Invalid ELF interpreter segment");
                    }
                    interpreter = readCString(input, offset, (int) filesz);
                }
            }

            if (dynamic == null) {
                return new NleeElfDynamicInfo(interpreter, Collections.<String>emptyList(),
                        null, null, false);
            }
            if (dynamic.filesz % 16 != 0 || dynamic.filesz / 16 > MAX_DYNAMIC_ENTRIES) {
                throw new IOException("Invalid ELF dynamic table size");
            }
            long stringTableAddress = -1;
            long stringTableSize = -1;
            List<Long> neededOffsets = new ArrayList<>();
            Long rpathOffset = null;
            Long runpathOffset = null;
            boolean terminated = false;
            for (long i = 0; i < dynamic.filesz / 16; i++) {
                input.seek(dynamic.offset + i * 16);
                byte[] entry = new byte[16];
                input.readFully(entry);
                long tag = u64(entry, 0);
                long value = u64(entry, 8);
                if (tag == DT_NULL) { terminated = true; break; }
                if (tag == DT_NEEDED) neededOffsets.add(value);
                else if (tag == DT_STRTAB) stringTableAddress = value;
                else if (tag == DT_STRSZ) stringTableSize = value;
                else if (tag == DT_RPATH) rpathOffset = value;
                else if (tag == DT_RUNPATH) runpathOffset = value;
            }
            if (!terminated) throw new IOException("Unterminated ELF dynamic table");
            if (neededOffsets.isEmpty() && rpathOffset == null && runpathOffset == null) {
                return new NleeElfDynamicInfo(interpreter, Collections.<String>emptyList(),
                        null, null, true);
            }
            if (stringTableAddress < 0 || stringTableSize < 1
                    || stringTableSize > fileSize || stringTableSize > Integer.MAX_VALUE) {
                throw new IOException("ELF dynamic string table is missing or invalid");
            }
            long stringOffset = mapVirtualAddress(loads, stringTableAddress, stringTableSize, fileSize);
            List<String> needed = new ArrayList<>();
            for (Long offset : neededOffsets) needed.add(readStringAt(input, stringOffset, stringTableSize, offset));
            String rpath = rpathOffset == null ? null : readStringAt(input, stringOffset, stringTableSize, rpathOffset);
            String runpath = runpathOffset == null ? null : readStringAt(input, stringOffset, stringTableSize, runpathOffset);
            return new NleeElfDynamicInfo(interpreter, needed, rpath, runpath, true);
        }
    }

    private static long mapVirtualAddress(List<Segment> loads, long address, long size,
            long fileSize) throws IOException {
        for (Segment segment : loads) {
            if (address >= segment.vaddr && address - segment.vaddr <= segment.filesz
                    && size <= segment.filesz - (address - segment.vaddr)) {
                long offset = segment.offset + (address - segment.vaddr);
                if (rangeFits(offset, size, fileSize)) return offset;
            }
        }
        throw new IOException("ELF dynamic string table is outside loadable file data");
    }

    private static String readStringAt(RandomAccessFile input, long base, long tableSize,
            long relative) throws IOException {
        if (relative < 0 || relative >= tableSize) throw new IOException("ELF string offset is invalid");
        long available = Math.min(MAX_STRING_BYTES, tableSize - relative);
        return readCString(input, base + relative, (int) available);
    }

    private static String readCString(RandomAccessFile input, long offset, int max)
            throws IOException {
        if (max < 1 || max > MAX_STRING_BYTES) throw new IOException("ELF string exceeds limit");
        byte[] bytes = new byte[max];
        input.seek(offset);
        int count = 0;
        while (count < max) {
            int value = input.read();
            if (value < 0) throw new IOException("Truncated ELF string");
            if (value == 0) return new String(bytes, 0, count, "UTF-8");
            if (value < 0x20 || value > 0x7e) throw new IOException("Non-ASCII ELF loader string");
            bytes[count++] = (byte) value;
        }
        throw new IOException("Unterminated or oversized ELF string");
    }

    private static boolean rangeFits(long offset, long size, long limit) {
        return offset >= 0 && size >= 0 && offset <= limit && size <= limit - offset;
    }
    private static int u16(byte[] b, int o) {
        return (b[o] & 255) | ((b[o + 1] & 255) << 8);
    }
    private static long u32(byte[] b, int o) {
        return ((long) b[o] & 255) | (((long) b[o + 1] & 255) << 8)
                | (((long) b[o + 2] & 255) << 16) | (((long) b[o + 3] & 255) << 24);
    }
    private static long u64(byte[] b, int o) throws IOException {
        long value = 0;
        for (int i = 7; i >= 0; i--) value = (value << 8) | ((long) b[o + i] & 255);
        if (value < 0) throw new IOException("ELF unsigned offset exceeds supported range");
        return value;
    }
    private static final class Segment {
        final long offset, vaddr, filesz;
        Segment(long offset, long vaddr, long filesz) {
            this.offset = offset; this.vaddr = vaddr; this.filesz = filesz;
        }
    }
}
