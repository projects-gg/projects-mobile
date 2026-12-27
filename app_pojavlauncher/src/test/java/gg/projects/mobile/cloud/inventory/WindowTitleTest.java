package gg.projects.mobile.cloud.inventory;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import gg.projects.mobile.cloud.items.ArtDoc;
import gg.projects.mobile.social.Json;

/** Menu titles with a server's pictures (PHONE-059): the launcher's title and font cases, in GUI pixels. */
public class WindowTitleTest {
    private static final String HASH = "dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd";
    private static final InvLayout.Screen CHEST = InvLayout.screenFor("generic_9x3", 27);

    private static ArtDoc art(String... glyphs) {
        return ArtDoc.signed(Json.parseObject("{\"hosts\": [\"projects.gg\"], \"atlases\": [], \"items\": [], \"glyphs\": ["
                + String.join(",", glyphs) + "]}"));
    }

    private static String move(String ch, int advance) {
        return "{\"char\": \"" + ch + "\", \"advance\": " + advance + "}";
    }

    private static String picture(String ch, int advance, int width, int height, int ascent) {
        return "{\"char\": \"" + ch + "\", \"advance\": " + advance + ", \"image\": {\"file\": {\"path\": \"g/x.png\", \"sha256\": \"" + HASH
                + "\", \"size\": 1}, \"width\": " + width + ", \"height\": " + height + ", \"ascent\": " + ascent + "}}";
    }

    private static JsonArray fonts(String json) {
        return Json.arr(Json.parseObject("{\"fonts\": " + json + "}"), "fonts");
    }

    private static String describe(List<WindowTitle.Run> runs) {
        StringBuilder out = new StringBuilder();
        for (WindowTitle.Run r : runs) {
            out.append(r.glyph == 0 ? r.text : Integer.toHexString(r.glyph));
            if (r.font != null) out.append('@').append(r.font);
            out.append(' ');
        }
        return out.toString().trim();
    }

    @Test
    public void aTitleSplitsIntoGlyphsAndWords() {
        assertEquals("e000 Shop f801", describe(WindowTitle.runs("\ue000Shop\uf801", null)));
        assertEquals("e000 Shop", describe(WindowTitle.runs("\ue000Shop", new JsonArray())));
    }

    @Test
    public void fontsCountCharactersNotTheirHalves() {
        // U+F0001 is one character of two halves; "§a" is left out but counted.
        String title = new String(Character.toChars(0xf0001)) + "\ue000\u00a7aAB\ue001C";
        assertEquals("f0001@pack:menu e000@pack:menu A B@pack:shift e001 C@pack:menu", describe(WindowTitle.runs(title,
                fonts("[[2, \"pack:menu\"], [3, \"minecraft:default\"], [1, \"pack:shift\"], [1, \"default\"], [1, \"pack:menu\"]]"))));
        assertEquals("e000@pack:menu e001", describe(WindowTitle.runs("\ue000\ue001", fonts("[[1, \"pack:menu\"]]"))));
        for (String wrong : Arrays.asList("[[1.5, \"pack:menu\"]]", "[[1, 7]]", "[[\"1\", \"pack:menu\"]]", "[[-1, \"pack:menu\"]]", "[[1]]",
                "[[5000, \"pack:menu\"]]")) {
            assertEquals(wrong, "e000", describe(WindowTitle.runs("\ue000", fonts(wrong))));
        }
    }

    private static final WindowTitle.Seen WHOLE = g -> new double[]{0, 0, g.width, g.height};

    @Test
    public void aPictureSitsWhereTheGamePutsIt() {
        // The book menu: back by 48, then a picture 256 wide; the words follow the pen.
        ArtDoc art = art(move("\\uf80a", -48), picture("\\ue002", 257, 256, 76, 13));
        WindowTitle title = WindowTitle.of(CHEST, "\uf80a\ue002\ue999Hi", null, art, "Menü");
        assertEquals(1, title.pictures.size());
        assertEquals(CHEST.title[0] - 48, title.pictures.get(0).x, 0);
        assertEquals(CHEST.title[1] + 7 - 13, title.pictures.get(0).y, 0);
        assertEquals("Hi", title.words.get(0).text);
        assertEquals(CHEST.title[0] - 48 + 257, title.words.get(0).x, 0);
        assertArrayEquals("not there yet: only the window", new int[]{0, 0, CHEST.width, CHEST.height}, title.box(CHEST, g -> null));
        assertArrayEquals("the box holds all of it", new int[]{CHEST.title[0] - 48, 0, 256, CHEST.height}, title.box(CHEST, WHOLE));
        assertArrayEquals("its empty rest does not count", new int[]{CHEST.title[0] - 48, 0, CHEST.width + 48 - CHEST.title[0], CHEST.height},
                title.box(CHEST, g -> new double[]{0, 0, 200, 60}));
        assertTrue(title.files().contains(HASH));
    }

    @Test
    public void wordsUnderAMenuPictureAreKnown() {
        // Tall art over the window's own label; short art leaves it free, as does art that has not come.
        ArtDoc art = art(move("\\uf80a", -48), picture("\\ue002", 257, 256, 200, 13));
        WindowTitle title = WindowTitle.of(CHEST, "\uf80a\ue002", null, art, "Menü");
        double x = CHEST.inventoryLabel[0];
        double y = CHEST.inventoryLabel[1];
        assertTrue(title.covers(x, y, 40, 8, WHOLE));
        assertFalse("its empty rest covers nothing", title.covers(x, y, 40, 8, g -> new double[]{0, 0, 200, 40}));
        assertFalse(title.covers(x, y, 40, 8, g -> null));
        assertFalse(WindowTitle.of(CHEST, "Depo", null, null, "Menü").covers(x, y, 40, 8, WHOLE));
    }

    @Test
    public void withoutArtTheTitleIsItsWords() {
        WindowTitle plain = WindowTitle.of(CHEST, "\ue002\u00a7lDepo", null, null, "Menü");
        assertEquals("Depo", plain.words.get(0).text);
        assertEquals(CHEST.title[0], plain.words.get(0).x, 0);
        assertArrayEquals(new int[]{0, 0, CHEST.width, CHEST.height}, plain.box(CHEST, WHOLE));
        assertEquals("nothing to read", "Menü", WindowTitle.of(CHEST, "\ue002", null, null, "Menü").words.get(0).text);
        assertEquals("glyphs this art only moves by", "Menü", WindowTitle.of(CHEST, "\uf80a", null, art(move("\\uf80a", -48)), "Menü").words.get(0).text);
    }

    @Test
    public void aCentredTitleIsCentredWithItsPictures() {
        InvLayout.Screen dispenser = InvLayout.screenFor("generic_3x3", 9);
        assertTrue(dispenser.titleCentered);
        WindowTitle title = WindowTitle.of(dispenser, "\ue002", null, art(picture("\\ue002", 101, 100, 20, 7)), "Menü");
        assertEquals(Math.floor((dispenser.width - 101) / 2.0), title.pictures.get(0).x, 0);
    }

    @Test
    public void aStrayPictureDoesNotShrinkTheWindowAway() {
        ArtDoc art = art(move("\\uf80a", 4000), picture("\\ue002", 10, 1024, 1024, 0));
        int[] box = WindowTitle.of(CHEST, "\uf80a\ue002", null, art, "Menü").box(CHEST, WHOLE);
        assertEquals(CHEST.width + WindowTitle.MAX_PAST, box[2]);
        assertEquals(CHEST.height + WindowTitle.MAX_PAST, box[3]);
    }
}
