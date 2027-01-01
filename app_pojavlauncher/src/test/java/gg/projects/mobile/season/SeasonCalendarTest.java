package gg.projects.mobile.season;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;

import gg.projects.mobile.content.Rfc3339;
import gg.projects.mobile.content.ThemeConfig;

/** The desktop's own cases (pl-content's {@code season/tests.rs}) against the Java port, and its looks day by day. */
public class SeasonCalendarTest {
    private static final TimeZone TURKEY = TimeZone.getTimeZone("GMT+03:00");

    private static SeasonTheme calendar(String json) {
        return ThemeConfig.read("{\"season\":\"none\",\"calendar\":" + json + "}");
    }

    private static long moment(String local) {
        return Rfc3339.parse(local + ":00+03:00");
    }

    private static SeasonNow at(SeasonTheme theme, String local) {
        return theme.at(moment(local), TURKEY);
    }

    private static Season look(SeasonTheme theme, String local) {
        return at(theme, local).season;
    }

    private static String date(long instant) {
        int[] d = Days.date((int) ((instant + 3 * 3600_000L) / 86_400_000L) + 2_440_588);
        return String.format("%04d-%02d-%02d", d[0], d[1], d[2]);
    }

    /** The look at noon and the day it next changes, as an open launcher's clock sees it. */
    private static String day(SeasonTheme theme, String day) {
        SeasonNow now = at(theme, day + "T12:00");
        return now.season + " " + (now.until == null ? "-" : date(now.until));
    }

    private static String days(Occasion occasion, int year) {
        StringBuilder out = new StringBuilder();
        for (int[] days : MovingDates.days(occasion, year)) {
            int[] a = Days.date(days[0]), b = Days.date(days[1]);
            out.append(String.format("%04d-%02d-%02d..%04d-%02d-%02d ", a[0], a[1], a[2], b[0], b[1], b[2]));
        }
        return out.toString().trim();
    }

