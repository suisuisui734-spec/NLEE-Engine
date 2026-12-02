package com.winlator.nlee;

import org.junit.Test;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Collections;
import static org.junit.Assert.*;

public class NleeRuntimeDependencyResolverTest {
    private File root() throws Exception {
        File root = Files.createTempDirectory("nlee-runtime-root").toFile();
        File bin = new File(root, "usr/local/bin");
        assertTrue(bin.mkdirs());
        File lib = new File(root, "usr/lib");
        assertTrue(lib.mkdirs());
        return root;
    }

    private File elf(File file, int type, int machine) throws Exception {
        File parent = file.getParentFile();
        if (!parent.isDirectory()) assertTrue(parent.mkdirs());
        try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
            byte[] h = new byte[64];
            h[0]=0x7f; h[1]='E'; h[2]='L'; h[3]='F'; h[4]=2; h[5]=1;
            put16(h,16,type); put16(h,18,machine);
            out.write(h);
        }
        assertTrue(file.setReadable(true, false));
        return file;
    }

    private File dynamicBox64WithInterpreter(File file, String interpreter) throws Exception {
        File parent=file.getParentFile();
        if (!parent.isDirectory()) assertTrue(parent.mkdirs());
        try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
            out.setLength(1024);
            byte[] h=new byte[64];
            h[0]=0x7f; h[1]='E'; h[2]='L'; h[3]='F'; h[4]=2; h[5]=1;
            put16(h,16,3); put16(h,18,183); put64(h,32,64);
            put16(h,52,64); put16(h,54,56); put16(h,56,3);
            out.seek(0); out.write(h);
            byte[] load=new byte[56];
            put32(load,0,1); put64(load,8,0); put64(load,16,0); put64(load,32,1024);
            out.seek(64); out.write(load);
            byte[] dyn=new byte[56];
            put32(dyn,0,2); put64(dyn,8,256); put64(dyn,16,256); put64(dyn,32,16);
            out.seek(120); out.write(dyn);
            byte[] interp=new byte[56];
            put32(interp,0,3); put64(interp,8,400); put64(interp,32,interpreter.length()+1);
            out.seek(176); out.write(interp);
            out.seek(256); writeDynamic(out,0,0);
            out.seek(400); out.write(interpreter.getBytes("US-ASCII")); out.write(0);
        }
        assertTrue(file.setReadable(true,false));
        assertTrue(file.setExecutable(true,false));
        return file;
    }

    private File dynamicBox64(File file, String needed, String runpath) throws Exception {
        File parent=file.getParentFile();
        if (!parent.isDirectory()) assertTrue(parent.mkdirs());
        try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
            out.setLength(1024);
            byte[] h=new byte[64];
            h[0]=0x7f; h[1]='E'; h[2]='L'; h[3]='F'; h[4]=2; h[5]=1;
            put16(h,16,3); put16(h,18,183); put64(h,32,64);
            put16(h,52,64); put16(h,54,56); put16(h,56,2);
            out.seek(0); out.write(h);
            byte[] load=new byte[56];
            put32(load,0,1); put64(load,8,0); put64(load,16,0); put64(load,32,1024);
            out.seek(64); out.write(load);
            byte[] dyn=new byte[56];
            put32(dyn,0,2); put64(dyn,8,256); put64(dyn,16,256); put64(dyn,32,runpath == null ? 64 : 80);
            out.seek(120); out.write(dyn);
            out.seek(256);
            writeDynamic(out,1,1);
            writeDynamic(out,5,512);
            writeDynamic(out,10,256);
            if (runpath != null) writeDynamic(out,29,needed.length()+2);
            writeDynamic(out,0,0);
            byte[] strings=("\0"+needed+"\0"+(runpath == null ? "" : runpath)+"\0").getBytes("US-ASCII");
            out.seek(512); out.write(strings);
        }
        assertTrue(file.setReadable(true,false));
        assertTrue(file.setExecutable(true,false));
        return file;
    }

    private static String describe(NleeRuntimeDependencyResolver.Result r) {
        return "resolved=" + r.resolved + ", missing=" + r.missing
                + ", incompatible=" + r.incompatible + ", unsafe=" + r.unsafe
                + ", interpreter=" + r.interpreterStatus;
    }

    private static void writeDynamic(RandomAccessFile out,long tag,long value)throws Exception{
        byte[] e=new byte[16]; put64(e,0,tag); put64(e,8,value); out.write(e);
    }
    private static void put16(byte[] b,int o,int v){b[o]=(byte)v;b[o+1]=(byte)(v>>>8);}
    private static void put32(byte[] b,int o,long v){for(int i=0;i<4;i++)b[o+i]=(byte)(v >>> (8*i));}
    private static void put64(byte[] b,int o,long v){for(int i=0;i<8;i++)b[o+i]=(byte)(v >>> (8*i));}

    @Test public void resolvesPackagedArm64Library() throws Exception {
        File root=root();
        File binary=dynamicBox64(new File(root,"usr/local/bin/box64"),"libcpu.so",null);
        elf(new File(root,"usr/lib/libcpu.so"),3,183);
        NleeRuntimeDependencyResolver.Result result =
                NleeRuntimeDependencyResolver.inspect(root,binary,Collections.<File>emptyList());
        assertTrue(describe(result), result.ready);
        assertEquals(1,result.resolved.size());
        assertTrue(result.resolved.get(0).contains("usr/lib/libcpu.so"));
    }

    @Test public void reportsMissingLibraryWithoutGuessingSystemFallback() throws Exception {
        File root=root();
        File binary=dynamicBox64(new File(root,"usr/local/bin/box64"),"libnot-in-package.so",null);
        NleeRuntimeDependencyResolver.Result result =
                NleeRuntimeDependencyResolver.inspect(root,binary,Collections.<File>emptyList());
        assertFalse(describe(result), result.ready);
        assertTrue(result.missing.contains("libnot-in-package.so"));
    }

    @Test public void rejectsWrongArchitectureLibrary() throws Exception {
        File root=root();
        File binary=dynamicBox64(new File(root,"usr/local/bin/box64"),"libbad.so",null);
        elf(new File(root,"usr/lib/libbad.so"),3,62);
        NleeRuntimeDependencyResolver.Result result =
                NleeRuntimeDependencyResolver.inspect(root,binary,Collections.<File>emptyList());
        assertFalse(result.ready);
        assertTrue(result.incompatible.contains("libbad.so:wrong-ABI-or-ELF-type"));
    }

    @Test public void resolvesTransitiveLibraryDependencies() throws Exception {
        File root=root();
        File binary=dynamicBox64(new File(root,"usr/local/bin/box64"),"libcpu.so",null);
        dynamicBox64(new File(root,"usr/lib/libcpu.so"),"libsupport.so",null);
        elf(new File(root,"usr/lib/libsupport.so"),3,183);
        NleeRuntimeDependencyResolver.Result result =
                NleeRuntimeDependencyResolver.inspect(root,binary,Collections.<File>emptyList());
        assertTrue(result.ready);
        assertEquals(2,result.resolved.size());
        assertTrue(result.resolved.toString().contains("libsupport.so"));
    }

    @Test public void rejectsRunpathOutsidePackage() throws Exception {
        File root=root();
        File binary=dynamicBox64(new File(root,"usr/local/bin/box64"),"libmissing.so","/system/lib64");
        NleeRuntimeDependencyResolver.Result result =
                NleeRuntimeDependencyResolver.inspect(root,binary,Collections.<File>emptyList());
        assertFalse(result.ready);
        assertTrue(result.unsafe.toString().contains("RPATH/RUNPATH-outside-package"));
    }

    @Test public void resolvesPackageContainedElfInterpreter() throws Exception {
        File root=root();
        File loader=new File(root,"lib/ld-linux-aarch64.so.1");
        File binary=dynamicBox64WithInterpreter(new File(root,"usr/local/bin/box64"),
                "/lib/ld-linux-aarch64.so.1");
        elf(loader,3,183);
        NleeRuntimeDependencyResolver.Result result =
                NleeRuntimeDependencyResolver.inspect(root,binary,Collections.<File>emptyList());
        assertTrue(describe(result),result.ready);
        assertEquals("found:/lib/ld-linux-aarch64.so.1",result.interpreterStatus);
    }

    @Test public void rejectsUnapprovedExternalElfInterpreter() throws Exception {
        File root=root();
        File external=Files.createTempFile("nlee-unapproved-loader",".so").toFile();
        elf(external,3,183);
        File binary=dynamicBox64WithInterpreter(new File(root,"usr/local/bin/box64"),
                external.getAbsolutePath());
        NleeRuntimeDependencyResolver.Result result =
                NleeRuntimeDependencyResolver.inspect(root,binary,Collections.<File>emptyList());
        assertFalse(describe(result),result.ready);
        assertTrue(result.missing.toString().contains("interpreter:"));
    }

    @Test public void rejectsTraversalInElfInterpreterPath() throws Exception {
        File root=root();
        File binary=dynamicBox64WithInterpreter(new File(root,"usr/local/bin/box64"),
                "/lib/../system/bin/linker64");
        NleeRuntimeDependencyResolver.Result result =
                NleeRuntimeDependencyResolver.inspect(root,binary,Collections.<File>emptyList());
        assertFalse(describe(result),result.ready);
        assertTrue(result.missing.toString().contains("interpreter:"));
    }
}
