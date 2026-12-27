package gg.projects.mobile.launch;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import net.kdt.pojavlaunch.utils.FileUtils;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** PHONE-059: the downloads share their folders; the one that loses the race to make one still has its folder. */
public class EnsureDirectoryTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void threadsThatMakeTheSameFolderAllGetIt() throws Exception {
        final int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (int round = 0; round < 300; round++) {
                final File dir = new File(tmp.getRoot(), "libraries/" + round + "/net/minecraft");
                final CyclicBarrier start = new CyclicBarrier(threads);
                List<Future<Void>> all = new ArrayList<>();
                for (int i = 0; i < threads; i++) {
                    all.add(pool.submit((Callable<Void>) () -> {
                        start.await();
                        FileUtils.ensureDirectory(dir);
                        return null;
                    }));
                }
                for (Future<Void> one : all) one.get();
                assertTrue(dir.isDirectory());
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void aFileInTheWayIsStillTold() throws Exception {
        File file = tmp.newFile("taken");
        assertTrue(!FileUtils.ensureDirectorySilently(file));
        try {
            FileUtils.ensureDirectory(new File(file, "inside"));
            fail("made a folder inside a file");
        } catch (IOException expected) {
            // told
        }
    }
}
