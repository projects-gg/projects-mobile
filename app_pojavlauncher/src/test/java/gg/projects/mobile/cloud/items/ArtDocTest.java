package gg.projects.mobile.cloud.items;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import gg.projects.mobile.social.Json;

/**
 * A server's own item pictures (PHONE-059): the same cases as the launcher's pack-art.test.tsx and the site's
 * item-art.test.ts, so a phone draws what they draw.
 */
public class ArtDocTest {
    private static final String SET = hex('c');
    private static final String ATLASES = "\"atlases\": [{\"size\": 32, \"columns\": 4, \"cells\": 8, \"file\": " + file("atlas-32.png", 'b')
            + "}, {\"size\": 16, \"columns\": 4, \"cells\": 8, \"file\": " + file("atlas-16.png", 'a') + "}]";
    private static final String ITEMS = "{\"item\": \"minecraft:paper\", \"cmd\": 30, \"icon\": 3}, {\"item\": \"minecraft:paper\", \"cmd\": 10, \"icon\": 1},"
            + "{\"item\": \"paper\", \"cmd\": 20, \"icon\": 2}, {\"item\": \"minecraft:paper\", \"cmd\": 20, \"icon\": 7},"
            + "{\"item\": \"minecraft:stick\", \"cmd\": 5, \"icon\": 4}, {\"model\": \"pack:crown\", \"icon\": 5}";

