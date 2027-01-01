package gg.projects.mobile.season;

/** A look of the launcher, as the signed config names it (pl-content's {@code Season}). */
public enum Season {
    NONE("none"),
    HALLOWEEN("halloween"),
    WINTER("winter"),
    /** Sevgililer Günü. */
    VALENTINE("valentine"),
    /** The month of Ramazan (its bayram is a {@link #HOLIDAY}). */
    RAMADAN("ramadan"),
    /** 1 Nisan. */
    APRIL_FOOLS("aprilFools"),
    /** Paskalya. */
    EASTER("easter"),
    /** Ramazan Bayramı and Kurban Bayramı. */
    HOLIDAY("holiday"),
    EVENT("event"),
    /** A season a newer Studio added: the default look. */
    UNKNOWN(null);

    public final String wire;

    Season(String wire) {
        this.wire = wire;
    }

    public static Season of(String wire) {
        for (Season season : values()) if (season.wire != null && season.wire.equals(wire)) return season;
        return UNKNOWN;
    }
}
