package gg.projects.mobile.season;

import java.util.ArrayList;
import java.util.List;

/**
 * The days of the occasions whose dates move. The lunar ones are Diyanet's calendar as the desktop launcher computes it
 * (pl-content's {@code season/hijri.rs}), written out as a table: each Ramazan's first day, the days from there to its
 * bayram and from the bayram to Kurban Bayramı. Past the table's end the lunar looks stop; the others go on.
 */
final class MovingDates {
    private MovingDates() {}

    private static final int[] LUNAR = {
            20260219, 29, 68,  20270208, 29, 68,  20280128, 29, 69,  20290116, 29, 69,
            20300105, 30, 68,  20301226, 29, 68,  20311215, 30, 68,  20321204, 29, 68,
            20331123, 30, 68,  20341112, 30, 68,  20351101, 30, 69,  20361020, 30, 69,
            20371010, 29, 69,  20380930, 29, 68,  20390919, 30, 68,  20400908, 29, 68,
            20410828, 30, 68,  20420817, 30, 68,  20430806, 30, 68,  20440726, 29, 68,
            20450715, 30, 67,  20460705, 30, 67,  20470625, 29, 68,  20480613, 29, 68,
            20490602, 29, 69,  20500522, 29, 69,  20510511, 30, 68,  20520430, 29, 68,
            20530420, 29, 68,  20540409, 30, 67,  20550329, 30, 68,  20560317, 30, 68,
            20570306, 30, 68,  20580224, 29, 68,  20590214, 29, 68,  20600203, 30, 67,
            20610123, 29, 68,  20620112, 30, 68,  20630101, 30, 68,  20631221, 30, 68,
            20641209, 30, 68,  20651129, 29, 68,  20661119, 29, 68,  20671108, 30, 67,
            20681027, 30, 68,  20691016, 30, 68,  20701005, 30, 68,  20710925, 29, 68,
            20720913, 30, 68,  20730903, 29, 68,  20740824, 29, 68,  20750813, 29, 68,
            20760801, 30, 68,  20770721, 30, 68,  20780710, 30, 68,  20790630, 29, 68,
            20800619, 29, 68,  20810608, 30, 67,  20820528, 30, 68,  20830518, 29, 69,
            20840506, 29, 69,  20850425, 30, 68,  20860414, 30, 68,  20870404, 30, 67,
            20880324, 29, 68,  20890313, 30, 68,  20900302, 30, 68,  20910219, 30, 69,
            20920209, 29, 69,  20930128, 30, 68,  20940118, 29, 68,  20950107, 30, 68,
            20951228, 29, 68,  20961216, 30, 68,  20971205, 30, 68,  20981124, 30, 68,
            20991113, 30, 68,  21001103, 29, 69
    };

    private static final int RAMADAN_FEAST_DAYS = 3;
    private static final int SACRIFICE_FEAST_DAYS = 4;

    /** An occasion's own days that begin in {@code year}, as {first, last} day numbers, its margins not counted. */
    static List<int[]> days(Occasion occasion, int year) {
        List<int[]> out = new ArrayList<>(2);
        if (occasion == Occasion.EASTER) {
            int sunday = easterSunday(year);
            out.add(new int[]{sunday, sunday + 1});
            return out;
        }
        for (int i = 0; i < LUNAR.length; i += 3) {
            int month = first(i), feast = month + LUNAR[i + 1], sacrifice = feast + LUNAR[i + 2];
            int[] days;
            if (occasion == Occasion.RAMADAN) days = new int[]{month, feast - 1};
            else if (occasion == Occasion.RAMADAN_FEAST) days = new int[]{feast, feast + RAMADAN_FEAST_DAYS - 1};
            else if (occasion == Occasion.SACRIFICE_FEAST) days = new int[]{sacrifice, sacrifice + SACRIFICE_FEAST_DAYS - 1};
            else return out;
            if (Days.date(days[0])[0] == year) out.add(days);
        }
        return out;
    }

    /**
     * Which bayram a {@link Season#HOLIDAY} Studio picked by hand is on that day: Ramazan's from the month's start to
     * the end of Şevval, Kurban's in Zilhicce, else null.
     */
    static Occasion feastNear(int day) {
        for (int i = 0; i < LUNAR.length; i += 3) {
            int month = first(i), feast = month + LUNAR[i + 1], sacrifice = feast + LUNAR[i + 2];
            if (day >= month && day < feast + 29) return Occasion.RAMADAN_FEAST;
            if (day >= sacrifice - 9 && day < sacrifice + 20) return Occasion.SACRIFICE_FEAST;
        }
        return null;
    }

    private static int first(int row) {
        int date = LUNAR[row];
        return Days.of(date / 10000, date / 100 % 100, date % 100);
    }

    /** Western Easter by the Gregorian computus: the Sunday after the first full moon on or after 21 March. */
    static int easterSunday(int year) {
        int century = year / 100, inCentury = year % 100, golden = year % 19;
        int drift = (century - (century + 8) / 25 + 1) / 3;
        int fullMoon = (19 * golden + century - century / 4 - drift + 15) % 30;
        int toSunday = (32 + 2 * (century % 4) + 2 * (inCentury / 4) - fullMoon - inCentury % 4) % 7;
        // The latest full moons are pulled back, so Easter never falls after 25 April.
        int pulled = (golden + 11 * fullMoon + 22 * toSunday) / 451;
        int days = fullMoon + toSunday - 7 * pulled + 114;
        return Days.of(year, days / 31, days % 31 + 1);
    }
}
