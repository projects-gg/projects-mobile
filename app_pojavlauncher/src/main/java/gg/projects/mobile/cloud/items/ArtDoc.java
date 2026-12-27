package gg.projects.mobile.cloud.items;

import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import gg.projects.mobile.social.Json;

/**
 * A server's own item pictures and menu glyphs (docs/content-format.md "Item art" and "Pack art"), as the launcher's
 * {@code resolve.ts} and {@code glyphs.ts} read them: the signed Projects document, which applies on its hosts, or the
 * pack art a machine named for its account. Read leniently and within the format's limits: whatever does not fit reads
 * as absent, and the item keeps its ordinary picture. Plain Java, JVM-tested.
 */
public final class ArtDoc {
    static final int MAX_ITEMS = 8192;
    static final int MAX_GLYPHS = 4096;
    static final int MAX_COLUMNS = 128;
    /** A glyph's drawn size and how far it moves the pen, in GUI pixels. */
    static final int MAX_PICTURE = 1024;
    static final int MAX_MOVE = 4096;
    public static final String DEFAULT_FONT = "minecraft:default";

    /** A picture's file, by its place under the document's base. */
    public static final class FileRef {
        public final String path;
        /** 64 lowercase hex characters. */
        public final String sha256;
        public final long size;

        FileRef(String path, String sha256, long size) {
            this.path = path;
            this.sha256 = sha256;
            this.size = size;
        }

        @Nullable
        static FileRef read(@Nullable JsonObject o) {
            String path = Json.str(o, "path");
            String sha256 = Json.str(o, "sha256");
            long size = Json.num(o, "size", 0);
            if (path == null || sha256 == null || size <= 0) return null;
            sha256 = sha256.toLowerCase(Locale.ROOT);
            return isSha256(sha256) ? new FileRef(path, sha256, size) : null;
        }
    }

    /** A sheet of square cells, {@code size} pixels each. */
    public static final class Atlas {
        public final int size;
        public final int columns;
        /** How many cells it has; -1 when the document does not say. */
        public final int cells;
        public final FileRef file;

        Atlas(int size, int columns, int cells, FileRef file) {
            this.size = size;
            this.columns = columns;
            this.cells = cells;
            this.file = file;
        }
    }

    /** One item's square in a sheet. */
    public static final class Cell {
        public final Atlas atlas;
        public final int x;
        public final int y;

        Cell(Atlas atlas, int icon) {
            this.atlas = atlas;
            this.x = (icon % atlas.columns) * atlas.size;
            this.y = (icon / atlas.columns) * atlas.size;
        }
    }

    /** What a private-use character of a window title does: moves the pen, and draws its picture if it has one. */
    public static final class Glyph {
        public final double advance;
        @Nullable
        public final FileRef file;
        public final double width;
        public final double height;
        public final double ascent;

        Glyph(double advance, @Nullable FileRef file, double width, double height, double ascent) {
            this.advance = advance;
            this.file = file;
            this.width = width;
            this.height = height;
            this.ascent = ascent;
        }
    }

    private final List<String> mHosts;
    /** Attached to the account by its machine (pack art): applies without hosts. */
    public final boolean attached;
    private final List<Atlas> mAtlases = new ArrayList<>();
    private final Map<String, Integer> mByModel = new HashMap<>();
    private final Map<String, Integer> mByItemCmd = new HashMap<>();
    /** An item type's plain look: its entry with neither {@code cmd} nor {@code model}. */
    private final Map<String, Integer> mByItem = new HashMap<>();
    /** Only for a document with {@code cmdFloor}: each type's icons by {@code cmd}; null where a range ends on a look nobody draws. */
    @Nullable
    private final Map<String, TreeMap<Integer, Integer>> mFloors;
    private final boolean mGlyphsByFont;
    private final Map<String, Glyph> mGlyphs = new HashMap<>();

