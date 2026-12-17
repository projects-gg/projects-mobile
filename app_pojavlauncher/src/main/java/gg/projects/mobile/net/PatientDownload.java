package gg.projects.mobile.net;

import androidx.annotation.Nullable;

import gg.projects.mobile.content.HttpStatusException;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.ProtocolException;
import java.net.URL;

/**
 * PHONE-058: one file over HTTP, riding out a line that breaks ({@link Patience}). What already came is kept: the next
 * try asks for the rest, and only of the same file (If-Range with the server's ETag or date); a server that cannot say
 * sends it whole again. The Java runtime and the game's own jar are 40 MB each, so this is what gets them through a bad
 * connection. Plain Java, JVM-tested.
 */
public final class PatientDownload {
    private static final int TIME_OUT_MS = 10_000;

    public interface Progress {
        /** {@code total} is -1 while the server does not say. {@code done} goes back when a file starts over. */
        void at(long done, long total);
    }

    private final URL mUrl;
    private final File mOut;
    private final byte[] mBuffer;
    private final Progress mProgress;
    private final Patience mPatience;
    /** On disk now, of the file {@link #mSame} names. */
    private long mDone;
    /** The most this download ever had: only more than that is progress. */
    private long mBest;
    /** The server's name for the file's content (a strong ETag or its date), or null. */
    @Nullable private String mSame;

    private PatientDownload(String url, File out, @Nullable byte[] buffer, Progress progress, Patience patience) throws IOException {
        mUrl = new URL(url);
        mOut = out;
        mBuffer = buffer == null ? new byte[64 * 1024] : buffer;
        mProgress = progress;
        mPatience = patience;
    }

    /**
     * Downloads {@code url} into {@code out}. A file the server does not have throws {@link FileNotFoundException}
     * (nothing is written then), another refusal {@link HttpStatusException}, a line that stays broken its own exception.
     */
    public static void toFile(String url, File out, @Nullable byte[] buffer, Progress progress) throws IOException {
        try (Patience patience = new Patience()) {
            toFile(url, out, buffer, progress, patience);
        }
    }

    static void toFile(String url, File out, @Nullable byte[] buffer, Progress progress, Patience patience) throws IOException {
        PatientDownload download = new PatientDownload(url, out, buffer, progress, patience);
        while (true) {
            try {
                download.attempt();
                return;
            } catch (IOException e) {
                if (download.mDone > download.mBest) {
                    download.mBest = download.mDone;
                    patience.further();
                }
                patience.failed(e);
            }
        }
    }

    private void attempt() throws IOException {
        HttpURLConnection connection = (HttpURLConnection) mUrl.openConnection();
        boolean finished = false;
        try {
            connection.setConnectTimeout(TIME_OUT_MS);
            connection.setReadTimeout(TIME_OUT_MS);
            boolean rest = mDone > 0 && mSame != null;
            if (rest) {
                connection.setRequestProperty("Range", "bytes=" + mDone + "-");
                connection.setRequestProperty("If-Range", mSame);
                // The part on disk is plain bytes: the rest has to count them the same way.
                connection.setRequestProperty("Accept-Encoding", "identity");
            }
            int status = connection.getResponseCode();
            if (status == HttpURLConnection.HTTP_NOT_FOUND || status == HttpURLConnection.HTTP_GONE) {
                throw new FileNotFoundException(mUrl.toString());
            }
            boolean append = rest && status == HttpURLConnection.HTTP_PARTIAL;
            if (append && !startsAt(connection.getHeaderField("Content-Range"), mDone) || rest && status == 416) {
                mSame = null;
                throw new ProtocolException("cannot go on from " + mDone + " of " + mUrl);
            }
            if (!append && status != HttpURLConnection.HTTP_OK) throw new HttpStatusException(status, mUrl.toString());
            if (!append) {
                mDone = 0;
                mSame = sameness(connection);
            }
            long length = length(connection.getHeaderField("Content-Length"));
            long total = length < 0 ? -1 : mDone + length;
            try (InputStream in = connection.getInputStream(); FileOutputStream out = new FileOutputStream(mOut, append)) {
                if (!append) mProgress.at(0, total);
                int read;
                while ((read = read(in)) != -1) {
                    out.write(mBuffer, 0, read);
                    mDone += read;
                    mPatience.alive();
                    mProgress.at(mDone, total);
                }
            }
            if (total >= 0 && mDone < total) throw new ProtocolException("cut at " + mDone + " of " + total + ": " + mUrl);
            finished = true;
        } finally {
            if (!finished) connection.disconnect();
        }
    }

    /** A failure while reading is the line's, whatever its type (a cut gzip body is an EOFException, Java's own a plain one). */
    private int read(InputStream in) throws IOException {
        try {
            return in.read(mBuffer);
        } catch (InterruptedIOException e) {
            throw e; // a timeout, or the download was cancelled
        } catch (IOException e) {
            ProtocolException cut = new ProtocolException("cut at " + mDone + ": " + mUrl);
            cut.initCause(e);
            throw cut;
        }
    }

    /** What to ask for the rest with: a strong ETag, else the date; null when the server names neither. */
    @Nullable
    private static String sameness(HttpURLConnection connection) {
        String tag = connection.getHeaderField("ETag");
        if (tag != null && tag.startsWith("\"")) return tag;
        return connection.getHeaderField("Last-Modified");
    }

    /** "bytes 1000-1999/2000" starts at 1000. */
    static boolean startsAt(@Nullable String range, long from) {
        return range != null && range.trim().startsWith("bytes " + from + "-");
    }

    private static long length(@Nullable String header) {
        if (header == null) return -1;
        try {
            return Long.parseLong(header.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
