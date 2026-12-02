package com.winlator.nlee;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Bounded ELF64 reader for GNU version requirements from sections and PT_DYNAMIC. */
public final class NleeElfSymbolVersions {
    private static final long PT_LOAD=1, PT_DYNAMIC=2, DT_NULL=0, DT_STRTAB=5,
            DT_STRSZ=10, DT_VERNEED=0x6ffffffeL, DT_VERNEEDNUM=0x6fffffffL,
            SHT_STRTAB=3, SHT_GNU_VERNEED=0x6ffffffeL;
    private static final int EH=64, PH=56, SH=64, MAX_HEADERS=4096,
            MAX_BYTES=4*1024*1024, MAX_REQ=16384, MAX_STRING=4096;
    public final List<String> requirements;
    public final boolean dynamicMetadataFound;
    private NleeElfSymbolVersions(List<String> values, boolean dynamicFound) {
        requirements=Collections.unmodifiableList(new ArrayList<>(values));
        dynamicMetadataFound=dynamicFound;
    }

    public static NleeElfSymbolVersions inspect(File file) throws IOException {
        if(file==null || !file.isFile() || file.length()<EH) throw new IOException("ELF file is missing or truncated");
        try(RandomAccessFile in=new RandomAccessFile(file,"r")) {
            byte[] h=readAt(in,0,EH); validateHeader(h);
            long fileSize=in.length();
            List<String> names=new ArrayList<>();
            boolean dynamicFound=parseDynamic(in,h,fileSize,names);
            if(!dynamicFound) parseSections(in,h,fileSize,names);
            return new NleeElfSymbolVersions(names,dynamicFound);
        }
    }

    private static void validateHeader(byte[] h) throws IOException {
        if((h[0]&255)!=0x7f || h[1]!='E'||h[2]!='L'||h[3]!='F'||(h[4]&255)!=2||(h[5]&255)!=1)
            throw new IOException("Expected ELF64 little-endian input");
    }

    private static boolean parseDynamic(RandomAccessFile in, byte[] h, long fileSize, List<String> out) throws IOException {
        long phoff=u64(h,32); int phentsize=u16(h,54), phnum=u16(h,56);
        if(phnum==0) return false;
        if(phnum>MAX_HEADERS || phentsize<PH || !fits(phoff,(long)phentsize*phnum,fileSize))
            throw new IOException("Invalid ELF program-header table");
        long dynOff=-1,dynSize=0;
        List<long[]> loads=new ArrayList<>();
        for(int i=0;i<phnum;i++) {
            byte[] p=readAt(in,phoff+(long)i*phentsize,PH);
            long type=u32(p,0), offset=u64(p,8), vaddr=u64(p,16), filesz=u64(p,32), memsz=u64(p,40);
            if(filesz>memsz || !fits(offset,filesz,fileSize)) throw new IOException("Invalid ELF segment bounds");
            if(type==PT_LOAD) loads.add(new long[]{vaddr,filesz,offset});
            if(type==PT_DYNAMIC) { if(dynOff!=-1) throw new IOException("Multiple PT_DYNAMIC segments"); dynOff=offset; dynSize=filesz; }
        }
        if(dynOff<0) return false;
        if(dynSize>MAX_BYTES || dynSize%16!=0) throw new IOException("Invalid PT_DYNAMIC size");
        long strVa=-1,strSize=-1,verNeedVa=-1,verNeedNum=-1;
        for(long pos=0;pos<dynSize;pos+=16) {
            byte[] d=readAt(in,dynOff+pos,16); long tag=u64(d,0), value=u64(d,8);
            if(tag==DT_NULL) break;
            if(tag==DT_STRTAB) strVa=value;
            else if(tag==DT_STRSZ) strSize=value;
            else if(tag==DT_VERNEED) verNeedVa=value;
            else if(tag==DT_VERNEEDNUM) verNeedNum=value;
        }
        if(verNeedVa<0 && verNeedNum<0) return false;
        if(verNeedVa<0 || verNeedNum<0 || verNeedNum>MAX_REQ || strVa<0 || strSize<1 || strSize>MAX_BYTES)
            throw new IOException("Incomplete or invalid DT_VERNEED metadata");
        long strOff=mapVirtual(strVa,strSize,loads);
        if(!fits(strOff,strSize,fileSize)) throw new IOException("DT_STRTAB exceeds ELF file");
        long needOff=mapVirtual(verNeedVa,16,loads);
        parseVerneed(in,needOff,MAX_BYTES,strOff,strSize,(int)verNeedNum,out);
        return true;
    }

