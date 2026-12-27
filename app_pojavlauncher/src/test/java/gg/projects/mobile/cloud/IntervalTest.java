package gg.projects.mobile.cloud;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class IntervalTest {
    private static void is(Interval.Unit unit, String number, int min, int max) {
        Interval i = Interval.of(min, max);
        assertEquals(unit, i.unit);
        assertEquals(number, i.number());
        assertFalse(i.mixed());
    }

    @Test
    public void bothEndsShareTheLargestUnitThatFits() {
        is(Interval.Unit.MINUTES, "30-40", 1_800, 2_400);
        is(Interval.Unit.HOURS, "1-2", 3_600, 7_200);
        is(Interval.Unit.HOURS, "24", 86_400, 86_400);
        is(Interval.Unit.SECONDS, "45-120", 45, 120);
        is(Interval.Unit.MINUTES, "30-60", 1_800, 3_600);
        is(Interval.Unit.MINUTES, "90", 5_400, 5_400);
    }

    @Test
    public void onceInAUnitSaysNoNumber() {
        assertTrue(Interval.of(60, 60).single());
        assertTrue(Interval.of(3_600, 3_600).single());
        assertFalse(Interval.of(60, 120).single());
        assertFalse(Interval.of(120, 120).single());
    }

    @Test
    public void endsFarApartKeepTheirOwnUnits() {
        assertTrue("45 seconds to 10 minutes", Interval.of(45, 600).mixed());
        assertTrue("10 minutes to 5 hours", Interval.of(600, 18_000).mixed());
        is(Interval.Unit.SECONDS, "90-300", 90, 300);
        is(Interval.Unit.SECONDS, "1000-2000", 1_000, 2_000);
        assertFalse("one value is never a range", Interval.of(1_000, 1_000).mixed());
    }

    @Test
    public void nothingTypedYetIsNoHour() {
        assertEquals(Interval.Unit.SECONDS, Interval.of(0, 0).unit);
        assertEquals(Interval.Unit.SECONDS, Interval.of(-1, 60).unit);
    }
}
