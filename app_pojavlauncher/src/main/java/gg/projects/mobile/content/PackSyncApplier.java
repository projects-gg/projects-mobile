package gg.projects.mobile.content;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Applies a {@link PackSyncPlanner.Plan} (mirror of the desktop's apply_sync): downloads
 * (verified) into a folder of their own, then all of them into place, then disabled item files
 * renamed back, then deletions, then the new pack state. PHONE-059: until every file came nothing in
 * the game's folders changes, so a sync the network breaks off leaves the installed set whole (it
 * starts without internet), and the next one takes what came before from the folder. One the phone ends
 * while files move leaves no whole set, and no mark of one ({@link PackWhole}). A rename or deletion that
 * fails does not stop the sync: it is reported and the state keeps the file's record, so the next sync
 * tries again.
 */
public final class PackSyncApplier {
    private PackSyncApplier() {}

    /** Where the files of a sync wait until all of them came: on the same disk as the place they move to. */
    static final String INCOMING_DIR = "incoming";

    public enum Phase { DOWNLOADING, REMOVING, FINISHED }

    public interface Progress {
        /** Downloading: bytes; removing: files. */
        void onProgress(Phase phase, long done, long total);
    }

    public static final class Report {
        public int downloaded;
        /** Disabled item files renamed back. */
        public int restored;
        public int deleted;
        public long bytes;
        /** Renames and deletions that failed (the file stays; the next sync tries again). */
        public final List<PackSyncPlanner.Issue> issues = new ArrayList<>();
    }

    public static Report apply(File gameDir, PackSyncPlanner.Plan plan, PackDownloader.Transport transport,
                               final Progress progress, int threads) throws IOException {
        // Re-validate every path: a forged or stale plan never touches anything outside the game dir.
        try {
            for (PackSyncPlanner.Download download : plan.downloads) ContentPaths.checkRelativePath(download.path);
            for (PackSyncPlanner.Restore restore : plan.restores) ContentPaths.checkRelativePath(restore.path);
            for (PackSyncPlanner.Delete delete : plan.deletes) ContentPaths.checkRelativePath(delete.path);
        } catch (ContentException e) {
            throw new IOException(e.getMessage(), e);
        }

        Report report = new Report();
        File incoming = incoming(gameDir);
        if (!plan.downloads.isEmpty()) {
            Set<String> wanted = new HashSet<>();
            for (PackSyncPlanner.Download download : plan.downloads) wanted.add(download.path);
            dropOthers(incoming, "", wanted);
            PackDownloader.downloadAll(incoming, plan.downloads, transport, progress == null ? null : new PackDownloader.Progress() {
                @Override
                public void onProgress(long doneBytes, long totalBytes) {
                    progress.onProgress(Phase.DOWNLOADING, doneBytes, totalBytes);
                }
            }, threads);
        }
        // Everything came: from the first change below until the new state is written this is no whole set.
        if (plan.changesFiles()) PackWhole.clear(gameDir);
        if (!plan.downloads.isEmpty()) {
            PackArrivals.note(gameDir, plan);
            for (PackSyncPlanner.Download download : plan.downloads) {
                putInPlace(new File(incoming, download.path), new File(gameDir, download.path));
            }
            report.downloaded = plan.downloads.size();
            for (PackSyncPlanner.Download download : plan.downloads) report.bytes += download.size;
        }

        PackState state = plan.nextState.copy();
        for (PackSyncPlanner.Restore restore : plan.restores) {
            File target = new File(gameDir, restore.path);
            File disabled = new File(gameDir, restore.path + PackSyncPlanner.DISABLED_SUFFIX);
            if (!target.exists() && disabled.renameTo(target)) {
                report.restored++;
            } else {
                // Not recorded as installed: the next sync looks at it again.
                state.files.remove(restore.path);
                report.issues.add(new PackSyncPlanner.Issue(restore.path, PackSyncPlanner.IssueKind.BUSY, "could not rename " + disabled));
            }
        }

        int total = plan.deletes.size();
        for (int i = 0; i < total; i++) {
            PackSyncPlanner.Delete delete = plan.deletes.get(i);
            if (progress != null) progress.onProgress(Phase.REMOVING, i, total);
            File target = new File(gameDir, delete.path);
            if (!target.exists()) continue;
            if (target.isFile() && target.delete()) {
                report.deleted++;
            } else {
                if (delete.recordPath != null && delete.record != null && !state.files.containsKey(delete.recordPath)) {
                    state.files.put(delete.recordPath, delete.record.copy());
                }
                report.issues.add(new PackSyncPlanner.Issue(delete.path, PackSyncPlanner.IssueKind.BUSY, "could not delete " + target));
            }
        }

        state.save(gameDir);
        PackArrivals.clear(gameDir, plan.packId);
        PackWhole.mark(gameDir, state);
        discard(incoming);
        if (progress != null) progress.onProgress(Phase.FINISHED, total, total);
        return report;
    }

    static File incoming(File gameDir) {
        return new File(new File(gameDir, ContentPaths.LAUNCHER_DIR), INCOMING_DIR);
    }

    /** Moves a file that came to where it belongs, over the one it replaces. */
    private static void putInPlace(File staged, File target) throws IOException {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
            throw new LocalFileException("cannot create " + parent);
        }
        if (staged.renameTo(target)) return;
        // Some file systems do not rename over an existing file.
        if (target.exists() && !target.delete()) throw new LocalFileException("cannot replace " + target);
        if (!staged.renameTo(target)) throw new LocalFileException("cannot move " + staged + " to " + target);
    }

    /** What an earlier sync left in {@code dir} and this one does not bring goes, so it never piles up there. */
    private static void dropOthers(File dir, String path, Set<String> wanted) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            String childPath = path + child.getName();
            if (child.isDirectory()) dropOthers(child, childPath + "/", wanted);
            else if (!wanted.contains(childPath)) discard(child);
        }
    }

    /** {@code file} goes, a folder with what is in it. */
    static void discard(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) discard(child);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
