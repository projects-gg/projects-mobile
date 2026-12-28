package gg.projects.mobile.content;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * PHONE-060: jars of the pack that an update of an older app left behind when the phone ended it (the
 * desktop's left_jars.rs, with its list). Up to 0.5.9 such an update left new jars without a record; once
 * the pack had moved on, the mod was switched off and its jar stayed on that version for good. The list
 * holds the mod jars of every pack version published up to 28 December 2026, a row each:
 * {@code <sha1> <pack id> <until> <item id> <path>}. {@code until} (Unix seconds) is when the pack moved on
 * to another file, {@code -} while it had not: a jar written later was put there by the player, and so was
 * a jar of another pack. From 0.5.10 on {@link PackArrivals} lists what is about to arrive, so this list is
 * closed.
 */
final class LeftJars {
    private LeftJars() {}

    private static final String LIST = "/gg/projects/mobile/content/left_jars.txt";

    static final class Row {
        final String sha1;
        final String pack;
        /** Unix seconds. */
        final long until;
        final String item;
        /** May hold spaces. */
        final String path;

        Row(String sha1, String pack, long until, String item, String path) {
            this.sha1 = sha1;
            this.pack = pack;
            this.until = until;
            this.item = item;
            this.path = path;
        }

        /** Null for a line that is no row. */
        static Row parse(String line) {
            String[] parts = line.trim().split(" ", 5);
            if (parts.length != 5) return null;
            try {
                long until = "-".equals(parts[2]) ? Long.MAX_VALUE : Long.parseLong(parts[2]);
                return new Row(parts[0], parts[1], until, parts[3], parts[4]);
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    static List<Row> rows() throws IOException {
        List<Row> rows = new ArrayList<>();
        try (InputStream in = LeftJars.class.getResourceAsStream(LIST)) {
            if (in == null) throw new IOException("no " + LIST);
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                Row row = Row.parse(line);
                if (row != null) rows.add(row);
            }
        }
        return rows;
    }

    /**
     * {@code previous} with a record for every jar left behind, so the sync updates or removes it like any
     * other of the pack. Asked once per set ({@link PackState#leftJarsChecked}). An item the player switched
     * off is left alone, and so is a library no item needs (it may be there for a mod of the player's).
     */
    static PackState claimed(File gameDir, PackManifest manifest, PackState previous) {
        if (previous == null || previous.leftJarsChecked || previous.files.isEmpty()) return previous;
        try {
            return claimed(gameDir, manifest, previous, rows());
        } catch (IOException e) {
            // Asked again at the next sync.
            return previous;
        }
    }

    static PackState claimed(File gameDir, PackManifest manifest, PackState previous, List<Row> rows) {
        PackManifest.Projects ext = manifest.projects;
        PackState state = previous.copy();
        state.leftJarsChecked = true;
        Set<String> recorded = new HashSet<>();
        for (String path : previous.files.keySet()) recorded.add(path.toLowerCase(Locale.ROOT));

        List<Row> found = new ArrayList<>();
        for (Row row : rows) {
            if (!row.pack.equals(ext.packId) || ext.item(row.item) == null) continue;
            if (recorded.contains(row.path.toLowerCase(Locale.ROOT))) continue;
            File file = new File(gameDir, row.path);
            if (!file.isFile() || file.lastModified() / 1000 > row.until) continue;
            try {
                if (Hashes.fileHex(file, "SHA-1").equalsIgnoreCase(row.sha1)) found.add(row);
            } catch (IOException e) {
                state.leftJarsChecked = false;
            }
        }

        // The older jar the update had deleted was taken for the player's removal.
        for (Row row : found) {
            if (!PackState.MANUAL_REMOVED.equals(state.manual.get(row.item))) continue;
            state.manual.remove(row.item);
            state.items.put(row.item, true);
        }
        Set<String> enabled = ModsSelection.enabledSet(manifest, state.items);
        for (Row row : found) {
            boolean wanted = ext.item(row.item).library ? enabled.contains(row.item) : Boolean.TRUE.equals(state.items.get(row.item));
            if (!wanted) continue;
            PackArrivals.dropGone(gameDir, state, row.item);
            state.files.put(row.path, new PackState.InstalledFile(row.sha1, manifest.policyFor(row.path), row.item));
        }
        return state;
    }
}
