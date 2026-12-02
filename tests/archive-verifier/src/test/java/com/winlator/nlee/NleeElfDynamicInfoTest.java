package com.winlator.nlee;

import org.junit.Test;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class NleeElfDynamicInfoTest {
    private File dynamicElf() throws Exception {
        File file = Files.createTempFile("nlee-elf-dynamic", ".so").toFile();
        try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
            out.setLength(512);
            byte[] h = new byte[64];
            h[0]=0x7f; h[1]='E'; h[2]='L'; h[3]='F'; h[4]=2; h[5]=1;
            put16(h,16,3); put16(h,18,183); put64(h,32,64);
            put16(h,52,64); put16(h,54,56); put16(h,56,2);
            out.seek(0); out.write(h);
            byte[] load = new byte[56];
            put32(load,0,1); put64(load,8,0); put64(load,16,0); put64(load,32,512);
            out.seek(64); out.write(load);
            byte[] dyn = new byte[56];
            put32(dyn,0,2); put64(dyn,8,128); put64(dyn,16,128); put64(dyn,32,64);
            out.seek(120); out.write(dyn);
            out.seek(128);
            writeDynamic(out,1,1);       // DT_NEEDED -> libc.so
            writeDynamic(out,5,256);     // DT_STRTAB
            writeDynamic(out,10,16);     // DT_STRSZ
            writeDynamic(out,0,0);       // DT_NULL
            out.seek(256); out.write(new byte[]{0,'l','i','b','c','.','s','o',0,
                    'l','i','b','m','.','s','o',0});
        }
        return file;
    }

    private static void writeDynamic(RandomAccessFile out, long tag, long value) throws Exception {
        byte[] entry = new byte[16]; put64(entry,0,tag); put64(entry,8,value); out.write(entry);
    }
    private static void put16(byte[] b,int o,int v) { b[o]=(byte)v; b[o+1]=(byte)(v>>>8); }
    private static void put32(byte[] b,int o,long v) {
        for(int i=0;i<4;i++) b[o+i]=(byte)(v >>> (8*i));
    }
    private static void put64(byte[] b,int o,long v) {
        for(int i=0;i<8;i++) b[o+i]=(byte)(v >>> (8*i));
    }

    @Test public void readsNeededLibrariesFromDynamicTable() throws Exception {
        NleeElfDynamicInfo info = NleeElfDynamicInfo.inspect(dynamicElf());
        assertTrue(info.dynamicallyLinked);
        assertEquals(1, info.neededLibraries.size());
        assertEquals("libc.so", info.neededLibraries.get(0));
        assertNull(info.interpreter);
        assertNull(info.rpath);
        assertNull(info.runpath);
    }

    @Test public void rejectsDynamicStringTableOutsideLoadSegment() throws Exception {
        File file = dynamicElf();
        try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
            out.seek(128 + 16 + 8);
            byte[] address = new byte[8]; put64(address,0,9000); out.write(address);
        }
        try {
            NleeElfDynamicInfo.inspect(file);
            fail("Expected out-of-range dynamic string table rejection");
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage().contains("string table"));
        }
    }

    @Test public void acceptsStaticElfWithoutDynamicSegment() throws Exception {
        File file = Files.createTempFile("nlee-elf-static", ".bin").toFile();
        byte[] header = new byte[64];
        header[0]=0x7f; header[1]='E'; header[2]='L'; header[3]='F'; header[4]=2; header[5]=1;
        put16(header,16,2); put16(header,18,183);
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(file)) { out.write(header); }
        NleeElfDynamicInfo info = NleeElfDynamicInfo.inspect(file);
        assertFalse(info.dynamicallyLinked);
        assertTrue(info.neededLibraries.isEmpty());
    }
}
