package com.winlator.nlee;

import org.junit.Test;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class NleeElfSymbolVersionsTest {
    private static void p16(byte[] b,int o,int v){b[o]=(byte)v;b[o+1]=(byte)(v>>>8);}
    private static void p32(byte[] b,int o,long v){for(int i=0;i<4;i++)b[o+i]=(byte)(v>>>(8*i));}
    private static void p64(byte[] b,int o,long v){for(int i=0;i<8;i++)b[o+i]=(byte)(v>>>(8*i));}

    private File fixture() throws Exception {
        File f=Files.createTempFile("nlee-verneed",".so").toFile();
        try(RandomAccessFile r=new RandomAccessFile(f,"rw")){
            r.setLength(1024);
            byte[] h=new byte[64]; h[0]=0x7f;h[1]='E';h[2]='L';h[3]='F';h[4]=2;h[5]=1;
            p16(h,16,3);p16(h,18,183);p64(h,40,512);p16(h,52,64);p16(h,58,64);p16(h,60,3);
            r.seek(0);r.write(h);
            byte[] strings=new byte[]{0,'l','i','b','c','.','s','o','.','6',0,
                    'G','L','I','B','C','_','2','.','1','7',0};
            r.seek(256);r.write(strings);
            byte[] vn=new byte[16];p16(vn,0,1);p16(vn,2,1);p32(vn,4,1);p32(vn,8,16);
            r.seek(320);r.write(vn);
            byte[] va=new byte[16];p32(va,0,0);p16(va,6,2);p32(va,8,11);p32(va,12,0);
            r.write(va);
            byte[] sh0=new byte[64];r.seek(512);r.write(sh0);
            byte[] sh1=new byte[64];p32(sh1,4,3);p64(sh1,24,256);p64(sh1,32,strings.length);
            r.write(sh1);
            byte[] sh2=new byte[64];p32(sh2,4,0x6ffffffeL);p64(sh2,24,320);p64(sh2,32,32);p32(sh2,40,1);
            r.write(sh2);
        }
        return f;
    }

    @Test public void readsGlibcVersionRequirement() throws Exception {
        NleeElfSymbolVersions versions=NleeElfSymbolVersions.inspect(fixture());
        assertEquals(1,versions.requirements.size());
        assertEquals("GLIBC_2.17",versions.requirements.get(0));
    }

    @Test public void rejectsOutOfRangeVersionString() throws Exception {
        File f=fixture();
        try(RandomAccessFile r=new RandomAccessFile(f,"rw")){r.seek(320+16+8);r.write(new byte[]{100,0,0,0});}
        try { NleeElfSymbolVersions.inspect(f); fail("Expected malformed string offset rejection"); }
        catch(java.io.IOException expected){assertTrue(expected.getMessage().contains("string"));}
    }
}