    static String hex(char c) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 64; i++) out.append(c);
        return out.toString();
    }

    static String file(String path, char hash) {
        return "{\"path\": \"" + path + "\", \"sha256\": \"" + hex(hash) + "\", \"size\": 1}";
    }

    private static ArtDoc pack(String more, String items) {
        return ArtDoc.pack(Json.parseObject("{\"schema\": 1, \"source\": \"pack\", \"set\": \"" + SET + "\", \"cmdFloor\": true, " + more
                + ATLASES + ", \"items\": [" + items + "]}"), SET);
    }

    /** The cell's number of an item, or -1 for the game's own picture. */
    private static int icon(ArtDoc doc, String id, Integer cmd, String model) {
        ArtDoc.Cell cell = doc.cell(id, cmd, model, 32);
        return cell == null ? -1 : cell.y / cell.atlas.size * cell.atlas.columns + cell.x / cell.atlas.size;
    }

    @Test
    public void anItemTakesTheLargestNumberNotAboveItsOwn() {
        ArtDoc doc = pack("", ITEMS);
        assertEquals(1, icon(doc, "paper", 10, null));
        assertEquals(1, icon(doc, "paper", 19, null));
        assertEquals("the first of two claims wins", 2, icon(doc, "paper", 20, null));
        assertEquals(2, icon(doc, "paper", 29, null));
        assertEquals(3, icon(doc, "minecraft:paper", 30, null));
        assertEquals(3, icon(doc, "paper", 1_000_000, null));
        assertEquals(-1, icon(doc, "paper", 9, null));
        assertEquals(-1, icon(doc, "paper", null, null));
        assertEquals(-1, icon(doc, "stick", 4, null));
        assertEquals(4, icon(doc, "stick", 6, null));
        assertEquals(-1, icon(doc, "diamond", 50, null));
        assertEquals("the model first", 5, icon(doc, "paper", 25, "pack:crown"));
    }

    @Test
    public void aRangeEndsWhereNobodyDrawsItsLook() {
        ArtDoc doc = pack("\"floorStops\": [\"minecraft:paper#25\", \"paper#30\", \"stick#5\", \"bad\", 7, \"paper#x\"], ", ITEMS);
        assertEquals(2, icon(doc, "paper", 24, null));
        assertEquals(-1, icon(doc, "paper", 25, null));
        assertEquals(-1, icon(doc, "paper", 29, null));
        assertEquals("an entry at the same number stays", 3, icon(doc, "paper", 30, null));
        assertEquals(3, icon(doc, "paper", 31, null));
        assertEquals(4, icon(doc, "stick", 6, null));
    }

    @Test
    public void aRetexturedTypeShowsWhereNothingElseFits() {
        ArtDoc doc = pack("\"floorStops\": [\"minecraft:paper#25\"], ", ITEMS + ", {\"item\": \"minecraft:diamond\", \"icon\": 6},"
                + "{\"item\": \"paper\", \"icon\": 0}, {\"item\": \"minecraft:paper\", \"icon\": 7},"
                + "{\"item\": \"minecraft:stick\", \"model\": \"pack:wand\", \"icon\": 7}");
        assertEquals(6, icon(doc, "diamond", null, null));
        assertEquals(6, icon(doc, "minecraft:diamond", 50, null));
        assertEquals(0, icon(doc, "paper", 9, null));
        assertEquals(0, icon(doc, "paper", 25, null));
        assertEquals(0, icon(doc, "paper", null, null));
        assertEquals(1, icon(doc, "paper", 10, null));
        assertEquals(3, icon(doc, "paper", 1_000_000, null));
        assertEquals("an entry with a model is no plain look", -1, icon(doc, "stick", null, null));
        assertEquals(-1, icon(doc, "emerald", null, null));
    }

    @Test
    public void theProjectsDocumentIsExactAndStaysOnItsServers() {
        ArtDoc doc = ArtDoc.signed(Json.parseObject("{\"schema\": 1, \"hosts\": [\"projects.gg\", \"10.0.0.5\"], " + ATLASES
                + ", \"items\": [{\"item\": \"minecraft:paper\", \"cmd\": 35, \"icon\": 0}, {\"item\": \"minecraft:paper\", \"cmd\": 10, \"icon\": 1}]}"));
        assertNotNull(doc);
        assertEquals(0, icon(doc, "paper", 35, null));
        assertEquals(-1, icon(doc, "paper", 36, null));
        for (String host : new String[]{"projects.gg", "play.projects.gg", "PLAY.Projects.gg.", "mc.projects.gg:25565", "10.0.0.5"}) {
            assertTrue(host, doc.appliesTo(host));
        }
        for (String host : new String[]{"", null, "notprojects.gg", "projects.gg.evil.net", "mc.example.net", "1.10.0.0.5"}) {
            assertFalse(String.valueOf(host), doc.appliesTo(host));
        }
    }

    @Test
    public void thePickedSheetIsTheLargestNotAboveTheDrawnSize() {
        ArtDoc doc = pack("", ITEMS);
        assertEquals(16, doc.cell("paper", 10, null, 16).atlas.size);
        assertEquals(16, doc.cell("paper", 10, null, 31).atlas.size);
        assertEquals(32, doc.cell("paper", 10, null, 96).atlas.size);
        assertEquals("smaller than every sheet: the smallest", 16, doc.cell("paper", 10, null, 8).atlas.size);
        ArtDoc.Cell five = doc.cell("x", null, "pack:crown", 32);
        assertEquals(32, five.x);
        assertEquals(32, five.y);
        assertTrue(doc.isSheet(hex('a')) && doc.isSheet(hex('b')) && !doc.isSheet(hex('d')));
    }

    @Test
    public void anotherSetsDocumentAndOneOfNoShapeAreRefused() {
        String good = "{\"set\": \"" + SET + "\", " + ATLASES + ", \"items\": []}";
        assertNotNull(ArtDoc.pack(Json.parseObject(good), SET));
        assertNotNull("a document that leaves its set out", ArtDoc.pack(Json.parseObject("{" + ATLASES + ", \"items\": []}"), SET));
        assertNull(ArtDoc.pack(Json.parseObject(good), hex('d')));
        assertNull(ArtDoc.pack(Json.parseObject(good.replace("\"items\": []", "\"items\": null")), SET));
        assertNull(ArtDoc.pack(Json.parseObject(good), "x"));
        assertNull(ArtDoc.pack(null, SET));
        assertNull(ArtDoc.signed(Json.parseObject("{\"schema\": 2, " + ATLASES + ", \"items\": []}")));
    }

    @Test
    public void whatBreaksTheLimitsIsLeftOut() {
        ArtDoc doc = ArtDoc.pack(Json.parseObject("{\"atlases\": [{\"size\": 12, \"columns\": 4, \"file\": " + file("atlas-16.png", 'a') + "},"
                + "{\"size\": 32, \"columns\": 0, \"file\": " + file("atlas-16.png", 'a') + "},"
                + "{\"size\": 32, \"columns\": 4, \"file\": {\"path\": \"atlas-32.png\", \"sha256\": \"zz\", \"size\": 1}}],"
                + "\"items\": [{\"item\": \"paper\", \"icon\": 0}]}"), SET);
        assertNull("no sheet to cut from", doc.cell("paper", null, null, 32));
        ArtDoc small = pack("", "{\"item\": \"paper\", \"icon\": 8}, {\"item\": \"stick\", \"icon\": -1}, 7, {\"item\": \"clock\", \"cmd\": 9999999999, \"icon\": 1}");
        assertNull("past the sheet's last cell", small.cell("paper", null, null, 32));
        assertNull(small.cell("stick", null, null, 32));
        assertNull(small.cell("clock", Integer.MAX_VALUE, null, 32));
    }

    @Test
    public void aSetsFilesAreItsOwnNamesOnly() {
        assertTrue(ArtDoc.isPackFile("atlas-16.png"));
        assertTrue(ArtDoc.isPackFile("g/" + hex('d') + ".png"));
        for (String path : new String[]{"doc.json", "../x.png", "https://evil.example/a.png", "g/abc.png", "atlas-64.png",
                "g/" + hex('g') + ".png", "g/../" + hex('d').substring(3) + ".png"}) {
            assertFalse(path, ArtDoc.isPackFile(path));
        }
        assertFalse(ArtDoc.isSet(hex('C')));
        assertFalse(ArtDoc.isSet(null));
    }

    private static String glyph(String ch, String font, String advance, String image) {
        return "{\"char\": \"" + ch + "\"" + (font == null ? "" : ", \"font\": \"" + font + "\"") + ", \"advance\": " + advance
                + (image == null ? "" : ", \"image\": " + image) + "}";
    }

    private static final String PICTURE = "{\"file\": " + file("g/x.png", 'd') + ", \"width\": 256, \"height\": 76, \"ascent\": 13}";

    @Test
    public void theProjectsGlyphsGoByCharacterAloneAndTheLastWins() {
        ArtDoc doc = ArtDoc.signed(Json.parseObject("{\"hosts\": [\"projects.gg\"], \"atlases\": [], \"items\": [], \"glyphs\": ["
                + glyph("\\ue052", null, "1", null) + "," + glyph("\\ue052", null, "257", PICTURE) + "," + glyph("\\uf808", null, "-8", null) + "]}"));
        ArtDoc.Glyph book = doc.glyph(0xe052, null);
        assertEquals(257, book.advance, 0);
        assertEquals(256, book.width, 0);
        assertEquals(13, book.ascent, 0);
        assertEquals(257, doc.glyph(0xe052, "pack:menu").advance, 0);
        assertEquals(-8, doc.glyph(0xf808, "anything:else").advance, 0);
        assertNull(doc.glyph(0xf808, null).file);
        assertNull(doc.glyph(0xe999, null));
    }

    @Test
    public void aPacksGlyphsGoByFontAndCharacter() {
        ArtDoc doc = ArtDoc.pack(Json.parseObject("{\"atlases\": [], \"items\": [], \"glyphs\": [" + glyph("\\ue000", null, "10", null) + ","
                + glyph("\\ue000", "pack:menu", "257", PICTURE) + "," + glyph("\\ue001", "minecraft:default", "-3", null) + ","
                + glyph("\\ue002", "shift", "4", null) + "," + glyph("\\ue003", null, "99999", null) + ","
                + glyph("\\ue004", null, "5", PICTURE.replace("256", "4096")) + "]}"), SET);
        assertEquals(10, doc.glyph(0xe000, null).advance, 0);
        assertEquals(10, doc.glyph(0xe000, "minecraft:default").advance, 0);
        assertNotNull(doc.glyph(0xe000, "pack:menu").file);
        assertEquals(-3, doc.glyph(0xe001, null).advance, 0);
        assertNull(doc.glyph(0xe001, "pack:menu"));
        assertEquals(4, doc.glyph(0xe002, "minecraft:shift").advance, 0);
        assertNull(doc.glyph(0xe002, null));
        assertNull("a move past the format's limit", doc.glyph(0xe003, null));
        assertNull("a picture past it only moves the pen", doc.glyph(0xe004, null).file);
    }

    @Test
    public void whatIsSeenOfAPictureLeavesItsEmptyRestOut() {
        int[] argb = new int[8 * 4];
        assertNull(ServerArt.seen(argb, 8, 4));
        argb[8 + 2] = 0x01ffffff;
        argb[2 * 8 + 5] = 0xff000000;
        org.junit.Assert.assertArrayEquals(new double[]{2 / 8.0, 1 / 4.0, 6 / 8.0, 3 / 4.0}, ServerArt.seen(argb, 8, 4), 0);
    }
}
