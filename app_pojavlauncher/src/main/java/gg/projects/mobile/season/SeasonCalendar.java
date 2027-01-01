package gg.projects.mobile.season;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.EnumMap;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * {@code theme.calendar}: which look the launcher wears on the player's local date, by the desktop's rules (pl-content's
 * {@code season/mod.rs}; docs/content-format.md, "Season calendar"). Fixed occasions follow a yearly range (Studio's,
 * else their automatic one), moving ones their own days with a margin. When they overlap a bayram wins, then the one
 * that started last, then the higher rank. A look Studio picked by hand covers all of them while it runs.
 */
public final class SeasonCalendar {
    /** Most days a moving occasion's look may start early or end late; a longer margin counts as unset. */
    private static final int MAX_MARGIN_DAYS = 30;
    /** How far ahead the next change is looked for. */
    private static final int LOOKAHEAD_DAYS = 400;

    /** How one occasion comes each year; nothing set is its automatic dates. */
    public static final class Rule {
        static final Rule AUTOMATIC = new Rule(false, null, null, null, null);
        final boolean off;
        /** The yearly range as month * 100 + day, both 0 unless both ends are real {@code MM-DD} days. */
        final int from, to;
        @Nullable
        final Long daysBefore, daysAfter;

        public Rule(boolean off, @Nullable String from, @Nullable String to, @Nullable Long daysBefore, @Nullable Long daysAfter) {
            this.off = off;
            int first = Days.monthDay(from), last = Days.monthDay(to);
            this.from = first == 0 || last == 0 ? 0 : first;
            this.to = first == 0 || last == 0 ? 0 : last;
            this.daysBefore = daysBefore;
            this.daysAfter = daysAfter;
        }

        private static int margin(@Nullable Long days, int automatic) {
            return days == null || days < 0 || days > MAX_MARGIN_DAYS ? automatic : days.intValue();
        }
    }

    /** One run of an occasion's look, both days included. */
    private static final class Span {
        final Occasion occasion;
        final int first, last;

        Span(Occasion occasion, int first, int last) {
            this.occasion = occasion;
            this.first = first;
            this.last = last;
        }

        boolean before(Span other) {
            if (occasion.wins() != other.occasion.wins()) return other.occasion.wins();
            if (first != other.first) return first < other.first;
            return occasion.rank <= other.occasion.rank;
        }
    }

    @Nullable
    private final Season mPick;
    @Nullable
    private final Long mPickFrom, mPickUntil;
    private final Map<Occasion, Rule> mRules = new EnumMap<>(Occasion.class);

    public SeasonCalendar(@Nullable Season pick, @Nullable Long pickFrom, @Nullable Long pickUntil, Map<Occasion, Rule> rules) {
        // A window that ends before it starts is no pick at all.
        mPick = pickFrom != null && pickUntil != null && pickUntil <= pickFrom ? null : pick;
        mPickFrom = pickFrom;
        mPickUntil = pickUntil;
        mRules.putAll(rules);
    }

    /** The look at {@code now} in {@code zone}, and when it may change. */
    SeasonNow at(long now, TimeZone zone) {
        int today = dayOf(now, zone);
        if (mPick != null && (mPickFrom == null || mPickFrom <= now) && (mPickUntil == null || now < mPickUntil)) {
            return new SeasonNow(mPick, mPick == Season.HOLIDAY ? MovingDates.feastNear(today) : null, mPickUntil);
        }
        int year = Days.date(today)[0];
        List<Span> spans = spans(year - 1, year + 2);
        Span running = lookOn(spans, today);
        Season season = running == null ? Season.NONE : running.occasion.season;
        Long until = null;
        for (int day = today + 1; day <= today + LOOKAHEAD_DAYS; day++) {
            // Two bayrams are one season with two faces: they never touch, so comparing the seasons is enough.
            Span next = lookOn(spans, day);
            if ((next == null ? Season.NONE : next.occasion.season) == season) continue;
            until = midnight(day, zone);
            break;
        }
        // A pick that is still ahead changes the look too.
        if (mPick != null && mPickFrom != null && mPickFrom > now && (until == null || mPickFrom < until)) until = mPickFrom;
        return new SeasonNow(season, running != null && running.occasion.wins() ? running.occasion : null, until);
    }

    private List<Span> spans(int firstYear, int lastYear) {
        List<Span> out = new ArrayList<>();
        for (Occasion occasion : Occasion.values()) {
            Rule rule = mRules.get(occasion);
            if (rule == null) rule = Rule.AUTOMATIC;
            if (rule.off) continue;
            int from = rule.from != 0 ? rule.from : occasion.from, to = rule.from != 0 ? rule.to : occasion.to;
            for (int year = firstYear; year <= lastYear; year++) {
                if (occasion.moves) {
                    for (int[] days : MovingDates.days(occasion, year)) {
                        out.add(new Span(occasion, days[0] - Rule.margin(rule.daysBefore, occasion.daysBefore),
                                days[1] + Rule.margin(rule.daysAfter, 0)));
                    }
                } else if (from != 0) {
                    // A range that ends before it starts crosses the new year.
                    out.add(new Span(occasion, Days.inYear(from, year), Days.inYear(to, to < from ? year + 1 : year)));
                }
            }
        }
        return out;
    }

    @Nullable
    private static Span lookOn(List<Span> spans, int day) {
        Span best = null;
        for (Span span : spans) {
            if (span.first <= day && day <= span.last && (best == null || best.before(span))) best = span;
        }
        return best;
    }

    private static Calendar calendar(TimeZone zone) {
        return new GregorianCalendar(zone, Locale.ROOT);
    }

    private static int dayOf(long instant, TimeZone zone) {
        Calendar calendar = calendar(zone);
        calendar.setTimeInMillis(instant);
        return Days.of(calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH));
    }

    private static long midnight(int day, TimeZone zone) {
        int[] date = Days.date(day);
        Calendar calendar = calendar(zone);
        calendar.clear();
        calendar.set(date[0], date[1] - 1, date[2]);
        return calendar.getTimeInMillis();
    }
}
