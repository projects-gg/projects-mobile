package gg.projects.mobile.net;

import androidx.annotation.Nullable;

import gg.projects.mobile.content.HttpStatusException;
import gg.projects.mobile.join.FailureKind;

import java.io.Closeable;
import java.io.EOFException;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * PHONE-058 (the launcher's NET-HEAL): whether a broken download is tried again, and for how long. A first start
 * fetches some 5,400 files, and one dropped transfer used to end it with "check your internet": a phone that goes from
 * Wi-Fi to mobile data breaks every open connection. Now a line that breaks (no connection, a timeout, a cut transfer, a
 * busy server) gets seven more tries with growing waits, while something came within the last {@link #PATIENCE_MS}. A
 * missing file, a refusal, a damaged file, a full disk and a cancel (the thread's interrupt) are told at once. One object
 * per download, used by one thread and closed at its end. Plain Java, JVM-tested.
 */
public final class Patience implements Closeable {
    /** The waits before the second to the eighth try: 31.5 seconds in all, longer than a change of networks takes. */
    static final long[] WAITS_MS = {500, 1_000, 2_000, 4_000, 8_000, 8_000, 8_000};
    /** With nothing at all coming for this long the line counts as gone (tries that time out end here). */
    static final long PATIENCE_MS = 40_000;

    /** The clock and the wait, so the tests do not have to wait. */
    public interface Clock {
        long now();

        void sleep(long ms) throws InterruptedException;
    }

    /** What {@link #retry} runs. */
    public interface Call<T> {
        T run() throws IOException;
    }

    private static final Clock SYSTEM = new Clock() {
        @Override
        public long now() {
            return System.nanoTime() / 1_000_000;
        }

        @Override
        public void sleep(long ms) throws InterruptedException {
            Thread.sleep(ms);
        }
    };

    private static final AtomicInteger sOpen = new AtomicInteger();
    private static final AtomicInteger sBroken = new AtomicInteger();

    private final Clock mClock;
    private int mFailures;
    private long mSince;
    private boolean mBroken;

    public Patience() {
        this(SYSTEM);
    }

    public Patience(@Nullable Clock clock) {
        mClock = clock == null ? SYSTEM : clock;
        mSince = mClock.now();
        sOpen.incrementAndGet();
    }

    /** Every download running now lost its line and is trying to get it back: the progress line says so. */
    public static boolean lineGone() {
        int broken = sBroken.get();
        return broken > 0 && broken >= sOpen.get();
    }

    /** Something is coming: the line is not gone. */
    public void alive() {
        mSince = mClock.now();
        broken(false);
    }

    /** The download is further than it has ever been: all its tries are back. */
    public void further() {
        mFailures = 0;
    }

    /** Waits before the next try; throws {@code failure} when there is none. A cancel during the wait ends it. */
    public void failed(IOException failure) throws IOException {
        if (!mayPass(failure) || mFailures >= WAITS_MS.length || mClock.now() - mSince > PATIENCE_MS
                || Thread.currentThread().isInterrupted()) {
            throw failure;
        }
        broken(true);
        try {
            mClock.sleep(WAITS_MS[mFailures++]);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            InterruptedIOException cancelled = new InterruptedIOException("cancelled");
            cancelled.initCause(failure);
            throw cancelled;
        }
    }

    private void broken(boolean broken) {
        if (mBroken == broken) return;
        mBroken = broken;
        sBroken.addAndGet(broken ? 1 : -1);
    }

    @Override
    public void close() {
        broken(false);
        sOpen.decrementAndGet();
    }

    /** Runs {@code call} until it comes through or its patience ends. */
    public static <T> T retry(Call<T> call) throws IOException {
        return retry(call, SYSTEM);
    }

    static <T> T retry(Call<T> call, Clock clock) throws IOException {
        try (Patience patience = new Patience(clock)) {
            while (true) {
                try {
                    return call.run();
                } catch (IOException e) {
                    patience.failed(e);
                }
            }
        }
    }

    /** A failure that may pass by itself: the line's, or a busy server's. */
    public static boolean mayPass(@Nullable Throwable failure) {
        boolean cut = false;
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof FileNotFoundException) return false; // 404 and 410, and a folder that cannot be written
            if (t instanceof InterruptedIOException && !(t instanceof SocketTimeoutException)) return false;
            if (t instanceof HttpStatusException) return busy(((HttpStatusException) t).status);
            if (t instanceof EOFException) cut = true;
        }
        return FailureKind.isNetwork(failure, cut); // never a full disk
    }

    private static boolean busy(int status) {
        return status == 408 || status == 425 || status == 429 || status == 500 || (status >= 502 && status <= 504);
    }
}
