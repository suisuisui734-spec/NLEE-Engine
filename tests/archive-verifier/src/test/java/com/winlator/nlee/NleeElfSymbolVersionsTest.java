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
    private static byte[] elfHeader(long shoff,int shnum,long phoff,int phnum) {
        byte[] h=new byte[64];h[0]=0x7f;h[1]='E';h[2]='L';h[3]='F';h[4]=2;h[5]=1;
        p16(h,16,3);p16(h,18,183);p64(h,32,phoff);p64(h,40,shoff);
        p16(h,52,64);p16(h,54,56);p16(h,56,phnum);p16(h,58,64);p16(h,60,shnum);
        return h;
    }
    private static byte[] strings(){return new byte[]{0,'l','i','b','c','.','s','o','.','6',0,'G','L','I','B','C','_','2','.','1','7',0};}
    private static void writeVerneed(RandomAccessFile r)throws Exception{
        byte[] vn=new byte[16];p16(vn,0,1);p16(vn,2,1);p32(vn,4,1);p32(vn,8,16);
        r.seek(320);r.write(vn);
        byte[] va=new byte[16];p16(va,6,2);p32(va,8,11);
        r.write(va);
    }
    private File sectionFixture() throws Exception {
        File f=Files.createTempFile("nlee-verneed-section",".so").toFile();
        try(RandomAccessFile r=new RandomAccessFile(f,"rw")){
            r.setLength(1024);r.seek(0);r.write(elfHeader(512,3,0,0));
            byte[] s=strings();r.seek(256);r.write(s);writeVerneed(r);
            r.seek(512);r.write(new byte[64]);
            byte[] str=new byte[64];p32(str,4,3);p64(str,24,256);p64(str,32,s.length);r.write(str);
            byte[] ver=new byte[64];p32(ver,4,0x6ffffffeL);p64(ver,24,320);p64(ver,32,32);p32(ver,40,1);r.write(ver);
        }return f;
    }
    private File dynamicFixture() throws Exception {
        File f=Files.createTempFile("nlee-verneed-dynamic",".so").toFile();
        try(RandomAccessFile r=new RandomAccessFile(f,"rw")){
            r.setLength(1024);r.seek(0);r.write(elfHeader(0,0,128,2));
            byte[] load=new byte[56];p32(load,0,1);p64(load,8,0);p64(load,16,0);p64(load,32,1024);p64(load,40,1024);
            r.seek(128);r.write(load);
            byte[] dynph=new byte[56];p32(dynph,0,2);p64(dynph,8,384);p64(dynph,16,384);p64(dynph,32,80);p64(dynph,40,80);r.write(dynph);
            byte[] s=strings();r.seek(256);r.write(s);writeVerneed(r);
            r.seek(384);writeDynamic(r,5,256);writeDynamic(r,10,s.length);
            writeDynamic(r,0x6ffffffeL,320);writeDynamic(r,0x6fffffffL,1);writeDynamic(r,0,0);
        }return f;
    }
    private static void writeDynamic(RandomAccessFile r,long tag,long value)throws Exception{
        byte[] d=new byte[16];p64(d,0,tag);p64(d,8,value);r.write(d);
    }
    @Test public void readsGlibcVersionRequirementFromSections() throws Exception {
        NleeElfSymbolVersions v=NleeElfSymbolVersions.inspect(sectionFixture());
        assertEquals(1,v.requirements.size());assertEquals("GLIBC_2.17",v.requirements.get(0));
        assertFalse(v.dynamicMetadataFound);
    }
    @Test public void readsRequirementsWhenSectionHeadersAreStripped() throws Exception {
        NleeElfSymbolVersions v=NleeElfSymbolVersions.inspect(dynamicFixture());
        assertEquals(1,v.requirements.size());assertEquals("GLIBC_2.17",v.requirements.get(0));
        assertTrue(v.dynamicMetadataFound);
    }
    @Test public void rejectsOutOfRangeDynamicStringOffset() throws Exception {
        File f=dynamicFixture();
        try(RandomAccessFile r=new RandomAccessFile(f,"rw")){r.seek(320+16+8);r.write(new byte[]{100,0,0,0});}
        try{NleeElfSymbolVersions.inspect(f);fail("Expected malformed string offset rejection");}
        catch(java.io.IOException expected){assertTrue(expected.getMessage().contains("string"));}
    }
}
