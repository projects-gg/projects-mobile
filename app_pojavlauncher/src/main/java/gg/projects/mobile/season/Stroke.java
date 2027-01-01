package gg.projects.mobile.season;

/** One colour of a drawn ornament: an SVG path, filled or stroked with round ends. */
public final class Stroke {
    /** The colour of the word on the button (engraved ornaments). */
    public static final int INK = 1;

    public final String path;
    /** ARGB, {@link #INK}, or 0 for none. */
    public final int fill, stroke;
    public final float width;
    public final float opacity;

    Stroke(String path, int fill, int stroke, double width, double opacity) {
        this.path = path;
        this.fill = fill;
        this.stroke = stroke;
        this.width = (float) width;
        this.opacity = (float) opacity;
    }

    static Stroke fill(String path, int color, double opacity) {
        return new Stroke(path, color, 0, 0, opacity);
    }

    static Stroke line(String path, int color, double width, double opacity) {
        return new Stroke(path, 0, color, width, opacity);
    }
}
