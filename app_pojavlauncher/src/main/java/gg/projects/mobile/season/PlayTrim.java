package gg.projects.mobile.season;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What a season lays on OYNA, drawn to the button's own width: the desktop's trims (packages/ui season-trim.tsx,
 * ornament.ts, snow.ts) in the desktop's units, a face 48 high. {@link #face} is engraved in the ink of the word and
 * ends at the face's edge; {@link #edge} lies on the top edge (y 0) and may rise above it. Still, and nothing at all
 * outside a season.
 */
public final class PlayTrim {
    /** The height of the face these drawings are made for. */
    public static final float HEIGHT = 48;
    private static final double CUT = 12;
    private static final int SEED = 4;

    public final List<Stroke> face;
    public final List<Stroke> edge;

    private PlayTrim(List<Stroke> face, List<Stroke> edge) {
        this.face = face;
        this.edge = edge;
    }

    /** {@code width}: the face's, in the same units. */
    public static PlayTrim of(@NonNull SeasonSkin skin, double width) {
        List<Stroke> none = Collections.emptyList();
        switch (skin) {
            case WINTER:
                return new PlayTrim(none, snow(width));
            case RAMADAN_FEAST:
            case HOLIDAY:
                return new PlayTrim(tiles(false, 3, width), none);
            case SACRIFICE_FEAST:
                return new PlayTrim(tiles(true, 2, width), none);
            case HALLOWEEN:
                return new PlayTrim(web(width), none);
            case EVENT:
                return new PlayTrim(none, bunting(width));
            case VALENTINE:
                return new PlayTrim(none, vine(width));
            case RAMADAN:
                return new PlayTrim(corner(width), none);
            case EASTER:
                return new PlayTrim(none, egg(width - 34));
            case APRIL_FOOLS:
                return new PlayTrim(tracks(width), none);
            default:
                return new PlayTrim(none, none);
        }
    }

    // ---- Numbers as the desktop writes them: two decimals, no trailing zeros ----

    private static String n(double value) {
        long hundredths = Math.round(value * 100);
        StringBuilder out = new StringBuilder(8);
        if (hundredths < 0) out.append('-');
        long rest = Math.abs(hundredths);
        out.append(rest / 100);
        rest %= 100;
        if (rest != 0) {
            out.append('.').append(rest / 10);
            if (rest % 10 != 0) out.append(rest % 10);
        }
        return out.toString();
    }

    private static String at(double x, double y) {
        return n(x) + " " + n(y);
    }

    // ---- Winter: settled snow ----

    /** A small seeded random (mulberry32): the same drift every time. */
    private static final class Random {
        private int mState;

        Random(int seed) {
            mState = seed;
        }

        double next() {
            mState += 0x6d2b79f5;
            int t = mState;
            t = (t ^ (t >>> 15)) * (t | 1);
            t ^= t + (t ^ (t >>> 7)) * (t | 61);
            return ((t ^ (t >>> 14)) & 0xFFFFFFFFL) / 4294967296.0;
        }

        double between(double min, double max) {
            return between(min, max, 1);
        }

        double between(double min, double max, double bias) {
            return min + (max - min) * Math.pow(next(), bias);
        }
    }

    private static final double RISE_MIN = 1.8, RISE_MAX = 6.4, MOUND_MIN = 13, MOUND_MAX = 32;
    private static final double HANG_MIN = 2.4, HANG_MAX = 8.6, TONGUE_MIN = 5, TONGUE_MAX = 14;
    private static final double END_REACH = 15, END_RISE = 6.7, END_HANG = 7.2;

    private static List<Stroke> snow(double width) {
        List<Stroke> out = new ArrayList<>(5);
        // Flat copies of one outline, from the shadow it throws up to its sunlit top: thickness without a blur.
        out.add(Stroke.fill(drift(width, 0.8, 3.4), 0xFF0B2444, 0.13));
        out.add(Stroke.fill(drift(width, 0.4, 1.7), 0xFF0B2444, 0.28));
        out.add(Stroke.fill(drift(width, 0, 0), 0xFF93B5D6, 1));
        out.add(Stroke.fill(drift(width, 0, -1), 0xFFCFE2F3, 1));
        out.add(Stroke.fill(drift(width, 0, -2.1), 0xFFFFFFFF, 1));
        return out;
    }

