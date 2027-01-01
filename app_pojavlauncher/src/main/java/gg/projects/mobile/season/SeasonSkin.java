package gg.projects.mobile.season;

import androidx.annotation.Nullable;

/** What the launcher wears: a season's colours, key art and OYNA's ornament (the desktop's season skins). */
public enum SeasonSkin {
    WINTER(1),
    /** Ramazan Bayramı. */
    RAMADAN_FEAST(2),
    /** Kurban Bayramı. */
    SACRIFICE_FEAST(3),
    HALLOWEEN(4),
    EVENT(5),
    VALENTINE(6),
    /** The month of Ramazan: its bayram's turquoise, quieter. */
    RAMADAN(7),
    EASTER(8),
    /** 1 Nisan: the brand's own colours, only the dragon is another animal. */
    APRIL_FOOLS(9),
    /** A holiday Studio picked by hand that is neither bayram: no crescent, no tulips. */
    HOLIDAY(10);

    /** The qualifier of its resources: {@code values-mcc999-mnc<index>} ({@link Seasons}). */
    final int index;

    SeasonSkin(int index) {
        this.index = index;
    }

    @Nullable
    static SeasonSkin of(SeasonNow now) {
        switch (now.season) {
            case HALLOWEEN:
                return HALLOWEEN;
            case WINTER:
                return WINTER;
            case VALENTINE:
                return VALENTINE;
            case RAMADAN:
                return RAMADAN;
            case APRIL_FOOLS:
                return APRIL_FOOLS;
            case EASTER:
                return EASTER;
            case HOLIDAY:
                return now.feast == Occasion.RAMADAN_FEAST ? RAMADAN_FEAST
                        : now.feast == Occasion.SACRIFICE_FEAST ? SACRIFICE_FEAST : HOLIDAY;
            case EVENT:
                return EVENT;
            default:
                return null;
        }
    }

    @Nullable
    static SeasonSkin at(int index) {
        for (SeasonSkin skin : values()) if (skin.index == index) return skin;
        return null;
    }
}
