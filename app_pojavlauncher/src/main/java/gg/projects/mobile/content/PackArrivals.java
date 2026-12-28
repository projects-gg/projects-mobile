package gg.projects.mobile.content;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * PHONE-060: the files a sync is about to move among the installed ones, written down before the first
 * move (the desktop's arriving.json). {@link PackSyncApplier} moves, deletes and then saves the pack
 * state; a phone that ends the app in between leaves new files the state does not know. The next plan
 * reads this list: a file of it that is in place, with the content that was to come, gets its record, so
 * its mod stays on and the pack's also when the pack has moved on since.
 */
public final class PackArrivals {
    private PackArrivals() {}

    /** One file per pack: another version's set may have its own. */
    static File file(File gameDir, String packId) {
        String name = "arriving-" + Hashes.sha256Hex(packId.getBytes(StandardCharsets.UTF_8)).substring(0, 12) + ".json";
        return new File(new File(gameDir, ContentPaths.LAUNCHER_DIR), name);
    }

    private static PackState read(File file) {
        if (!file.isFile()) return null;
        try {
            return PackState.parse(AtomicFiles.read(file, 16L << 20));
        } catch (IOException | ContentException e) {
            return null;
        }
    }

    /** Before the moves of {@code plan}. What an earlier sync that was cut off listed stays until a state is saved. */
    static void note(File gameDir, PackSyncPlanner.Plan plan) {
        File file = file(gameDir, plan.packId);
        PackState list = read(file);
        if (list == null) list = new PackState();
        list.packId = plan.packId;
        for (PackSyncPlanner.Download download : plan.downloads) {
            PackState.InstalledFile record = plan.nextState.files.get(download.path);
            if (record != null) list.files.put(download.path, record.copy());
        }
        try {
            AtomicFiles.write(file, list.toJson().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // Without the list a cut-off sync leaves what it left before.
        }
    }

    /** The state is saved: nothing of this pack is on its way any more. */
    static void clear(File gameDir, String packId) {
        PackSyncApplier.discard(file(gameDir, packId));
    }

    /**
     * {@code previous} with the records of the files a sync of this pack had put in place when it was cut
     * off, by this app or an older one ({@link LeftJars}); {@code previous} itself when there are none.
     */
    public static PackState recorded(File gameDir, PackManifest manifest, PackState previous) {
        return LeftJars.claimed(gameDir, manifest, listed(gameDir, manifest, previous));
    }

    /**
     * The player looked at the mod screen, which shows {@link #recorded}: its choices are kept as seen. The
     * records of files stay the next sync's to write ({@link PackWhole} goes by them).
     */
    public static void seen(File gameDir, PackManifest manifest) throws IOException {
        PackState state = PackState.load(gameDir);
        if (state != null) seen(gameDir, manifest, state, recorded(gameDir, manifest, state));
    }

    static void seen(File gameDir, PackManifest manifest, PackState state, PackState shown) throws IOException {
        PackState before = state.copy();
        shown.markItemsSeen(manifest, ItemResolver.MANIFEST_DEFAULTS);
        state.items = shown.items;
        state.seenItems = shown.seenItems;
        state.manual = shown.manual;
        if (!state.sameAs(before)) state.save(gameDir);
    }

    private static PackState listed(File gameDir, PackManifest manifest, PackState previous) {
        PackManifest.Projects ext = manifest.projects;
        PackState list = read(file(gameDir, ext.packId == null ? "" : ext.packId));
        if (list == null) return previous;
        PackState state = previous == null ? new PackState() : previous.copy();
        // Without choices yet, the installed files and the pack's defaults make them.
        boolean fresh = state.items.isEmpty() && state.seenItems.isEmpty();
        boolean found = false;
        for (Map.Entry<String, PackState.InstalledFile> entry : list.files.entrySet()) {
            String path = entry.getKey();
            PackState.InstalledFile record = entry.getValue();
            PackState.InstalledFile known = state.files.get(path);
            if (known != null && record.sha1.equalsIgnoreCase(known.sha1)) continue;
            if (!holds(gameDir, path, record.sha1)) continue;
            found = true;
            if (record.item != null) {
                dropGone(gameDir, state, record.item);
                PackManifest.PackItem item = ext.item(record.item);
                // It came because the item was on.
                if (!fresh && item != null && !item.library) state.items.put(record.item, true);
                if (PackState.MANUAL_REMOVED.equals(state.manual.get(record.item))) state.manual.remove(record.item);
            }
            state.files.put(path, record.copy());
        }
        return found ? state : previous;
    }

    private static boolean holds(File gameDir, String path, String sha1) {
        try {
            ContentPaths.checkRelativePath(path);
            File file = new File(gameDir, path);
            return file.isFile() && Hashes.fileHex(file, "SHA-1").equalsIgnoreCase(sha1);
        } catch (ContentException | IOException e) {
            return false;
        }
    }

    /** The item's older file went with the same update: its record would read as the player's removal. */
    static void dropGone(File gameDir, PackState state, String item) {
        List<String> gone = new ArrayList<>();
        for (Map.Entry<String, PackState.InstalledFile> entry : state.files.entrySet()) {
            if (!item.equals(entry.getValue().item)) continue;
            File file = new File(gameDir, entry.getKey());
            File disabled = new File(gameDir, entry.getKey() + PackSyncPlanner.DISABLED_SUFFIX);
            if (!file.exists() && !disabled.exists()) gone.add(entry.getKey());
        }
        for (String path : gone) state.files.remove(path);
    }
}
