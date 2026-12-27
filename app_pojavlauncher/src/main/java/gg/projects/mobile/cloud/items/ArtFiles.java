package gg.projects.mobile.cloud.items;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;

import gg.projects.mobile.content.AtomicFiles;
import gg.projects.mobile.content.Hashes;

/**
 * The server art this phone keeps (pictures and documents, named by what is in them), up to a size: the ones not used for
 * the longest time go first. A file that is not what its name says is not read. Plain Java, JVM-tested; background only.
 */
final class ArtFiles {
    static final long KEEP_BYTES = 48L << 20;

    private final File mDir;
    private final long mKeep;

    ArtFiles(File dir) {
        this(dir, KEEP_BYTES);
    }

    ArtFiles(File dir, long keep) {
        mDir = dir;
        mKeep = keep;
    }

    /** The bytes kept under {@code name}, checked against {@code sha256} when one is given; null when they are not there. */
    @Nullable
    synchronized byte[] read(String name, @Nullable String sha256, long limit) {
        File file = new File(mDir, name);
        if (!file.isFile() || file.length() > limit) return null;
        try {
            byte[] bytes = AtomicFiles.read(file, limit);
            if (sha256 != null && !sha256.equals(Hashes.sha256Hex(bytes))) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
                return null;
            }
            // Used just now: the oldest go first.
            //noinspection ResultOfMethodCallIgnored
            file.setLastModified(System.currentTimeMillis());
            return bytes;
        } catch (IOException e) {
            return null;
        }
    }

    /** Keeps {@code bytes} (a full disk keeps nothing; the art still shows this time). */
    synchronized void keep(String name, byte[] bytes) {
        if (bytes.length > mKeep) return;
        try {
            AtomicFiles.write(new File(mDir, name), bytes);
        } catch (IOException e) {
            return;
        }
        File[] files = mDir.listFiles();
        if (files == null) return;
        long total = 0;
        for (File file : files) total += file.length();
        if (total <= mKeep) return;
        final File[] byAge = files.clone();
        final long[] ages = new long[byAge.length];
        Integer[] order = new Integer[byAge.length];
        for (int i = 0; i < byAge.length; i++) {
            ages[i] = byAge[i].lastModified();
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> Long.compare(ages[a], ages[b]));
        for (int i : order) {
            if (total <= mKeep) return;
            if (byAge[i].getName().equals(name)) continue;
            long size = byAge[i].length();
            if (byAge[i].delete()) total -= size;
        }
    }
}
