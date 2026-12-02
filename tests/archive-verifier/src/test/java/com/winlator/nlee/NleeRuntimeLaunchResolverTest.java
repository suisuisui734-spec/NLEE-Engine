package com.winlator.nlee;

import org.junit.Test;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class NleeRuntimeLaunchResolverTest {
    private File store() throws Exception {
        File root = Files.createTempDirectory("nlee-launch-store").toFile();
        File version = new File(root, "box64/0.4.4");
        File binary = new File(version, "usr/local/bin/box64");
        assertTrue(binary.getParentFile().mkdirs());
        elf(binary, 3, 183);
        return root;
    }

    private void elf(File file, int type, int machine) throws Exception {
        try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
            byte[] h = new byte[64];
            h[0]=0x7f; h[1]='E'; h[2]='L'; h[3]='F'; h[4]=2; h[5]=1;
            h[16]=(byte)type; h[17]=(byte)(type >>> 8);
            h[18]=(byte)machine; h[19]=(byte)(machine >>> 8);
            out.write(h);
        }
        assertTrue(file.setReadable(true, false));
        assertTrue(file.setExecutable(true, false));
    }

    private void dynamicElf(File file, String needed) throws Exception {
        try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
            out.setLength(1024);
            byte[] h = new byte[64];
            h[0]=0x7f; h[1]='E'; h[2]='L'; h[3]='F'; h[4]=2; h[5]=1;
            h[16]=3; h[18]=(byte)183; h[32]=64; h[52]=64; h[54]=56; h[56]=2;
            out.seek(0); out.write(h);
            byte[] load = new byte[56]; load[0]=1; load[33]=4;
            out.seek(64); out.write(load);
            byte[] dyn = new byte[56]; dyn[0]=2; dyn[9]=1; dyn[17]=1; dyn[32]=64;
            out.seek(120); out.write(dyn);
            out.seek(256);
            writeDynamic(out, 1, 1);
            writeDynamic(out, 5, 512);
            writeDynamic(out, 10, 256);
            writeDynamic(out, 0, 0);
            out.seek(512); out.write(("\\0" + needed + "\\0").getBytes("US-ASCII"));
        }
        assertTrue(file.setReadable(true, false));
        assertTrue(file.setExecutable(true, false));
    }

    private static void writeDynamic(RandomAccessFile out, long tag, long value) throws Exception {
        byte[] entry = new byte[16];
        for (int i=0;i<8;i++) entry[i]=(byte)(tag >>> (8*i));
        for (int i=0;i<8;i++) entry[8+i]=(byte)(value >>> (8*i));
        out.write(entry);
    }

    @Test public void noPreferenceKeepsWinlatorDefault() {
        NleeRuntimeLaunchResolver.Result r = NleeRuntimeLaunchResolver.inspect(
                null, null, Collections.<String>emptyList(), Collections.<File>emptyList());
        assertEquals(NleeRuntimeLaunchResolver.Decision.USE_WINLATOR_DEFAULT, r.decision);
    }

    @Test public void unavailableSelectionFailsOpen() {
        NleeRuntimeLaunchResolver.Result r = NleeRuntimeLaunchResolver.inspect(
                null, "0.4.4", Collections.<String>emptyList(), Collections.<File>emptyList());
        assertEquals(NleeRuntimeLaunchResolver.Decision.UNAVAILABLE_FALLBACK, r.decision);
    }

    @Test public void unsupportedVersionFailsOpen() {
        NleeRuntimeLaunchResolver.Result r = NleeRuntimeLaunchResolver.inspect(
                null, "0.4.5", Arrays.asList("0.4.5"), Collections.<File>emptyList());
        assertEquals(NleeRuntimeLaunchResolver.Decision.UNAVAILABLE_FALLBACK, r.decision);
    }

    @Test public void validStaticCandidateIsOnlyMarkedReadyForReview() throws Exception {
        File root = store();
        NleeRuntimeLaunchResolver.Result r = NleeRuntimeLaunchResolver.inspect(
                root, "0.4.4", Arrays.asList("0.4.4"), Collections.<File>emptyList());
        assertEquals(NleeRuntimeLaunchResolver.Decision.CANDIDATE_READY_FOR_REVIEW, r.decision);
        assertTrue(r.layout.valid);
        assertTrue(r.dependencies.ready);
        assertTrue(r.reason.contains("not executed"));
    }

    @Test public void missingDynamicDependencyFailsOpen() throws Exception {
        File root = store();
        File binary = new File(root, "box64/0.4.4/usr/local/bin/box64");
        dynamicElf(binary, "libmissing-nlee-test.so");
        NleeRuntimeLaunchResolver.Result r = NleeRuntimeLaunchResolver.inspect(
                root, "0.4.4", Arrays.asList("0.4.4"), Collections.<File>emptyList());
        assertEquals(NleeRuntimeLaunchResolver.Decision.UNAVAILABLE_FALLBACK, r.decision);
        assertTrue(r.dependencies.missing.contains("libmissing-nlee-test.so"));
    }

    @Test public void malformedLayoutFallsBack() throws Exception {
        File root = Files.createTempDirectory("nlee-launch-invalid").toFile();
        File version = new File(root, "box64/0.4.4");
        assertTrue(new File(version, "usr/local/bin").mkdirs());
        NleeRuntimeLaunchResolver.Result r = NleeRuntimeLaunchResolver.inspect(
                root, "0.4.4", Arrays.asList("0.4.4"), Collections.<File>emptyList());
        assertEquals(NleeRuntimeLaunchResolver.Decision.UNAVAILABLE_FALLBACK, r.decision);
        assertTrue(r.reason.contains("layout validation failed"));
    }
}
