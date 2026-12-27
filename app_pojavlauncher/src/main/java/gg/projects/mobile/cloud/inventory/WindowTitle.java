package gg.projects.mobile.cloud.inventory;

import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import gg.projects.mobile.cloud.items.ArtDoc;

/**
 * A window title laid out the way the game draws it with a server's menu pictures (docs/content-format.md "Item art" →
 * Glyphs; the launcher's {@code title.ts}): from the title's place, a private-use character draws its picture (its left
 * edge at the pen, its top at y + 7 − ascent) and moves the pen by its advance; one the art does not know is left out;
 * any other character is title text in the game's font. Positions are GUI pixels of the window. Plain Java, JVM-tested.
 */
public final class WindowTitle {
    /** The longest list of fonts read, in characters of the title. */
    private static final int MAX_CHARS = 4096;
    /** How far past the window a picture may make the view grow, in GUI pixels (a stray one must not shrink the window away). */
    static final int MAX_PAST = 256;

    public static final class Picture {
        public final double x;
        public final double y;
        public final ArtDoc.Glyph glyph;

        Picture(double x, double y, ArtDoc.Glyph glyph) {
            this.x = x;
            this.y = y;
            this.glyph = glyph;
        }
    }

    public static final class Words {
        public final double x;
        public final String text;

        Words(double x, String text) {
            this.x = x;
            this.text = text;
        }
    }

    /** One stretch of a title: a glyph, or words. */
    static final class Run {
        /** The private-use character, or 0 for words. */
        final int glyph;
        final String text;
        /** Null for the default font. */
        @Nullable
        final String font;

        Run(int glyph, String text, @Nullable String font) {
            this.glyph = glyph;
            this.text = text;
            this.font = font;
        }
    }

    public static final WindowTitle NONE = new WindowTitle(Collections.<Picture>emptyList(), Collections.<Words>emptyList(), 0);

    public final List<Picture> pictures;
    public final List<Words> words;
    /** How far the whole title moves the pen. */
    public final double advance;

    private WindowTitle(List<Picture> pictures, List<Words> words, double advance) {
        this.pictures = pictures;
        this.words = words;
        this.advance = advance;
    }

    /**
     * {@code title} on {@code screen}: with {@code art}'s glyphs when there is some, else its visible words; {@code menu}
     * ("Menü") when nothing would show.
     */
    public static WindowTitle of(InvLayout.Screen screen, String title, @Nullable JsonArray fonts, @Nullable ArtDoc art, String menu) {
        if (screen.title == null) return NONE;
        String plain = InvText.cleanText(title);
        List<Run> runs = art != null && art.hasGlyphs() ? runs(title, fonts) : words(plain);
        WindowTitle measured = layout(runs, 0, screen.title[1], art);
        if (measured.pictures.isEmpty() && !measured.visible()) {
            runs = words(plain.isEmpty() ? menu : plain);
            measured = layout(runs, 0, screen.title[1], art);
        }
        // The game centres a 3 x 3 window's title on the whole title's width.
        double x = screen.titleCentered ? Math.floor((screen.width - measured.advance) / 2) : screen.title[0];
        return layout(runs, x, screen.title[1], art);
    }

    private boolean visible() {
        for (Words w : words) if (!w.text.trim().isEmpty()) return true;
        return false;
    }

    private static List<Run> words(String text) {
        return text.isEmpty() ? Collections.<Run>emptyList() : Collections.singletonList(new Run(0, text, null));
    }

    static WindowTitle layout(List<Run> runs, double x, double y, @Nullable ArtDoc art) {
        List<Picture> pictures = new ArrayList<>();
        List<Words> words = new ArrayList<>();
        double pen = x;
        for (Run run : runs) {
            if (run.glyph == 0) {
                if (!run.text.isEmpty()) words.add(new Words(pen, run.text));
                pen += PixelFont.advance(run.text);
                continue;
            }
            ArtDoc.Glyph glyph = art == null ? null : art.glyph(run.glyph, run.font);
            if (glyph == null) continue;
            if (glyph.file != null) pictures.add(new Picture(pen, y + 7 - glyph.ascent, glyph));
            pen += glyph.advance;
        }
        return new WindowTitle(pictures, words, pen - x);
    }

