package gg.projects.mobile.cloud;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PlusWeekTest {
    /** Monday 21 December 2026, 04:00 in Turkey. */
    private static final long MONDAY = 1_797_814_800L;

    @Test
    public void lastWeekIsTheWholeOneBefore() {
        long sunday = MONDAY + 6 * 86_400L + 19 * 3_600L;
        assertEquals(MONDAY, PlusWeek.lastTo(sunday));
        assertEquals(MONDAY - 7 * 86_400L, PlusWeek.lastFrom(sunday));
    }

    @Test
    public void aWeekTurnsOnMondayAtFour() {
        assertEquals(MONDAY - 7 * 86_400L, PlusWeek.lastTo(MONDAY - 1));
        assertEquals(MONDAY, PlusWeek.lastTo(MONDAY));
    }
}
