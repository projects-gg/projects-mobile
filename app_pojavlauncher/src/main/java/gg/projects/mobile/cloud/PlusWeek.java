package gg.projects.mobile.cloud;

/**
 * The week "Geçen Hafta" is about, when the service sent no figures for an account: its weeks start on Monday at 04:00
 * Turkey time (services/cloud-afk, the weekly summary). Plain Java, JVM-tested.
 */
public final class PlusWeek {
    private PlusWeek() {}

    private static final long WEEK = 7 * 86_400L;
    /** Monday 5 January 1970, 04:00 in Turkey (01:00 UTC); Turkey keeps one offset all year. */
    private static final long FIRST = 4 * 86_400L + 3_600L;

    /** The start of the last whole week before {@code nowSeconds}. */
    public static long lastFrom(long nowSeconds) {
        return lastTo(nowSeconds) - WEEK;
    }

    /** The end of the last whole week before {@code nowSeconds}: this week's own start. */
    public static long lastTo(long nowSeconds) {
        return Math.floorDiv(nowSeconds - FIRST, WEEK) * WEEK + FIRST;
    }
}
