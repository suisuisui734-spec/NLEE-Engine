package com.winlator.nlee;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.IOException;
import static org.junit.Assert.*;

public class NleeInstallRecoveryTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private static final class Ops implements NleeInstallRecovery.FileOperations {
        public File[] children(File dir) { return dir.listFiles(); }
        public boolean exists(File f) { return f.exists(); }
        public boolean isDirectory(File f) { return f.isDirectory(); }
        public boolean isSymlink(File f) { return false; }
        public long lastModified(File f) { return f.lastModified(); }
        public void deleteTree(File f) throws IOException {
            if (f.isDirectory()) {
                File[] children=f.listFiles();
                if(children!=null) for(File child:children) deleteTree(child);
            }
            if (f.exists() && !f.delete()) throw new IOException("delete failed");
        }
    }

    private static File make(File parent, String name, long modified) throws Exception {
        File f=new File(parent,name);
        if(name.endsWith(".tar.zst")) {
            assertTrue(f.createNewFile());
        } else {
            assertTrue(f.mkdir());
            File payload=new File(f,"payload");
            assertTrue(payload.createNewFile());
        }
        assertTrue(f.setLastModified(modified));
        return f;
    }

    @Test public void removesOnlyOldInstallerTemporaryArtifacts() throws Exception {
        File store=temporary.newFolder();
        File box64=new File(store,"box64"); assertTrue(box64.mkdir());
        long now=System.currentTimeMillis();
        File oldStage=make(box64,".staging-old",now-48*60*60*1000L);
        File oldPointer=make(box64,".active-old",now-48*60*60*1000L);
        File recentStage=make(box64,".staging-recent",now-60*60*1000L);
        File active=new File(box64,"active"); assertTrue(active.createNewFile());
        File version=make(box64,"0.4.4",now-48*60*60*1000L);
        File oldSnapshot=make(store,".package-old.tar.zst",now-48*60*60*1000L);
        File recentSnapshot=make(store,".package-recent.tar.zst",now-60*60*1000L);

        int removed=NleeInstallRecovery.cleanup(store,new Ops(),now,
                NleeInstallRecovery.DEFAULT_STALE_AGE_MILLIS);

        assertEquals(3,removed);
        assertFalse(oldStage.exists());
        assertFalse(oldPointer.exists());
        assertFalse(oldSnapshot.exists());
        assertTrue(recentStage.exists());
        assertTrue(recentSnapshot.exists());
        assertTrue(active.exists());
        assertTrue(version.exists());
    }

    @Test public void ignoresUnknownDirectoriesAndFutureTimestamps() throws Exception {
        File store=temporary.newFolder();
        File unknown=new File(store,"other"); assertTrue(unknown.mkdir());
        File suspicious=make(unknown,".staging-old",1L);
        File box64=new File(store,"box64"); assertTrue(box64.mkdir());
        long now=System.currentTimeMillis();
        File future=make(box64,".staging-future",now+60*60*1000L);
        int removed=NleeInstallRecovery.cleanup(store,new Ops(),now,
                NleeInstallRecovery.DEFAULT_STALE_AGE_MILLIS);
        assertEquals(0,removed);
        assertTrue(suspicious.exists());
        assertTrue(future.exists());
    }

    @Test public void rejectsInvalidRecoveryArguments() throws Exception {
        try {
            NleeInstallRecovery.cleanup(temporary.newFolder(),new Ops(),100,-1);
            fail("expected invalid stale age");
        } catch(IOException expected) {
            assertTrue(expected.getMessage().contains("Invalid"));
        }
    }
}
