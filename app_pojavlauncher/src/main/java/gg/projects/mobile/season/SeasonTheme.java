package gg.projects.mobile.season;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.TimeZone;

/** {@code theme} of the launcher config: the calendar, or without one the look Studio fixed. */
public final class SeasonTheme {
    public static final SeasonTheme NONE = new SeasonTheme(Season.NONE, null);

    private final Season mSeason;
    @Nullable
    private final SeasonCalendar mCalendar;

    public SeasonTheme(@NonNull Season season, @Nullable SeasonCalendar calendar) {
        mSeason = season;
        mCalendar = calendar;
    }

    public SeasonNow at(long now, TimeZone zone) {
        return mCalendar == null ? new SeasonNow(mSeason, null, null) : mCalendar.at(now, zone);
    }
}
