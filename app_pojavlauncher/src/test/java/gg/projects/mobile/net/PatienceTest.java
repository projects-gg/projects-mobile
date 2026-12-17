package gg.projects.mobile.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import gg.projects.mobile.content.HttpStatusException;

import org.junit.Test;

import java.io.EOFException;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

/** PHONE-058: which broken downloads are tried again, and for how long. */
public class PatienceTest {
    /** A clock that moves only by waiting (or by hand). */
    static final class FakeClock implements Patience.Clock {
        long now = 1_000;
        final List<Long> waited = new ArrayList<>();

        @Override
        public long now() {
            return now;
        }

        @Override
        public void sleep(long ms) throws InterruptedException {
            waited.add(ms);
            now += ms;
        }
    }

    private final FakeClock mClock = new FakeClock();

    /** How often a call that always fails like this was run; its failure comes out as it is. */
    private int runs(IOException failure, long eachTakesMs) throws IOException {
        int[] runs = {0};
        try {
            Patience.retry(() -> {
                runs[0]++;
                mClock.now += eachTakesMs;
                throw failure;
            }, mClock);
            fail("came through");
        } catch (IOException e) {
            assertSame(failure, e);
        }
        return runs[0];
    }

    @Test
    public void aBrokenLineGetsSevenMoreTriesWithGrowingWaits() throws Exception {
        assertEquals(8, runs(new UnknownHostException("resources.download.minecraft.net"), 0));
        assertEquals("[500, 1000, 2000, 4000, 8000, 8000, 8000]", mClock.waited.toString());
    }

    @Test
    public void theDownloadGoesOnOnceTheLineIsBack() throws Exception {
        int[] runs = {0};
        String got = Patience.retry(() -> {
            if (++runs[0] < 4) throw new SocketException("Software caused connection abort");
            return "file";
        }, mClock);
        assertEquals("file", got);
        assertEquals("[500, 1000, 2000]", mClock.waited.toString());
    }

    @Test
    public void nothingComingForFortySecondsEndsIt() throws Exception {
        // Every try times out after 10 seconds: 10, 20.5, 31.5 and 43.5 seconds in.
        assertEquals(4, runs(new SocketTimeoutException("timeout"), 10_000));
    }

    @Test
    public void whatComesInKeepsItGoing() throws Exception {
        try (Patience patience = new Patience(mClock)) {
            for (int i = 0; i < 7; i++) {
                mClock.now += 39_000;
                patience.alive();
                patience.failed(new SocketTimeoutException("timeout"));
            }
            try {
                patience.failed(new SocketTimeoutException("timeout"));
                fail("an eighth try without getting further");
            } catch (SocketTimeoutException expected) {
                // told
            }
            patience.further();
            patience.failed(new SocketTimeoutException("timeout"));
        }
        assertEquals(8, mClock.waited.size());
        assertEquals(500, (long) mClock.waited.get(7));
    }

    @Test
    public void whatCannotPassIsToldAtOnce() throws Exception {
        IOException[] failures = {
                new FileNotFoundException("https://repo1.maven.org/maven2/a.aar"),
                new IOException("Unable to download", new FileNotFoundException("/storage/emulated/0/a: EACCES")),
                new HttpStatusException(403, "https://cdn.projects.gg/a"),
                new HttpStatusException(404, "https://cdn.projects.gg/a"),
                new HttpStatusException(501, "https://cdn.projects.gg/a"),
                new IOException("mods/a.jar: SHA-1 mismatch"),
                new IOException("write failed: ENOSPC (No space left on device)"),
                new SocketException("write failed: ENOSPC (No space left on device)"),
                new InterruptedIOException("thread interrupted"),
        };
        for (IOException failure : failures) assertEquals(failure.toString(), 1, runs(failure, 0));
        assertTrue(mClock.waited.isEmpty());
    }

    @Test
    public void aBusyServerAndACutTransferMayPass() {
        for (int status : new int[]{408, 425, 429, 500, 502, 503, 504}) {
            assertTrue("" + status, Patience.mayPass(new HttpStatusException(status, "https://cdn.projects.gg/a")));
        }
        assertTrue(Patience.mayPass(new EOFException("\\n not found: limit=0 content=")));
        assertTrue(Patience.mayPass(new IOException("Unable to download", new SocketTimeoutException("timeout"))));
        assertFalse(Patience.mayPass(null));
    }

    @Test
    public void aCancelEndsTheWait() throws Exception {
        UnknownHostException failure = new UnknownHostException("piston-data.mojang.com");
        Patience.Clock cancelled = new Patience.Clock() {
            @Override
            public long now() {
                return 0;
            }

            @Override
            public void sleep(long ms) throws InterruptedException {
                throw new InterruptedException();
            }
        };
        try {
            Patience.retry(() -> {
                throw failure;
            }, cancelled);
            fail("came through");
        } catch (InterruptedIOException e) {
            assertSame(failure, e.getCause());
        }
        assertTrue("the thread stays cancelled", Thread.interrupted());
        assertFalse(Patience.lineGone());

        // Cancelled before the wait: none is begun.
        Thread.currentThread().interrupt();
        try {
            assertEquals(1, runs(failure, 0));
        } finally {
            assertTrue(Thread.interrupted());
        }
        assertTrue(mClock.waited.isEmpty());
    }

    @Test
    public void theLineIsGoneOnlyWhenEveryDownloadLostIt() throws Exception {
        assertFalse(Patience.lineGone());
        try (Patience one = new Patience(mClock); Patience other = new Patience(mClock)) {
            one.failed(new SocketException("reset"));
            one.failed(new SocketException("reset"));
            assertFalse("the other one still downloads", Patience.lineGone());
            other.failed(new SocketException("reset"));
            assertTrue(Patience.lineGone());
            other.alive();
            assertFalse(Patience.lineGone());
            other.failed(new SocketException("reset"));
            assertTrue(Patience.lineGone());
        }
        assertFalse(Patience.lineGone());
    }
}