    private static long mapVirtual(long address,long length,List<long[]> loads) throws IOException {
        for(long[] load:loads) {
            long start=load[0], size=load[1], offset=load[2];
            if(address>=start && address-start<=size && length<=size-(address-start)) {
                long mapped=offset+(address-start);
                if(mapped<offset) break;
                return mapped;
            }
        }
        throw new IOException("ELF virtual address is not backed by a PT_LOAD segment");
    }

    private static void parseSections(RandomAccessFile in,byte[] h,long fileSize,List<String> out) throws IOException {
        long shoff=u64(h,40); int shentsize=u16(h,58), shnum=u16(h,60);
        if(shnum==0) return;
        if(shnum>MAX_HEADERS || shentsize<SH || !fits(shoff,(long)shentsize*shnum,fileSize))
            throw new IOException("Invalid ELF section-header table");
        for(int i=0;i<shnum;i++) {
            byte[] s=readAt(in,shoff+(long)i*shentsize,SH);
            if(u32(s,4)!=SHT_GNU_VERNEED) continue;
            long off=u64(s,24), size=u64(s,32), link=u32(s,40);
            if(size>MAX_BYTES || !fits(off,size,fileSize) || link>=shnum) throw new IOException("Invalid GNU version section");
            byte[] str=readAt(in,shoff+link*shentsize,SH);
            if(u32(str,4)!=SHT_STRTAB) throw new IOException("GNU version section has no linked string table");
            long so=u64(str,24), ss=u64(str,32);
            if(ss<1 || ss>MAX_BYTES || !fits(so,ss,fileSize)) throw new IOException("Invalid ELF string table");
            parseVerneed(in,off,size,so,ss,-1,out);
        }
    }

    private static void parseVerneed(RandomAccessFile in,long base,long size,long strings,long stringSize,
            int expectedRecords,List<String> out) throws IOException {
        long cursor=0; int records=0;
        while(cursor<size && (expectedRecords<0 || records<expectedRecords)) {
            if(++records>MAX_REQ || size-cursor<16) throw new IOException("Invalid GNU version requirement chain");
            byte[] vn=readAt(in,base+cursor,16);
            int count=u16(vn,2); long aux=u32(vn,8), next=u32(vn,12);
            if(count>MAX_REQ || (count>0 && (aux<16 || aux>=size-cursor))) throw new IOException("Invalid GNU version auxiliary offset");
            long ac=cursor+aux;
            for(int j=0;j<count;j++) {
                if(ac<cursor || ac>size-16) throw new IOException("GNU version auxiliary entry exceeds bounds");
                byte[] va=readAt(in,base+ac,16);
                String name=readString(in,strings,stringSize,u32(va,8));
                if(!out.contains(name)) out.add(name);
                long an=u32(va,12);
                if(j+1<count) { if(an<16 || an>size-ac) throw new IOException("Invalid GNU version auxiliary chain"); ac+=an; }
            }
            if(records==expectedRecords) break;
            if(next==0) { if(expectedRecords>=0) throw new IOException("Truncated DT_VERNEED chain"); break; }
            if(next<16 || next>size-cursor) throw new IOException("Invalid GNU version requirement chain");
            cursor+=next;
        }
        if(expectedRecords>=0 && records!=expectedRecords) throw new IOException("DT_VERNEED count mismatch");
    }

    private static String readString(RandomAccessFile in,long base,long size,long rel) throws IOException {
        if(rel<0 || rel>=size) throw new IOException("Invalid ELF version string offset");
        int max=(int)Math.min(MAX_STRING,size-rel); byte[] b=new byte[max]; in.seek(base+rel); int n=0;
        while(n<max) { int c=in.read(); if(c<0) throw new IOException("Truncated ELF version string");
            if(c==0) { if(n==0) throw new IOException("Empty ELF version name"); return new String(b,0,n,"UTF-8"); }
            if(c<0x20 || c>0x7e) throw new IOException("Invalid ELF version string"); b[n++]=(byte)c; }
        throw new IOException("Unterminated ELF version string");
    }
    private static byte[] readAt(RandomAccessFile in,long off,int len) throws IOException { byte[] b=new byte[len]; in.seek(off); in.readFully(b); return b; }
    private static boolean fits(long o,long n,long limit) { return o>=0 && n>=0 && o<=limit && n<=limit-o; }
    private static int u16(byte[] b,int o) { return (b[o]&255)|((b[o+1]&255)<<8); }
    private static long u32(byte[] b,int o) { return ((long)b[o]&255)|(((long)b[o+1]&255)<<8)|(((long)b[o+2]&255)<<16)|(((long)b[o+3]&255)<<24); }
    private static long u64(byte[] b,int o) throws IOException { long v=0; for(int i=7;i>=0;i--) v=(v<<8)|((long)b[o+i]&255); if(v<0) throw new IOException("ELF offset exceeds supported range"); return v; }
}
