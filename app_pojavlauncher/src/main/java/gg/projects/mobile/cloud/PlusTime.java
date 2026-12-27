package gg.projects.mobile.cloud;

import androidx.annotation.Nullable;

/**
 * Whether an account is AFK+ now. An account whose AFK+ time ended keeps its {@code plusUntil} in the past, with tier
 * {@code plain} and no {@code ai}: that is an end to say plainly, never a machine that does not answer.
 */
public enum PlusTime {
    /** AFK+ now: only here can a missing {@code ai} mean that its state is not known. */
    ACTIVE,
    /** It was AFK+ and the time is over: its trades and settings can still be read, the assistant's own reads cannot. */
    ENDED,
    /** Never AFK+. */
    NONE;

    /** By the service's {@code tier} (without one, by the date), on the service's clock ({@code nowSeconds}). */
    public static PlusTime of(@Nullable String tier, @Nullable Long plusUntil, long nowSeconds) {
        boolean over = plusUntil != null && plusUntil <= nowSeconds;
        if (tier == null ? plusUntil != null && !over : "plus".equals(tier) && !over) return ACTIVE;
        return plusUntil != null ? ENDED : NONE;
    }
}
