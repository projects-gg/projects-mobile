package gg.projects.mobile.season;

/** What the calendar can show, with its automatic dates (pl-content's {@code Occasion}). */
public enum Occasion {
    /** Cadılar Bayramı: 20 October to 2 November. */
    HALLOWEEN("halloween", Season.HALLOWEEN, 3, 1020, 1102),
    /** Kış, the new year: 15 December to 6 January. */
    WINTER("winter", Season.WINTER, 1, 1215, 106),
    /** Sevgililer Günü: 12 to 14 February. */
    VALENTINE("valentine", Season.VALENTINE, 5, 212, 214),
    /** The month of Ramazan: from its first day until its bayram's look takes over. */
    RAMADAN("ramadan", Season.RAMADAN, 2, 0),
    /** Ramazan Bayramı: from two days before the eve through its last day. */
    RAMADAN_FEAST("ramadanFeast", Season.HOLIDAY, 0, 3),
    /** 1 Nisan: that one day. */
    APRIL_FOOLS("aprilFools", Season.APRIL_FOOLS, 6, 401, 401),
    /** Paskalya: Good Friday to Easter Monday. */
    EASTER("easter", Season.EASTER, 4, 2),
    /** Kurban Bayramı: as Ramazan Bayramı. */
    SACRIFICE_FEAST("sacrificeFeast", Season.HOLIDAY, 0, 3),
    /** Etkinlik: no dates of its own, only a yearly range from Studio. */
    EVENT("event", Season.EVENT, 7, 0, 0);

    /** The rule's name in {@code theme.calendar}. */
    public final String wire;
    public final Season season;
    /** Its dates move from year to year: a rule takes day margins, not a range. */
    public final boolean moves;
    /** Between occasions that start on the same day the higher one shows. */
    final int rank;
    /** The automatic yearly range as month * 100 + day, 0 without one. */
    final int from, to;
    /** A moving occasion's look starts this many days before its first day. */
    final int daysBefore;

    Occasion(String wire, Season season, int rank, int from, int to) {
        this.wire = wire;
        this.season = season;
        this.rank = rank;
        this.from = from;
        this.to = to;
        moves = false;
        daysBefore = 0;
    }

    Occasion(String wire, Season season, int rank, int daysBefore) {
        this.wire = wire;
        this.season = season;
        this.rank = rank;
        this.daysBefore = daysBefore;
        moves = true;
        from = 0;
        to = 0;
    }

    /** A bayram shows over everything else. */
    boolean wins() {
        return this == RAMADAN_FEAST || this == SACRIFICE_FEAST;
    }
}
