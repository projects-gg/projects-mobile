package gg.projects.mobile.cloud;

/**
 * How often a repeated command goes out, in the largest unit both ends are whole in: 1800..2400 seconds are 30-40 minutes
 * ("30-40 dakikada bir"). Plain Java, JVM-tested.
 */
public final class Interval {
    public enum Unit {
        SECONDS(1), MINUTES(60), HOURS(3_600);

        final int seconds;

        Unit(int seconds) {
            this.seconds = seconds;
        }
    }

    /** From here on two different ends read better each in its own units ("45 sn", "10 dk") than as "45-600 seconds". */
    private static final int MOST = 180;

    public final Unit unit;
    public final int min;
    public final int max;

    private Interval(Unit unit, int min, int max) {
        this.unit = unit;
        this.min = min;
        this.max = max;
    }

    public static Interval of(int minSeconds, int maxSeconds) {
        Unit unit = Unit.SECONDS;
        for (Unit u : Unit.values()) if (minSeconds > 0 && minSeconds % u.seconds == 0 && maxSeconds % u.seconds == 0) unit = u;
        return new Interval(unit, minSeconds / unit.seconds, maxSeconds / unit.seconds);
    }

    /** "30-40", or "30" when both ends are the same. */
    public String number() {
        return min == max ? String.valueOf(min) : min + "-" + max;
    }

    /** Once in each unit ("dakikada bir", "every minute"): no number is said. */
    public boolean single() {
        return min == 1 && max == 1;
    }

    /** The ends lie too far apart for one unit, and each can be said exactly in its own ("90 seconds" would lose its half minute). */
    public boolean mixed() {
        return min != max && max > MOST && exact(min) && exact(max);
    }

    private boolean exact(int value) {
        long seconds = (long) value * unit.seconds;
        return seconds < 60 || seconds % 60 == 0;
    }
}
