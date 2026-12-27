package gg.projects.mobile.cloud.items;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;

import gg.projects.mobile.content.Hashes;

/** The server art a phone keeps: only what its name says, and no more than its share of the disk. */
public class ArtFilesTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void aFileThatChangedOnDiskIsNotRead() throws Exception {
        File dir = tmp.newFolder("art");
        ArtFiles files = new ArtFiles(dir, 1000);
        byte[] picture = {1, 2, 3};
        String sha256 = Hashes.sha256Hex(picture);
        assertNull(files.read("a.png", sha256, 100));
        files.keep("a.png", picture);
        assertArrayEquals(picture, files.read("a.png", sha256, 100));
        assertNull("longer than it may be", files.read("a.png", sha256, 2));
        try (FileOutputStream out = new FileOutputStream(new File(dir, "a.png"))) {
            out.write(new byte[]{9, 2, 3});
        }
        assertNull(files.read("a.png", sha256, 100));
        assertFalse(new File(dir, "a.png").exists());
    }

    @Test
    public void whatWasNotUsedForTheLongestGoesFirst() throws Exception {
        File dir = tmp.newFolder("art");
        ArtFiles files = new ArtFiles(dir, 100);
        files.keep("old.png", new byte[40]);
        files.keep("used.png", new byte[40]);
        assertTrue(new File(dir, "old.png").setLastModified(1_000_000));
        assertTrue(new File(dir, "used.png").setLastModified(2_000_000));
        files.keep("new.png", new byte[40]);
        assertNull(files.read("old.png", null, 100));
        assertNotNull(files.read("used.png", null, 100));
        assertNotNull(files.read("new.png", null, 100));
        files.keep("huge.png", new byte[101]);
        assertNull("larger than the whole share", files.read("huge.png", null, 200));
        assertNotNull(files.read("new.png", null, 100));
    }
}
