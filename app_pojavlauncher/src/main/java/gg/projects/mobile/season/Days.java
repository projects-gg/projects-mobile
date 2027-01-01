package gg.projects.mobile.season;

/** Dates as Julian day numbers (java.time is missing on the oldest Android versions the app supports). */
final class Days {
    private Days() {}

    static int of(int year, int month, int day) {
        int a = (14 - month) / 12;
        int y = year + 4800 - a;
        int m = month + 12 * a - 3;
        return day + (153 * m + 2) / 5 + 365 * y + y / 4 - y / 100 + y / 400 - 32045;
    }

    /** The date of a day number: {year, month, day}. */
    static int[] date(int number) {
        int a = number + 32044;
        int b = (4 * a + 3) / 146097;
        int c = a - 146097 * b / 4;
        int d = (4 * c + 3) / 1461;
        int e = c - 1461 * d / 4;
        int m = (5 * e + 2) / 153;
        return new int[]{100 * b + d - 4800 + m / 10, m + 3 - 12 * (m / 10), e - (153 * m + 2) / 5 + 1};
    }

    static boolean leap(int year) {
        return (year % 4 == 0 && year % 100 != 0) || year % 400 == 0;
    }

    static int inMonth(int month, boolean leap) {
        switch (month) {
            case 2:
                return leap ? 29 : 28;
            case 4: case 6: case 9: case 11:
                return 30;
            default:
                return 31;
        }
    }

    /** {@code MM-DD} with a real day of a leap year, as month * 100 + day; 0 for anything else. */
    static int monthDay(String text) {
        if (text == null || text.length() != 5 || text.charAt(2) != '-') return 0;
        for (int i = 0; i < 5; i++) if (i != 2 && (text.charAt(i) < '0' || text.charAt(i) > '9')) return 0;
        int month = (text.charAt(0) - '0') * 10 + text.charAt(1) - '0';
        int day = (text.charAt(3) - '0') * 10 + text.charAt(4) - '0';
        return month >= 1 && month <= 12 && day >= 1 && day <= inMonth(month, true) ? month * 100 + day : 0;
    }

    /** That day in {@code year}; 29 February falls on the 28th outside leap years. */
    static int inYear(int monthDay, int year) {
        int month = monthDay / 100;
        return of(year, month, Math.min(monthDay % 100, inMonth(month, leap(year))));
    }
}