    /** The outline of the snow over the top edge, from the cut corner to the right end, moved by {@code dx dy}. */
    private static String drift(double to, double dx, double dy) {
        Random random = new Random(SEED);
        double from = CUT, lip = CUT * 0.55;
        List<double[]> crest = new ArrayList<>();
        crest.add(new double[]{from + lip * 1.6, -random.between(RISE_MIN, RISE_MAX)});
        double[] crown = {to - END_REACH, -END_RISE};
        for (; ; ) {
            double x = crest.get(crest.size() - 1)[0] + random.between(MOUND_MIN, MOUND_MAX);
            if (x > crown[0] - MOUND_MIN * 0.7) break;
            crest.add(new double[]{x, -random.between(RISE_MIN, RISE_MAX)});
        }
        crest.add(crown);

        // Past the corner by a little, down the side and back under the crown.
        double[] tail = {to - END_REACH * 0.4, END_HANG};
        double side = to + 1.3;
        List<double[]> hem = new ArrayList<>();
        hem.add(tail);
        // Most tongues are short, a few long.
        boolean deep = true;
        double x = tail[0];
        while (x > from + lip + TONGUE_MAX) {
            deep = !deep;
            x -= random.between(TONGUE_MIN, TONGUE_MAX);
            hem.add(new double[]{x, deep ? random.between(HANG_MIN, HANG_MAX, 2.4) : HANG_MIN * (0.7 + random.next() * 0.6)});
        }

        double[] start = crest.get(0), last = hem.get(hem.size() - 1);
        double[] toe = {from - lip * 0.55, lip * 0.62};
        StringBuilder d = new StringBuilder("M").append(at(toe[0] + dx, toe[1] + dy));
        curve(d, dx, dy, toe[0], toe[1] - lip * 0.5, from + lip * 0.35, start[1], start[0], start[1]);
        level(d, crest, dx, dy);
        curve(d, dx, dy, crown[0] + END_REACH * 0.62, crown[1], side, crown[1] * 0.55, side, END_HANG * 0.2);
        curve(d, dx, dy, side, END_HANG * 0.75, to - END_REACH * 0.1, tail[1], tail[0], tail[1]);
        level(d, hem, dx, dy);
        curve(d, dx, dy, (last[0] + from) / 2, last[1], from + lip * 0.2, toe[1] + lip * 0.55, toe[0], toe[1]);
        return d.append('Z').toString();
    }

    private static void curve(StringBuilder d, double dx, double dy, double... p) {
        d.append('C').append(at(p[0] + dx, p[1] + dy)).append(' ').append(at(p[2] + dx, p[3] + dy)).append(' ')
                .append(at(p[4] + dx, p[5] + dy));
    }

    /** Curves through the points, level at each one: rounded crests and rounded hollows. */
    private static void level(StringBuilder d, List<double[]> points, double dx, double dy) {
        for (int i = 1; i < points.size(); i++) {
            double[] a = points.get(i - 1), b = points.get(i);
            double pull = (b[0] - a[0]) * 0.46;
            curve(d, dx, dy, a[0] + pull, a[1], b[0] - pull, b[1], b[0], b[1]);
        }
    }

    // ---- The bayrams: tiles at both ends ----

    private static final int COLUMNS = 3;

    /** Whole tiles at both ends, fainter inwards; the one in a cut corner (top left, bottom right) is left out. */
    private static List<Stroke> tiles(boolean tulips, int rows, double width) {
        List<Stroke> out = new ArrayList<>(COLUMNS * 2);
        double up = HEIGHT / (rows * 2.0);
        double across = tulips ? up * 0.68 : up, corner = tulips ? up : up * 1.42;
        for (int end = 0; end < 2; end++) {
            for (int column = 0; column < COLUMNS; column++) {
                double inward = across * (1 + column * 2);
                double x = end == 0 ? inward : width - inward;
                StringBuilder d = new StringBuilder();
                for (int row = 0; row < rows; row++) {
                    double y = up * (1 + row * 2);
                    double drop = end == 0 ? y : HEIGHT - y;
                    if (inward + drop - corner < CUT) continue;
                    if (tulips) d.append(ogee(x, y, across, up)).append(tulip(x, y, up));
                    else d.append(star(x, y, up)).append(star(x, y, up * 0.42));
                }
                out.add(Stroke.line(d.toString(), Stroke.INK, 0.9, 0.5 * (1 - column / (double) COLUMNS)));
            }
        }
        return out;
    }

