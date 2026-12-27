package gg.projects.mobile.content;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import gg.projects.mobile.launch.ModIds;

/**
 * PHONE-059: whether the game folder holds the pack its state records, and not a mix of two of them.
 * {@code .projects/whole} says so, by the set's name: a sync takes it away before it changes the first
 * file and writes it again after the new state ({@link PackSyncApplier}), so a sync the phone ended in
 * between leaves none. Only a whole set starts without internet; any other has its update finished first.
 */
public final class PackWhole {
    private PackWhole() {}

    static final String FILE = "whole";

    static File file(File gameDir) {
        return new File(new File(gameDir, ContentPaths.LAUNCHER_DIR), FILE);
    }

    /**
     * Whether {@code gameDir} holds the whole set {@code state} records. A set without the mark (0.5.8 and
     * earlier wrote none) is compared with its state once, and marked when it is whole: {@code offered}, the
     * pack's newest manifest when this phone has it, tells which files an update would have brought.
     */
    public static boolean check(File gameDir, @Nullable PackState state, @Nullable PackManifest offered) {
        String name = name(state);
        if (name.isEmpty()) return false;
        try {
            byte[] marked = file(gameDir).isFile() ? AtomicFiles.read(file(gameDir), 1024) : new byte[0];
            if (name.equals(new String(marked, StandardCharsets.UTF_8))) return true;
        } catch (IOException e) {
            // Unreadable: looked at below.
        }
        // Files wait and the mark is gone: this version's own sync was cut off while it put them in place.
        if (PackSyncApplier.incoming(gameDir).exists()) return false;
        if (!proven(gameDir, state, offered)) return false;
        mark(gameDir, state);
        return true;
    }

    private static String name(@Nullable PackState state) {
        return state == null || state.packId.isEmpty() || state.versionId.isEmpty() ? "" : state.packId + " " + state.versionId;
    }

    /** From here on files change: the folder is no known set until {@link #mark}. */
    static void clear(File gameDir) throws LocalFileException {
        File file = file(gameDir);
        if (!file.delete() && file.exists()) throw new LocalFileException("cannot delete " + file);
    }

    /** The state is written and its files are in place. One that cannot be written costs only the start without internet. */
    static void mark(File gameDir, PackState state) {
        try {
            AtomicFiles.write(file(gameDir), name(state).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            file(gameDir).delete();
        }
    }

    /**
     * Every recorded mod is there as it was installed (or switched off by the player), no resource or shader
     * pack is another one, and nothing of a newer pack lies in {@code mods/}: up to 0.5.8 each file went into
     * the game's folders as it came.
     */
    private static boolean proven(File gameDir, PackState state, @Nullable PackManifest offered) {
        PackSyncPlanner.FileProbe probe = PackSyncPlanner.directoryProbe(gameDir);
        try {
            for (Map.Entry<String, PackState.InstalledFile> entry : state.files.entrySet()) {
                String path = entry.getKey();
                PackState.InstalledFile record = entry.getValue();
                FileCategory category = FileCategory.of(path);
                if (category != FileCategory.MOD && category != FileCategory.RESOURCE_PACK && category != FileCategory.SHADER_PACK) continue;
                ContentPaths.checkRelativePath(path);
                if (probe.stat(path).kind == PackSyncPlanner.Kind.FILE) {
                    // A jar the player replaced is theirs, and was before the last sync.
                    if (!record.modified && !probe.sha1(path).equalsIgnoreCase(record.sha1)) return false;
                } else if (category == FileCategory.MOD && !record.disabled
                        && probe.stat(path + PackSyncPlanner.DISABLED_SUFFIX).kind != PackSyncPlanner.Kind.FILE) {
                    return false;
                }
            }
        } catch (ContentException | IOException e) {
            return false;
        }
        if (offered != null) {
            for (PackManifest.PackFile file : offered.files) {
                if (FileCategory.of(file.path) == FileCategory.MOD && !state.files.containsKey(file.path)
                        && probe.stat(file.path).kind != PackSyncPlanner.Kind.MISSING) {
                    return false;
                }
            }
        }
        return !anotherOfItsMods(gameDir, state, offered == null);
    }

    /**
     * A jar the state does not know declares a mod of the set; {@code parts}: also when a download was cut off
     * there (the newer pack is not known, so neither is what came before it).
     */
    private static boolean anotherOfItsMods(File gameDir, PackState state, boolean parts) {
        File[] files = new File(gameDir, "mods").listFiles();
        if (files == null) return false;
        Set<String> ids = new HashSet<>();
        Set<String> unknown = new HashSet<>();
        for (File file : files) {
            if (parts && file.getName().endsWith(PackDownloader.PART_SUFFIX)) return true;
            if (!file.getName().endsWith(".jar")) continue;
            (state.files.containsKey("mods/" + file.getName()) ? ids : unknown).addAll(ModIds.read(file).ids);
        }
        for (String id : unknown) if (ids.contains(id)) return true;
        return false;
    }
}