    private ArtDoc(JsonObject doc, boolean pack) {
        attached = pack;
        mHosts = pack ? Collections.<String>emptyList() : Json.strings(doc, "hosts");
        for (JsonObject o : Json.objects(doc, "atlases")) {
            long size = Json.num(o, "size", 0);
            long columns = Json.num(o, "columns", 0);
            FileRef file = FileRef.read(Json.obj(o, "file"));
            if (file == null || size < 8 || size > 128 || size % 8 != 0 || columns < 1 || columns > MAX_COLUMNS) continue;
            mAtlases.add(new Atlas((int) size, (int) columns, (int) Math.min(MAX_ITEMS, Json.num(o, "cells", -1)), file));
        }
        Collections.sort(mAtlases, (a, b) -> Integer.compare(a.size, b.size));
        mFloors = Json.bool(doc, "cmdFloor", false) ? new HashMap<String, TreeMap<Integer, Integer>>() : null;
        List<JsonObject> items = Json.objects(doc, "items");
        // The first entry that claims a key wins.
        for (JsonObject o : items.subList(0, Math.min(MAX_ITEMS, items.size()))) {
            long icon = Json.num(o, "icon", -1);
            if (icon < 0 || icon >= MAX_ITEMS) continue;
            String model = Json.str(o, "model");
            String item = Json.str(o, "item");
            Long cmd = Json.numOrNull(o, "cmd");
            if (model != null && !model.isEmpty()) first(mByModel, fullId(model), (int) icon);
            if (item == null || item.isEmpty()) continue;
            String id = fullId(item);
            if (cmd != null) {
                if (cmd < Integer.MIN_VALUE || cmd > Integer.MAX_VALUE) continue;
                if (first(mByItemCmd, id + '#' + cmd, (int) icon)) floor(id, cmd.intValue(), (int) icon);
            } else if (model == null || model.isEmpty()) {
                first(mByItem, id, (int) icon);
            }
        }
        List<String> stops = Json.strings(doc, "floorStops");
        for (String stop : stops.subList(0, Math.min(MAX_ITEMS, stops.size()))) {
            int hash = stop.lastIndexOf('#');
            if (hash <= 0) continue;
            try {
                int cmd = Integer.parseInt(stop.substring(hash + 1));
                String id = fullId(stop.substring(0, hash));
                if (!mByItemCmd.containsKey(id + '#' + cmd)) floor(id, cmd, null);
            } catch (NumberFormatException e) {
                // Not a stop.
            }
        }
        List<JsonObject> glyphs = Json.objects(doc, "glyphs");
        glyphs = glyphs.subList(0, Math.min(MAX_GLYPHS, glyphs.size()));
        boolean byFont = pack;
        for (JsonObject o : glyphs) byFont |= Json.str(o, "font") != null;
        mGlyphsByFont = byFont;
        for (JsonObject o : glyphs) {
            String text = Json.str(o, "char");
            Double advance = number(o, "advance");
            if (text == null || text.isEmpty() || advance == null || Math.abs(advance) > MAX_MOVE) continue;
            // The last glyph of a character wins.
            mGlyphs.put(glyphKey(text.codePointAt(0), Json.str(o, "font")), glyph(advance, Json.obj(o, "image")));
        }
    }

    private static Glyph glyph(double advance, @Nullable JsonObject image) {
        FileRef file = FileRef.read(Json.obj(image, "file"));
        Double width = number(image, "width");
        Double height = number(image, "height");
        Double ascent = number(image, "ascent");
        boolean drawn = file != null && width != null && height != null && ascent != null && width > 0 && height > 0
                && width <= MAX_PICTURE && height <= MAX_PICTURE && Math.abs(ascent) <= MAX_MOVE;
        return drawn ? new Glyph(advance, file, width, height, ascent) : new Glyph(advance, null, 0, 0, 0);
    }

    private static boolean first(Map<String, Integer> map, String key, int icon) {
        if (map.containsKey(key)) return false;
        map.put(key, icon);
        return true;
    }

    private void floor(String id, int cmd, @Nullable Integer icon) {
        if (mFloors == null) return;
        TreeMap<Integer, Integer> type = mFloors.get(id);
        if (type == null) {
            type = new TreeMap<>();
            mFloors.put(id, type);
        }
        type.put(cmd, icon);
    }

    /** The signed Projects document, or null when it is not one. */
    @Nullable
    public static ArtDoc signed(@Nullable JsonObject doc) {
        return shaped(doc) ? new ArtDoc(doc, false) : null;
    }

    /** The pack art document of {@code set}; null for one of another set or of no shape. */
    @Nullable
    public static ArtDoc pack(@Nullable JsonObject doc, String set) {
        if (!shaped(doc) || !isSet(set)) return null;
        if (doc.has("set") && !set.equals(Json.str(doc, "set"))) return null;
        return new ArtDoc(doc, true);
    }

    private static boolean shaped(@Nullable JsonObject doc) {
        return isArray(doc, "atlases") && isArray(doc, "items") && Json.num(doc, "schema", 1) == 1;
    }

    private static boolean isArray(@Nullable JsonObject doc, String key) {
        return doc != null && doc.has(key) && doc.get(key).isJsonArray();
    }

    /** A pack art set's name: 64 lowercase hex characters. */
    public static boolean isSet(@Nullable String set) {
        return set != null && isSha256(set);
    }

