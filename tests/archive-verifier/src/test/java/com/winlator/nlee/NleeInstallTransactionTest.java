package com.winlator.nlee;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import static org.junit.Assert.*;

public class NleeInstallTransactionTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private static void write(File f, String s) throws IOException {
        try (FileWriter w = new FileWriter(f)) { w.write(s); }
    }
    private static String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), "UTF-8");
    }
    private static void delete(File f) throws IOException {
        if (f.isDirectory()) {
            File[] children=f.listFiles();
            if(children!=null) for(File child:children) delete(child);
        }
        Files.deleteIfExists(f.toPath());
    }
    private NleeInstallTransaction.FileOperations realOps() {
        return new NleeInstallTransaction.FileOperations() {
            public void rename(File from, File to) throws IOException {
                Files.move(from.toPath(),to.toPath(),StandardCopyOption.ATOMIC_MOVE);
            }
            public void deleteTree(File target) throws IOException { delete(target); }
        };
    }
    @Test public void successfulInstallPublishesThenActivates() throws Exception {
        File root=temporary.newFolder(), staging=new File(root,".staging");
        assertTrue(staging.mkdir()); write(new File(staging,"payload"),"new");
        File destination=new File(root,"2.0"), temp=new File(root,".active-new"), active=new File(root,"active");
        write(temp,"2.0\n"); write(active,"1.0\n");
        NleeInstallTransaction.publishAndActivate(staging,destination,temp,active,realOps());
        assertTrue(new File(destination,"payload").isFile());
        assertEquals("2.0\n",read(active));
        assertFalse(staging.exists());
    }
    @Test public void activationFailureRemovesNewVersionAndPreservesOldPointer() throws Exception {
        File root=temporary.newFolder(), staging=new File(root,".staging");
        assertTrue(staging.mkdir()); write(new File(staging,"payload"),"new");
        File destination=new File(root,"2.0"), temp=new File(root,".active-new"), active=new File(root,"active");
        write(temp,"2.0\n"); write(active,"1.0\n");
        NleeInstallTransaction.FileOperations failing=new NleeInstallTransaction.FileOperations() {
            int calls;
            public void rename(File from,File to) throws IOException {
                if(++calls==2) throw new IOException("injected activation failure");
                Files.move(from.toPath(),to.toPath(),StandardCopyOption.ATOMIC_MOVE);
            }
            public void deleteTree(File target) throws IOException { delete(target); }
        };
        try {
            NleeInstallTransaction.publishAndActivate(staging,destination,temp,active,failing);
            fail("expected activation failure");
        } catch(IOException expected) {
            assertTrue(expected.getMessage().contains("previous runtime retained"));
        }
        assertEquals("1.0\n",read(active));
        assertFalse(destination.exists());
    }
    @Test public void publicationFailureLeavesOldPointerAndStagingUntouched() throws Exception {
        File root=temporary.newFolder(), staging=new File(root,".staging");
        assertTrue(staging.mkdir());
        File destination=new File(root,"2.0"), temp=new File(root,".active-new"), active=new File(root,"active");
        write(temp,"2.0\n"); write(active,"1.0\n");
        NleeInstallTransaction.FileOperations failing=new NleeInstallTransaction.FileOperations() {
            public void rename(File from,File to) throws IOException { throw new IOException("injected publish failure"); }
            public void deleteTree(File target) throws IOException { delete(target); }
        };
        try {
            NleeInstallTransaction.publishAndActivate(staging,destination,temp,active,failing);
            fail("expected publication failure");
        } catch(IOException expected) {
            assertTrue(expected.getMessage().contains("injected publish failure"));
        }
        assertEquals("1.0\n",read(active));
        assertTrue(staging.isDirectory());
        assertFalse(destination.exists());
    }
}
