package gg.projects.mobile.season;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** OYNA's ornaments against the desktop's own drawings (phone-061-tools/trim-golden.mjs), stroke by stroke. */
public class PlayTrimTest {
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z]|-?[0-9]+(\\.[0-9]+)?");

    private static void assertSamePath(String what, String expected, String drawn, double shiftX) {
        Matcher a = TOKEN.matcher(expected), b = TOKEN.matcher(drawn);
        // x and y take turns after a command; a web is drawn from its corner on the desktop.
        boolean x = true;
        char command = 0;
        while (a.find()) {
            assertTrue(what + ": shorter than the desktop's", b.find());
            if (Character.isLetter(a.group().charAt(0))) {
                command = a.group().charAt(0);
                assertEquals(what, a.group(), b.group());
                x = true;
                continue;
            }
            double shift = x && Character.isUpperCase(command) ? shiftX : 0;
            assertEquals(what, Double.parseDouble(a.group()) + shift, Double.parseDouble(b.group()), 0.021);
            x = !x;
        }
        assertTrue(what + ": longer than the desktop's", !b.find());
    }

    private static int color(String value) {
        if (value.isEmpty()) return 0;
        return value.equals("currentColor") ? Stroke.INK : (int) Long.parseLong("ff" + value.substring(1), 16);
    }

    @Test
    public void everyTrimIsTheDesktops() throws Exception {
        Map<String, List<String[]>> drawings = new LinkedHashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(getClass().getResourceAsStream("/season-trims.txt"), "UTF-8"))) {
            for (String line; (line = reader.readLine()) != null; ) {
                String[] f = line.split("\t", -1);
                String key = f[0] + " " + f[1];
                if (!drawings.containsKey(key)) drawings.put(key, new ArrayList<>());
                drawings.get(key).add(f);
            }
        }
        assertEquals(9 * 4, drawings.size());
        for (Map.Entry<String, List<String[]>> entry : drawings.entrySet()) {
            String[] key = entry.getKey().split(" ");
            SeasonSkin skin = SeasonSkin.valueOf(key[0]);
            double width = Double.parseDouble(key[1]);
            PlayTrim trim = PlayTrim.of(skin, width);
            List<Stroke> drawn = new ArrayList<>(trim.face);
            drawn.addAll(trim.edge);
            // The snow's shadow, lip and top are the same outline moved.
            if (skin == SeasonSkin.WINTER) drawn = drawn.subList(2, 3);
            assertEquals(entry.getKey(), entry.getValue().size(), drawn.size());
            for (int i = 0; i < drawn.size(); i++) {
                String what = entry.getKey() + " stroke " + i;
                String[] f = entry.getValue().get(i);
                Stroke stroke = drawn.get(i);
                assertEquals(what, color(f[2]), stroke.fill);
                assertEquals(what, color(f[3]), stroke.stroke);
                if (!f[4].isEmpty()) assertEquals(what, Float.parseFloat(f[4]), stroke.width, 1e-4);
                assertEquals(what, f[5].isEmpty() ? 1 : Float.parseFloat(f[5]), stroke.opacity, 1e-4);
                assertSamePath(what, f[6], stroke.path, skin == SeasonSkin.HALLOWEEN ? width : 0);
            }
        }
    }

    @Test
    public void everySkinDrawsSomething() {
        for (SeasonSkin skin : SeasonSkin.values()) {
            PlayTrim trim = PlayTrim.of(skin, 300);
            assertTrue(skin.name(), trim.face.size() + trim.edge.size() > 0);
        }
    }
}