    /** Whether {@code path} is one of a pack art set's own files (the contract's names): anything else points nowhere. */
    public static boolean isPackFile(String path) {
        if (path.equals("atlas-16.png") || path.equals("atlas-32.png")) return true;
        return path.length() == 70 && path.startsWith("g/") && path.endsWith(".png") && isSha256(path.substring(2, 66));
    }

    /** Whether the file with this hash is one of the item sheets. */
    boolean isSheet(String sha256) {
        for (Atlas atlas : mAtlases) if (atlas.file.sha256.equals(sha256)) return true;
        return false;
    }

    /** Whether this art applies to an account on {@code host}. */
    public boolean appliesTo(@Nullable String host) {
        return attached || hostMatches(host, mHosts);
    }

    // ---- items ----

    /**
     * The picture of an item drawn {@code px} pixels wide: by its model, then its exact number, then (for a pack) the
     * largest number below it, then the type's plain look; null for the game's own picture.
     */
    @Nullable
    public Cell cell(String itemId, @Nullable Integer cmd, @Nullable String model, int px) {
        String id = fullId(itemId);
        Integer icon = model == null || model.isEmpty() ? null : mByModel.get(fullId(model));
        if (icon == null && cmd != null) icon = mByItemCmd.get(id + '#' + cmd);
        if (icon == null && cmd != null && mFloors != null) {
            TreeMap<Integer, Integer> type = mFloors.get(id);
            Map.Entry<Integer, Integer> below = type == null ? null : type.floorEntry(cmd);
            if (below != null) icon = below.getValue();
        }
        if (icon == null) icon = mByItem.get(id);
        Atlas atlas = icon == null ? null : atlasFor(px);
        if (atlas == null || (atlas.cells >= 0 && icon >= atlas.cells)) return null;
        return new Cell(atlas, icon);
    }

    /** The largest sheet not bigger than the drawn size (pixels scaled up stay crisp, scaled down they lose lines), else the smallest. */
    @Nullable
    private Atlas atlasFor(int px) {
        Atlas picked = null;
        for (Atlas atlas : mAtlases) if (picked == null || atlas.size <= px) picked = atlas;
        return picked;
    }

    // ---- title glyphs ----

    public boolean hasGlyphs() {
        return !mGlyphs.isEmpty();
    }

    /** What a title's private-use character does in {@code font} (null: the default font); null for one this art does not know. */
    @Nullable
    public Glyph glyph(int codePoint, @Nullable String font) {
        return mGlyphs.get(glyphKey(codePoint, font));
    }

    private String glyphKey(int codePoint, @Nullable String font) {
        return mGlyphsByFont ? fontName(font) + '\n' + codePoint : String.valueOf(codePoint);
    }

    /** A font's name as the game resolves it: {@code ns:path}, a bare path in {@code minecraft}. */
    public static String fontName(@Nullable String font) {
        return font == null || font.isEmpty() ? DEFAULT_FONT : fullId(font);
    }

    // ---- words ----

    /** {@code diamond_sword} and {@code Minecraft:Diamond_Sword} are {@code minecraft:diamond_sword}. */
    static String fullId(String id) {
        String clean = id.trim().toLowerCase(Locale.ROOT);
        return clean.indexOf(':') >= 0 ? clean : "minecraft:" + clean;
    }

    /** Whether a server's address is one of {@code hosts} or under it (an IPv4 address only itself); port, case and a trailing dot ignored. */
    static boolean hostMatches(@Nullable String address, List<String> hosts) {
        String host = address == null ? "" : hostName(address);
        if (host.isEmpty()) return false;
        for (String entry : hosts) {
            String want = undotted(entry.trim()).toLowerCase(Locale.ROOT);
            if (want.isEmpty()) continue;
            if (host.equals(want)) return true;
            if (!want.matches("\\d{1,3}(\\.\\d{1,3}){3}") && host.endsWith("." + want)) return true;
        }
        return false;
    }

    private static String hostName(String address) {
        String host = address.trim();
        int colon = host.lastIndexOf(':');
        if (colon >= 0 && host.indexOf(':') == colon && host.substring(colon + 1).matches("\\d+")) host = host.substring(0, colon);
        return undotted(host).toLowerCase(Locale.ROOT);
    }

    private static String undotted(String host) {
        int end = host.length();
        while (end > 0 && host.charAt(end - 1) == '.') end--;
        return host.substring(0, end);
    }

    private static boolean isSha256(String text) {
        if (text.length() != 64) return false;
        for (int i = 0; i < 64; i++) {
            char c = text.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return false;
        }
        return true;
    }

    @Nullable
    private static Double number(@Nullable JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) return null;
        double value = e.getAsDouble();
        return Double.isNaN(value) || Double.isInfinite(value) ? null : value;
    }
}