    @Test
    public void everyLookIsTheDesktops() throws Exception {
        // Written by the desktop engine itself (phone-061-tools/season-golden.sh): each calendar's changes, in order.
        InputStream file = getClass().getResourceAsStream("/season-looks.txt");
        SeasonTheme theme = null;
        String expected = null;
        int checked = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(file, "UTF-8"))) {
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.startsWith("# ")) {
                    theme = calendar(line.substring(2));
                    expected = null;
                    continue;
                }
                String[] parts = line.split(" ");
                if (expected != null) assertEquals(expected, parts[0]);
                SeasonNow now = at(theme, parts[0] + "T12:00");
                assertEquals(line, Season.of(parts[1]), now.season);
                assertEquals(line, now.season == Season.HOLIDAY, now.feast != null);
                expected = date(now.until);
                assertEquals("a change is a local midnight", moment(expected + "T00:00"), (long) now.until);
                checked++;
            }
        }
        assertTrue("" + checked, checked > 1400);
    }

    @Test
    public void withoutACalendarTheSeasonIsAFixedPick() {
        SeasonNow now = at(ThemeConfig.read("{\"season\":\"winter\"}"), "2026-07-01T12:00");
        assertEquals(Season.WINTER, now.season);
        assertNull(now.until);
        assertEquals(Season.UNKNOWN, look(ThemeConfig.read("{\"season\":\"aurora\"}"), "2026-07-01T12:00"));
        for (String nothing : new String[]{null, "", "{}", "[]", "7", "{\"season\":4}", "{\"season\":null,\"calendar\":null}", "{\"sea"}) {
            assertEquals(nothing, Season.NONE, look(ThemeConfig.read(nothing), "2026-12-31T12:00"));
        }
    }

    @Test
    public void automaticDatesAndTheNextChange() {
        SeasonTheme theme = calendar("{}");
        assertEquals("HALLOWEEN 2026-11-03", day(theme, "2026-10-25"));
        assertEquals(Season.NONE, look(theme, "2026-10-19T23:59"));
        assertEquals(Season.HALLOWEEN, look(theme, "2026-10-20T00:00"));
        assertEquals("NONE 2026-12-15", day(theme, "2026-11-05"));
        assertEquals("WINTER 2027-01-07", day(theme, "2027-01-03"));
        assertEquals(Season.WINTER, look(theme, "2026-12-31T23:00"));
        assertEquals(Season.NONE, look(theme, "2027-01-07T00:00"));
        assertEquals(Season.RAMADAN, look(theme, "2026-03-16T12:00"));
        assertEquals("HOLIDAY 2026-03-23", day(theme, "2026-03-17"));
        assertEquals(Occasion.RAMADAN_FEAST, at(theme, "2026-03-17T00:00").feast);
        assertEquals(Occasion.SACRIFICE_FEAST, at(theme, "2026-05-24T08:00").feast);
        assertEquals(Season.HOLIDAY, look(theme, "2026-05-30T23:00"));
        assertEquals(Season.NONE, look(theme, "2026-05-31T00:00"));
    }

    @Test
    public void aYearOfAutomaticLooks() {
        SeasonTheme theme = calendar("{}");
        List<String> changes = new ArrayList<>();
        for (String day = "2027-01-01"; day.compareTo("2028-01-01") < 0; ) {
            SeasonNow now = at(theme, day + "T12:00");
            changes.add(day + " " + now.season);
            day = date(now.until);
        }
        assertEquals(Arrays.asList("2027-01-01 WINTER", "2027-01-07 NONE", "2027-02-08 RAMADAN", "2027-02-12 VALENTINE",
                "2027-02-15 RAMADAN", "2027-03-06 HOLIDAY", "2027-03-12 NONE", "2027-03-26 EASTER", "2027-03-30 NONE",
                "2027-04-01 APRIL_FOOLS", "2027-04-02 NONE", "2027-05-13 HOLIDAY", "2027-05-20 NONE",
                "2027-10-20 HALLOWEEN", "2027-11-03 NONE", "2027-12-15 WINTER"), changes);
    }

    @Test
    public void aStudioRangeRepeatsEveryYear() {
        SeasonTheme theme = calendar("{\"halloween\":{\"from\":\"10-10\",\"to\":\"11-09\"},\"ramadan\":{\"off\":true}}");
        for (int year : new int[]{2026, 2031, 2036}) {
            assertEquals(Season.NONE, look(theme, year + "-10-09T23:00"));
            assertEquals(Season.HALLOWEEN, look(theme, year + "-10-10T00:00"));
            assertEquals(Season.HALLOWEEN, look(theme, year + "-11-09T23:59"));
            assertEquals(Season.NONE, look(theme, year + "-11-10T00:00"));
        }
        theme = calendar("{\"ramadan\":{\"off\":true},\"event\":{\"from\":\"06-15\",\"to\":\"06-15\"},\"winter\":{\"from\":\"12-01\",\"to\":\"02-28\"}}");
        assertEquals(Season.EVENT, look(theme, "2027-06-15T12:00"));
        assertEquals(Season.NONE, look(theme, "2027-06-16T00:00"));
        assertEquals(Season.WINTER, look(theme, "2026-12-01T00:00"));
        assertEquals(Season.WINTER, look(theme, "2027-02-28T12:00"));
        assertEquals(Season.NONE, look(theme, "2027-03-01T00:00"));
    }

    @Test
    public void leapDayRangesFallOnThe28thInOtherYears() {
        SeasonTheme theme = calendar("{\"event\":{\"from\":\"02-29\",\"to\":\"03-02\"},\"ramadanFeast\":{\"off\":true}}");
        assertEquals(Season.EVENT, look(theme, "2027-02-28T12:00"));
        assertEquals(Season.NONE, look(theme, "2028-02-28T12:00"));
        assertEquals(Season.EVENT, look(theme, "2028-02-29T12:00"));
    }

    @Test
    public void offOccasionsNeverShow() {
        SeasonTheme theme = calendar("{\"winter\":{\"off\":true},\"ramadanFeast\":{\"off\":true},"
                + "\"halloween\":{\"off\":true,\"from\":\"10-01\",\"to\":\"10-31\"}}");
        assertEquals(Season.NONE, look(theme, "2026-12-31T12:00"));
        assertEquals(Season.NONE, look(theme, "2026-03-21T12:00"));
        assertEquals(Season.HOLIDAY, look(theme, "2026-05-28T12:00"));
        assertEquals(Season.NONE, look(theme, "2026-10-25T12:00"));
    }

    @Test
    public void aFeastWinsOverAFixedRangeAndTheRangeComesBack() {
        SeasonTheme theme = calendar("{}");
        assertEquals("WINTER 2033-12-20", day(theme, "2033-12-19"));
        assertEquals("HOLIDAY 2033-12-26", day(theme, "2033-12-20"));
        assertEquals(Season.HOLIDAY, look(theme, "2033-12-25T23:00"));
        assertEquals(Season.WINTER, look(theme, "2033-12-26T00:00"));
    }

    @Test
    public void theRangeThatStartedLastWinsThenTheRank() {
        SeasonTheme theme = calendar("{\"event\":{\"from\":\"10-25\",\"to\":\"10-27\"},\"winter\":{\"from\":\"11-01\",\"to\":\"02-28\"}}");
        assertEquals(Season.HALLOWEEN, look(theme, "2026-10-24T12:00"));
        assertEquals(Season.EVENT, look(theme, "2026-10-26T12:00"));
        assertEquals(Season.HALLOWEEN, look(theme, "2026-10-28T12:00"));
        assertEquals(Season.WINTER, look(theme, "2026-11-01T12:00"));
        theme = calendar("{\"event\":{\"from\":\"10-20\",\"to\":\"10-22\"},\"winter\":{\"from\":\"10-20\",\"to\":\"01-06\"}}");
        assertEquals(Season.EVENT, look(theme, "2026-10-21T12:00"));
        assertEquals(Season.HALLOWEEN, look(theme, "2026-10-23T12:00"));
        assertEquals(Season.WINTER, look(theme, "2026-11-03T12:00"));
    }

    @Test
    public void valentinesDaysShowInsideRamadanButNotOverTheBayram() {
        SeasonTheme theme = calendar("{}");
        assertEquals("RAMADAN 2028-02-12", day(theme, "2028-02-11"));
        assertEquals("VALENTINE 2028-02-15", day(theme, "2028-02-14"));
        assertEquals("RAMADAN 2028-02-23", day(theme, "2028-02-15"));
        assertEquals("RAMADAN 2029-02-11", day(theme, "2029-02-10"));
        assertEquals("HOLIDAY 2029-02-17", day(theme, "2029-02-14"));
    }

    @Test
    public void aprilFoolsDayStandsBeforeEasterButNotBeforeABayram() {
        SeasonTheme theme = calendar("{}");
        assertEquals("EASTER 2029-04-01", day(theme, "2029-03-30"));
        assertEquals("APRIL_FOOLS 2029-04-02", day(theme, "2029-04-01"));
        assertEquals("EASTER 2029-04-03", day(theme, "2029-04-02"));
        assertEquals("2067-04-03..2067-04-04", days(Occasion.EASTER, 2067));
        assertEquals("APRIL_FOOLS 2067-04-02", day(theme, "2067-04-01"));
        assertEquals("HOLIDAY 2031-04-06", day(theme, "2031-04-01"));
    }

    @Test
    public void ramadanOverTheNewYear() {
        SeasonTheme theme = calendar("{}");
        assertEquals("2030-01-05..2030-02-03 2030-12-26..2031-01-23", days(Occasion.RAMADAN, 2030));
        assertEquals("WINTER 2030-12-26", day(theme, "2030-12-25"));
        assertEquals("RAMADAN 2031-01-21", day(theme, "2031-01-10"));
        assertEquals("RAMADAN 2032-01-11", day(theme, "2031-12-15"));
        assertEquals("RAMADAN 2032-12-15", day(theme, "2032-12-04"));
    }

    @Test
    public void aMovingLookFollowsItsMargins() {
        SeasonTheme theme = calendar("{\"ramadan\":{\"daysBefore\":1},\"easter\":{\"daysBefore\":7,\"daysAfter\":1},"
                + "\"sacrificeFeast\":{\"daysBefore\":0,\"daysAfter\":2}}");
        assertEquals("RAMADAN 2027-02-12", day(theme, "2027-02-07"));
        assertEquals("EASTER 2027-03-31", day(theme, "2027-03-21"));
        assertEquals(Season.NONE, look(theme, "2027-05-15T12:00"));
        assertEquals("HOLIDAY 2027-05-22", day(theme, "2027-05-16"));
    }

    @Test
    public void aCalendarFromBeforeTheNewOccasionsGetsThemByDate() {
        for (String text : new String[]{"{}", "{\"halloween\":{\"from\":\"10-10\",\"to\":\"11-09\"},\"ramadanFeast\":{\"daysBefore\":1}}"}) {
            SeasonTheme theme = calendar(text);
            assertEquals(Season.VALENTINE, look(theme, "2027-02-13T12:00"));
            assertEquals(Season.RAMADAN, look(theme, "2027-02-20T12:00"));
            assertEquals(Season.EASTER, look(theme, "2027-03-28T12:00"));
            assertEquals(Season.APRIL_FOOLS, look(theme, "2027-04-01T12:00"));
        }
        assertEquals(Season.APRIL_FOOLS, look(calendar("{\"pick\":\"aprilFools\",\"aprilFools\":{\"off\":true}}"), "2027-07-01T12:00"));
    }

    @Test
    public void aManualPickWinsWhileItRuns() {
        SeasonTheme theme = calendar("{\"pick\":\"event\",\"pickFrom\":\"2026-11-09T21:00:00Z\",\"pickUntil\":\"2026-11-19T21:00:00Z\"}");
        assertEquals("NONE 2026-11-10", day(theme, "2026-11-05"));
        assertEquals("EVENT 2026-11-20", day(theme, "2026-11-12"));
        assertEquals("NONE 2026-12-15", day(theme, "2026-11-21"));
        theme = calendar("{\"pick\":\"event\",\"pickFrom\":\"2026-10-21T21:00:00Z\",\"pickUntil\":\"2026-10-23T21:00:00Z\"}");
        assertEquals(Season.EVENT, look(theme, "2026-10-23T12:00"));
        assertEquals(Season.HALLOWEEN, look(theme, "2026-10-24T12:00"));
        assertEquals("NONE -", day(calendar("{\"pick\":\"none\"}"), "2026-10-25"));
        theme = calendar("{\"pick\":\"winter\",\"pickFrom\":\"2026-11-20T00:00:00Z\",\"pickUntil\":\"2026-11-10T00:00:00Z\"}");
        assertEquals(Season.NONE, look(theme, "2026-11-15T12:00"));
    }

    @Test
    public void aHolidayPickedByHandTakesItsFaceFromTheDate() {
        SeasonTheme theme = calendar("{\"pick\":\"holiday\"}");
        assertEquals(Occasion.RAMADAN_FEAST, at(theme, "2027-03-13T12:00").feast);
        assertEquals(Occasion.SACRIFICE_FEAST, at(theme, "2027-05-20T12:00").feast);
        assertNull(at(theme, "2027-08-01T12:00").feast);
    }

    @Test
    public void aNewerStudiosSeasonShowsTheDefaultLook() {
        assertEquals(Season.UNKNOWN, look(calendar("{\"pick\":\"spring\"}"), "2026-10-25T12:00"));
        assertEquals(Season.NONE, look(calendar("{\"spring\":{\"from\":\"04-01\",\"to\":\"04-30\"},\"halloween\":{\"off\":true,\"glow\":2}}"), "2026-10-25T12:00"));
    }

    @Test
    public void brokenRulesFallBackToTheAutomaticDates() {
        SeasonTheme theme = calendar("{\"halloween\":{\"from\":\"13-01\",\"to\":\"11-09\"},\"ramadan\":{\"off\":true},"
                + "\"ramadanFeast\":{\"daysBefore\":31,\"daysAfter\":1},\"winter\":\"soon\",\"easter\":{\"daysBefore\":\"2\"}}");
        assertEquals(Season.NONE, look(theme, "2026-10-15T12:00"));
        assertEquals(Season.HALLOWEEN, look(theme, "2026-10-21T12:00"));
        assertEquals(Season.NONE, look(theme, "2026-03-16T12:00"));
        assertEquals(Season.HOLIDAY, look(theme, "2026-03-17T12:00"));
        assertEquals(Season.HOLIDAY, look(theme, "2026-03-23T12:00"));
        assertEquals(Season.NONE, look(theme, "2026-03-24T12:00"));
        assertEquals(Season.WINTER, look(theme, "2026-12-31T12:00"));
        assertEquals(Season.EASTER, look(theme, "2026-04-03T12:00"));
    }

    @Test
    public void monthDaysParseStrictly() {
        assertEquals(1010, Days.monthDay("10-10"));
        assertEquals(229, Days.monthDay("02-29"));
        for (String bad : new String[]{"2-29", "13-01", "00-10", "04-31", "02-30", "10/10", "1010", " 10-10", "aa-bb", null}) {
            assertEquals(bad, 0, Days.monthDay(bad));
        }
    }

    @Test
    public void lunarDatesAreDiyanets() {
        // Diyanet's published first days (pl-content's season/hijri.rs keeps the same lists).
        String[] feast = {"2026-03-20", "2027-03-09", "2028-02-26", "2029-02-14", "2030-02-04", "2031-01-24", "2032-01-14",
                "2033-01-02 2033-12-23", "2034-12-12", "2035-12-01"};
        String[] sacrifice = {"2026-05-27", "2027-05-16", "2028-05-05", "2029-04-24", "2030-04-13", "2031-04-02", "2032-03-22",
                "2033-03-11", "2034-03-01", "2035-02-18"};
        String[] month = {"2026-02-19", "2027-02-08", "2028-01-28", "2029-01-16", "2030-01-05 2030-12-26", "2031-12-15", "2032-12-04"};
        for (int i = 0; i < feast.length; i++) {
            assertEquals(feast[i], firsts(Occasion.RAMADAN_FEAST, 2026 + i));
            assertEquals(sacrifice[i], firsts(Occasion.SACRIFICE_FEAST, 2026 + i));
        }
        for (int i = 0; i < month.length; i++) assertEquals(month[i], firsts(Occasion.RAMADAN, 2026 + i));
    }

    @Test
    public void easterAsPublished() {
        for (String day : new String[]{"2026-04-05", "2027-03-28", "2028-04-16", "2029-04-01", "2030-04-21", "2031-04-13",
                "2032-03-28", "2034-04-09", "2035-03-25", "2038-04-25", "2285-03-22"}) {
            assertEquals(day, firsts(Occasion.EASTER, Integer.parseInt(day.substring(0, 4))));
        }
    }

    private static String firsts(Occasion occasion, int year) {
        return days(occasion, year).replaceAll("\\.\\.\\S+", "");
    }

    @Test
    public void dayNumbersRoundTrip() {
        assertEquals(2_451_545, Days.of(2000, 1, 1));
        assertEquals(2_440_588, Days.of(1970, 1, 1));
        for (int day = Days.of(1999, 12, 25), i = 0; i < 1600; i++) {
            int[] date = Days.date(day + i);
            assertEquals(day + i, Days.of(date[0], date[1], date[2]));
        }
        assertArrayEquals(new int[]{2028, 2, 29}, Days.date(Days.of(2028, 2, 29)));
    }
}
