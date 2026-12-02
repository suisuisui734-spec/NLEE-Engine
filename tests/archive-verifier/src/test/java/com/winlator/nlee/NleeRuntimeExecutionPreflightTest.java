package com.winlator.nlee;

import org.junit.Test;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class NleeRuntimeExecutionPreflightTest {
    private File[] fixture() throws Exception {
        File app = Files.createTempDirectory("nlee-app-files").toFile();
        File root = new File(app, "nlee-runtimes/box64/0.4.4");
        File binary = new File(root, "usr/local/bin/box64");
        assertTrue(binary.getParentFile().mkdirs());
        try (RandomAccessFile out = new RandomAccessFile(binary, "rw")) {
            byte[] elf = new byte[64];
            elf[0]=0x7f; elf[1]='E'; elf[2]='L'; elf[3]='F'; elf[4]=2; elf[5]=1;
            elf[16]=3; elf[18]=(byte)183;
            out.write(elf);
        }
        assertTrue(binary.setReadable(true, false));
        assertTrue(binary.setExecutable(true, false));
        assertTrue(root.setExecutable(true, false));
        return new File[]{app, root, binary};
    }

    private String mount(String point, String superOptions) {
        return "36 25 0:32 / " + point + " rw,nosuid,nodev - ext4 /dev/block/dm-0 " + superOptions;
    }

    @Test public void noexecMountBlocksCandidate() throws Exception {
        File[] f=fixture();
        NleeRuntimeExecutionPreflight.Result r=NleeRuntimeExecutionPreflight.inspect(
                f[0],f[1],f[2],mount("/","rw") + "\n" + mount(f[0].getPath(),"rw,noexec"));
        assertEquals(NleeRuntimeExecutionPreflight.Status.BLOCKED,r.status);
        assertTrue(r.reason.contains("noexec"));
    }

    @Test public void moreSpecificExecutableMountOverridesParentMount() throws Exception {
        File[] f=fixture();
        NleeRuntimeExecutionPreflight.Result r=NleeRuntimeExecutionPreflight.inspect(
                f[0],f[1],f[2],mount("/","rw,noexec") + "\n" + mount(f[0].getPath(),"rw"));
        assertEquals(NleeRuntimeExecutionPreflight.Status.ELIGIBLE_FOR_DEVICE_TEST,r.status);
        assertTrue(r.reason.contains("SELinux"));
    }

    @Test public void missingMountEvidenceIsUnknown() throws Exception {
        File[] f=fixture();
        NleeRuntimeExecutionPreflight.Result r=NleeRuntimeExecutionPreflight.inspect(
                f[0],f[1],f[2],"");
        assertEquals(NleeRuntimeExecutionPreflight.Status.UNKNOWN,r.status);
    }

    @Test public void executableOutsidePrivateRootIsBlocked() throws Exception {
        File[] f=fixture();
        File outside=Files.createTempFile("nlee-outside",".elf").toFile();
        NleeRuntimeExecutionPreflight.Result r=NleeRuntimeExecutionPreflight.inspect(
                f[0],f[1],outside,mount("/","rw"));
        assertEquals(NleeRuntimeExecutionPreflight.Status.BLOCKED,r.status);
    }
}
