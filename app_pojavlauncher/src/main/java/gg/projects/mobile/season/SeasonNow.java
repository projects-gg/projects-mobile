package gg.projects.mobile.season;

import androidx.annotation.Nullable;

/** The look at one moment. */
public final class SeasonNow {
    public static final SeasonNow NONE = new SeasonNow(Season.NONE, null, null);

    public final Season season;
    /** Which bayram a {@link Season#HOLIDAY} is; null for another look, or when the date is no bayram's. */
    @Nullable
    public final Occasion feast;
    /** The next moment (epoch ms) the look may change; null while nothing ahead changes it. */
    @Nullable
    public final Long until;

    SeasonNow(Season season, @Nullable Occasion feast, @Nullable Long until) {
        this.season = season;
        this.feast = feast;
        this.until = until;
    }
}