    /** The outline of an eight-pointed star (two squares), the tile of Seljuk walls. */
    private static String star(double x, double y, double r) {
        StringBuilder d = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            double angle = i * Math.PI / 8, reach = i % 2 == 0 ? r : r * 0.765;
            d.append(i == 0 ? 'M' : 'L').append(at(x + Math.cos(angle) * reach, y + Math.sin(angle) * reach));
        }
        return d.append('z').toString();
    }

    /** An ogee, the pointed frame of İznik's lattices: {@code a} to either side, {@code b} up and down. */
    private static String ogee(double x, double y, double a, double b) {
        StringBuilder d = new StringBuilder("M").append(at(x, y - b));
        for (int m = 1; m >= -1; m -= 2) {
            curve(d, 0, 0, x, y - m * b * 0.52, x + m * a, y - m * b * 0.5, x + m * a, y);
            curve(d, 0, 0, x + m * a, y + m * b * 0.5, x, y + m * b * 0.52, x, y + m * b);
        }
        return d.append('z').toString();
    }

    /** An Ottoman tulip in outline, {@code h} high: two dagger petals and the one between. */
    private static String tulip(double x, double y, double h) {
        StringBuilder d = new StringBuilder();
        double foot = y + 0.5 * h;
        for (int m = 1; m >= -1; m -= 2) {
            d.append('M').append(at(x, foot));
            curve(d, 0, 0, x + m * 0.3 * h, foot - 0.04 * h, x + m * 0.34 * h, foot - 0.34 * h, x + m * 0.26 * h, foot - 0.56 * h);
            curve(d, 0, 0, x + m * 0.23 * h, foot - 0.7 * h, x + m * 0.27 * h, foot - 0.86 * h, x + m * 0.34 * h, foot - h);
            curve(d, 0, 0, x + m * 0.16 * h, foot - 0.88 * h, x + m * 0.08 * h, foot - 0.68 * h, x, foot - 0.46 * h);
        }
        return d.toString();
    }

    // ---- Ramazan: a star's rings in the top right corner ----

    private static List<Stroke> corner(double width) {
        List<Stroke> out = new ArrayList<>(3);
        double[] shares = {0.42, 0.28, 0.14};
        for (int i = 0; i < shares.length; i++) {
            out.add(Stroke.line(star(width, 0, HEIGHT * shares[i]), Stroke.INK, 0.9, 0.6 - i * 0.08));
        }
        return out;
    }

    // ---- Sevgililer Günü: a climbing rose along the top edge ----

    private static final double VINE_FROM = 13, VINE_INSET = 3, VINE_SPAN = 92;

    private static List<Stroke> vine(double length) {
        double room = Math.max(0, length - VINE_INSET - VINE_FROM);
        int blooms = (int) Math.max(1, Math.round(room / VINE_SPAN));
        double each = room / blooms;
        // The stem swings twice between two blooms, and bears a leaf on both sides of every swing.
        double swing = each / 4;
        StringBuilder stem = new StringBuilder("M").append(n(VINE_FROM)).append(" 2.6");
        StringBuilder light = new StringBuilder(), dark = new StringBuilder();
        for (int i = 0; i < blooms * 4; i++) {
            boolean down = i % 2 == 0;
            stem.append('q').append(at(swing / 2, down ? 5.2 : -4.4)).append(' ').append(at(swing, i % 4 == 0 ? 0.4 : i % 4 == 2 ? -0.4 : 0));
            double x = VINE_FROM + (i + 0.5) * swing, y = down ? 5.2 : 0.6, reach = 6.4 + i * 7 % 5 * 0.5;
            light.append(leaf(x - 1, y, reach, down ? 0.9 : 0.5, 0.42));
            dark.append(leaf(x + 1, y, reach * 0.86, down ? 2.3 : 2.5, 0.42));
        }
        List<Stroke> out = new ArrayList<>(7);
        out.add(Stroke.line(stem.toString(), 0xFF5D7A4E, 1.1, 1));
        out.add(Stroke.fill(dark.toString(), 0xFF3F5F40, 1));
        out.add(Stroke.fill(light.toString(), 0xFF6D8F59, 1));
        out.add(roses(blooms, each, 1, 5, 0.3, 0xFF8D1A30));
        out.add(roses(blooms, each, 0.76, 5, 0.95, 0xFFB92A42));
        out.add(roses(blooms, each, 0.48, 4, 0.2, 0xFFD84C5F));
        out.add(roses(blooms, each, 0.24, 3, 0.6, 0xFF8D1A30));
        return out;
    }

    /** One ring of petals of every bloom. */
    private static Stroke roses(int blooms, double each, double share, int count, double turn, int color) {
        StringBuilder d = new StringBuilder();
        for (int i = 0; i < blooms; i++) d.append(petals(VINE_FROM + (i + 0.5) * each, 5.6, (i % 2 == 0 ? 5.6 : 4.7) * share, count, turn));
        return Stroke.fill(d.toString(), color, 1);
    }

    /** A leaf (or a toe) from its stalk, {@code l} long, pointing at {@code angle}; {@code wide} is its half width. */
    private static String leaf(double x, double y, double l, double angle, double wide) {
        String stalk = blade(x, y, l, angle, 0, 0);
        return "M" + stalk + "Q" + blade(x, y, l, angle, 0.45, wide) + " " + blade(x, y, l, angle, 1, 0)
                + "Q" + blade(x, y, l, angle, 0.45, -wide) + " " + stalk + "z";
    }

    private static String blade(double x, double y, double l, double angle, double along, double side) {
        return at(x + Math.cos(angle) * along * l - Math.sin(angle) * side * l, y + Math.sin(angle) * along * l + Math.cos(angle) * side * l);
    }

    /** A ring of round petals: a rose's rings seen from above. */
    private static String petals(double x, double y, double r, int count, double turn) {
        StringBuilder d = new StringBuilder("M").append(petal(x, y, turn, count, 0, r * 0.84));
        for (int i = 0; i < count; i++) {
            d.append('Q').append(petal(x, y, turn, count, i + 0.5, r * 1.24)).append(' ').append(petal(x, y, turn, count, i + 1, r * 0.84));
        }
        return d.append('z').toString();
    }

    private static String petal(double x, double y, double turn, int count, double i, double reach) {
        double angle = turn + i * 2 * Math.PI / count;
        return at(x + Math.cos(angle) * reach, y + Math.sin(angle) * reach);
    }

    // ---- Halloween: a web in the top right corner ----

    /** A thread from the corner: from straight down (0) to along the edge (1), and how long. */
    private static final double[][] WEB = {{0, 0.72}, {0.24, 0.86}, {0.5, 1}, {0.76, 1.2}, {1, 1.5}};
    private static final double[] WEB_RINGS = {0.3, 0.52, 0.76, 0.96};
    private static final double WEB_SIZE = 32;

    private static List<Stroke> web(double x) {
        double[][] rays = new double[WEB.length][];
        StringBuilder spokes = new StringBuilder(), rings = new StringBuilder();
        for (int i = 0; i < WEB.length; i++) {
            double angle = WEB[i][0] * Math.PI / 2, reach = WEB_SIZE * WEB[i][1];
            rays[i] = new double[]{-Math.sin(angle) * reach, Math.cos(angle) * reach};
            spokes.append('M').append(at(x, 0)).append('L').append(at(x + rays[i][0], rays[i][1]));
        }
        for (double share : WEB_RINGS) {
            // A thread between two rays sags towards the corner.
            double pull = share * 0.41;
            for (int i = 1; i < rays.length; i++) {
                double[] a = rays[i - 1], b = rays[i];
                rings.append('M').append(at(x + a[0] * share, a[1] * share))
                        .append('Q').append(at(x + (a[0] + b[0]) * pull, (a[1] + b[1]) * pull))
                        .append(' ').append(at(x + b[0] * share, b[1] * share));
            }
        }
        List<Stroke> out = new ArrayList<>(2);
        out.add(Stroke.line(spokes.toString(), Stroke.INK, 0.9, 0.6));
        out.add(Stroke.line(rings.toString(), Stroke.INK, 0.8, 0.48));
        return out;
    }

    // ---- An event: paper bunting along the top edge ----

    private static final double BUNTING_FROM = 13, BUNTING_INSET = 4, BUNTING_SPAN = 68, BUNTING_DIP = 3, BUNTING_SIZE = 6.5;
    private static final int FLAGS = 5;

    /** How low a cord hangs at {@code t} (0 to 1) between two hooks. */
    private static double sag(double t) {
        return 4 * BUNTING_DIP * t * (1 - t);
    }

    private static List<Stroke> bunting(double length) {
        double room = Math.max(0, length - BUNTING_INSET - BUNTING_FROM);
        // The span is stretched or squeezed a little until a round number of them fits.
        int spans = (int) Math.max(1, Math.round(room / BUNTING_SPAN));
        double each = room / spans;
        StringBuilder coral = new StringBuilder(), teal = new StringBuilder(), folds = new StringBuilder(), cord = new StringBuilder();
        for (int s = 0, i = 0; s < spans; s++) {
            double x = BUNTING_FROM + s * each;
            cord.append('M').append(n(x)).append(" 0q").append(at(each / 2, BUNTING_DIP * 2)).append(' ').append(n(each)).append(" 0");
            for (int k = 0; k < FLAGS; k++, i++) {
                double a = (k + 0.14) / FLAGS, b = (k + 0.86) / FLAGS;
                double x0 = x + each * a, x1 = x + each * b, y0 = sag(a), y1 = sag(b);
                double xm = (x0 + x1) / 2, ym = (y0 + y1) / 2;
                String tip = "L" + at(xm, ym + BUNTING_SIZE) + "z";
                (i % 2 == 0 ? coral : teal).append('M').append(at(x0, y0)).append('L').append(at(x1, y1)).append(tip);
                // The far half a shade darker: folded paper, not a flat triangle.
                folds.append('M').append(at(xm, ym)).append('L').append(at(x1, y1)).append(tip);
            }
        }
        List<Stroke> out = new ArrayList<>(4);
        out.add(Stroke.fill(coral.toString(), 0xFFFF8F6B, 1));
        out.add(Stroke.fill(teal.toString(), 0xFF46C0C4, 1));
        out.add(Stroke.fill(folds.toString(), 0xFF3A1430, 0.2));
        out.add(Stroke.line(cord.toString(), 0xFFF6E7C8, 0.9, 0.9));
        return out;
    }

    // ---- Paskalya: one painted egg in a tuft of grass, standing on the far end ----

    private static final double TUFT = 14, EGG = 13.5, LEAN = 0.14;

    private static List<Stroke> egg(double x) {
        StringBuilder back = new StringBuilder(), front = new StringBuilder();
        int blades = (int) Math.round(TUFT / 1.5);
        for (int i = 0; i <= blades; i++) {
            // Highest in the middle; every blade leans outwards, a little unlike its neighbours.
            double out = i / (double) blades * 2 - 1, foot = x + out * TUFT;
            double high = (11 - Math.abs(out) * 6.5) * (0.72 + i * 5 % 7 * 0.05);
            if (i % 2 == 0) {
                back.append('M').append(n(foot - 1)).append(" 0.6Q").append(at(foot - 0.6, 0.6 - high * 0.6)).append(' ')
                        .append(at(foot + out * 4 + (i % 3 - 1), 0.6 - high))
                        .append('Q').append(at(foot + 1, 0.6 - high * 0.5)).append(' ').append(n(foot + 1)).append(" 0.6z");
            } else {
                front.append('M').append(n(foot - 0.9)).append(" 0.6Q").append(at(foot - 0.5, 0.6 - high * 0.34)).append(' ')
                        .append(at(foot + out * 2.4, 0.6 - high * 0.56))
                        .append('Q').append(at(foot + 0.9, 0.6 - high * 0.3)).append(' ').append(n(foot + 0.9)).append(" 0.6z");
            }
        }
        double ex = x + 1, ey = 0.4;
        String shell = "M" + egg(ex, ey, 0, 1)
                + "C" + egg(ex, ey, 0.25, 1) + " " + egg(ex, ey, 0.39, 0.62) + " " + egg(ex, ey, 0.39, 0.38)
                + "C" + egg(ex, ey, 0.39, 0.14) + " " + egg(ex, ey, 0.21, 0) + " " + egg(ex, ey, 0, 0)
                + "C" + egg(ex, ey, -0.21, 0) + " " + egg(ex, ey, -0.39, 0.14) + " " + egg(ex, ey, -0.39, 0.38)
                + "C" + egg(ex, ey, -0.39, 0.62) + " " + egg(ex, ey, -0.25, 1) + " " + egg(ex, ey, 0, 1) + "z";
        StringBuilder bands = new StringBuilder("M").append(egg(ex, ey, -0.29, 0.66)).append('Q').append(egg(ex, ey, 0, 0.6)).append(' ').append(egg(ex, ey, 0.29, 0.66));
        double[] zigzag = {-0.35, -0.21, -0.07, 0.07, 0.21, 0.35};
        for (int i = 0; i < zigzag.length; i++) bands.append(i == 0 ? 'M' : 'L').append(egg(ex, ey, zigzag[i], i % 2 == 0 ? 0.32 : 0.47));
        bands.append('M').append(egg(ex, ey, -0.3, 0.16)).append('Q').append(egg(ex, ey, 0, 0.1)).append(' ').append(egg(ex, ey, 0.3, 0.16));
        List<Stroke> out = new ArrayList<>(4);
        out.add(Stroke.fill(back.toString(), 0xFF56783A, 1));
        out.add(Stroke.fill(shell, 0xFFFBEEDB, 1));
        out.add(Stroke.line(bands.toString(), 0xFFD9654C, 1.1, 1));
        out.add(Stroke.fill(front.toString(), 0xFF8FB04F, 1));
        return out;
    }

    /** A point of the egg standing on {@code x y}: {@code dx} beside its middle and {@code up}, in egg heights. */
    private static String egg(double x, double y, double dx, double up) {
        double cos = Math.cos(LEAN), sin = Math.sin(LEAN);
        return at(x + (dx * cos + up * sin) * EGG, y - (up * cos - dx * sin) * EGG);
    }

    // ---- 1 Nisan: a hen walked over the button's end, left foot, right foot ----

    /** A toe: its turn from the way the hen walks, and its length in feet. */
    private static final double[][] TOES = {{0, 1}, {-0.74, 0.84}, {0.74, 0.84}, {Math.PI, 0.44}};

    private static List<Stroke> tracks(double width) {
        double step = 14, apart = 9, size = 10;
        double x0 = width - 42, y0 = HEIGHT - 9, dx = width - 5 - x0, dy = 4 - y0;
        double way = Math.atan2(dy, dx);
        int steps = (int) Math.floor(Math.hypot(dx, dy) / step);
        StringBuilder d = new StringBuilder();
        for (int i = 0; i <= steps; i++) {
            double side = (i % 2 == 0 ? -1 : 1) * apart / 2;
            double x = x0 + Math.cos(way) * i * step - Math.sin(way) * side, y = y0 + Math.sin(way) * i * step + Math.cos(way) * side;
            // Hens turn their toes in a little.
            for (double[] toe : TOES) d.append(leaf(x, y, size * toe[1], way - Math.signum(side) * 0.16 + toe[0], 0.17));
        }
        return Collections.singletonList(Stroke.fill(d.toString(), Stroke.INK, 0.55));
    }
}