    /** A title as private-use characters and words, in order, each with its font (words split where the font changes). */
    static List<Run> runs(String title, @Nullable JsonArray fonts) {
        List<String> fontAt = fontsByIndex(fonts);
        List<Run> runs = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        String textFont = null;
        int[] chars = InvText.plain(title);
        int[] at = InvText.plainPlaces(title);
        for (int i = 0; i < chars.length; i++) {
            String font = fontAt == null || at[i] >= fontAt.size() ? null : fontAt.get(at[i]);
            if (InvText.isPrivateUse(chars[i])) {
                if (text.length() > 0) runs.add(new Run(0, text.toString(), textFont));
                text.setLength(0);
                runs.add(new Run(chars[i], "", font));
                continue;
            }
            boolean same = font == null ? textFont == null : font.equals(textFont);
            if (text.length() > 0 && !same) {
                runs.add(new Run(0, text.toString(), textFont));
                text.setLength(0);
            }
            textFont = font;
            text.appendCodePoint(chars[i]);
        }
        if (text.length() > 0) runs.add(new Run(0, text.toString(), textFont));
        return runs;
    }

    /**
     * Each character's font from the window's runs ({@code [count, "ns:path"]}, counted in code points; null for the
     * default font); null when there are none or they are not runs.
     */
    @Nullable
    private static List<String> fontsByIndex(@Nullable JsonArray fonts) {
        if (fonts == null || fonts.size() == 0) return null;
        List<String> out = new ArrayList<>();
        for (JsonElement e : fonts) {
            if (!e.isJsonArray() || e.getAsJsonArray().size() != 2) return null;
            JsonElement n = e.getAsJsonArray().get(0);
            JsonElement f = e.getAsJsonArray().get(1);
            if (!n.isJsonPrimitive() || !n.getAsJsonPrimitive().isNumber() || !f.isJsonPrimitive() || !f.getAsJsonPrimitive().isString()) return null;
            double count = n.getAsDouble();
            String font = f.getAsString();
            if (count != Math.rint(count) || count < 0 || count > MAX_CHARS || font.isEmpty() || font.length() > 256) return null;
            if (out.size() + count > MAX_CHARS) return null;
            String name = ArtDoc.fontName(font);
            for (int i = 0; i < count; i++) out.add(name.equals(ArtDoc.DEFAULT_FONT) ? null : name);
        }
        return out;
    }

    /** The hashes of the pictures this title draws. */
    public Set<String> files() {
        Set<String> files = new HashSet<>();
        for (Picture p : pictures) if (p.glyph.file != null) files.add(p.glyph.file.sha256);
        return files;
    }

    /** The part of a menu picture that shows something, as [left, top, right, bottom] in GUI pixels; null while it is not there. */
    public interface Seen {
        @Nullable
        double[] part(ArtDoc.Glyph glyph);
    }

    /**
     * The box the view scales to fit, as [left, top, width, height]: the window, grown to hold what is seen of every
     * picture that reaches past it. Menu pictures are often 256 wide with an empty rest: counting that would shrink the
     * window for nothing.
     */
    public int[] box(InvLayout.Screen screen, Seen seen) {
        double left = 0;
        double top = 0;
        double right = screen.width;
        double bottom = screen.height;
        for (Picture p : pictures) {
            double[] part = seen.part(p.glyph);
            if (part == null) continue;
            left = Math.min(left, p.x + part[0]);
            top = Math.min(top, p.y + part[1]);
            right = Math.max(right, p.x + part[2]);
            bottom = Math.max(bottom, p.y + part[3]);
        }
        int l = (int) Math.floor(Math.max(-MAX_PAST, left));
        int t = (int) Math.floor(Math.max(-MAX_PAST, top));
        int r = (int) Math.ceil(Math.min(screen.width + MAX_PAST, right));
        int b = (int) Math.ceil(Math.min(screen.height + MAX_PAST, bottom));
        return new int[]{l, t, r - l, b - t};
    }

    /** Whether what is seen of a menu picture lies over the box at (x, y), in GUI pixels: words under it cannot be read. */
    public boolean covers(double x, double y, double width, double height, Seen seen) {
        for (Picture p : pictures) {
            double[] part = seen.part(p.glyph);
            if (part != null && p.x + part[0] < x + width && p.x + part[2] > x && p.y + part[1] < y + height && p.y + part[3] > y) return true;
        }
        return false;
    }
}
