package gg.projects.mobile.social;

import androidx.annotation.Nullable;

/**
 * HESAP-KURTARMA: the merge card under "Bağlı Hesaplar", from a refused link until the accounts are merged, the player
 * closes it or the offer goes stale. In memory only (no Bundle, no preferences, no log): after a new start of the app
 * the player links again. Pure Java.
 */
public final class MergeCard {
    /** What became of "Hesapları Birleştirin". */
    public enum Result {
        /** Something changed since the offer, or it expired: the card goes and the player links again. */
        STALE,
        /** The service refused it: the card now says why. */
        REFUSED,
        /** Too many tries: the card stays. */
        TOO_MANY,
        /** The service could not be reached: the card stays. */
        OFFLINE,
        FAILED
    }

    /** The service takes an offer for 15 minutes; the last one is left for the way there. */
    static final long KEEP_SECONDS = 14 * 60;

    @Nullable
    private MergeOffer mOffer;
    private String mProvider = SignInFlow.MICROSOFT;
    private long mSince;
    private boolean mBusy;

    /** The card for the account {@code linked} (the way in being linked) belongs to. {@code now}: a steady clock's seconds. */
    void show(MergeOffer offer, String linked, long now) {
        mOffer = offer;
        mProvider = offer.provider(linked);
        mSince = now;
        mBusy = false;
    }

    void clear() {
        mOffer = null;
        mBusy = false;
    }

    /** The card, or null while there is none. */
    @Nullable
    public MergeOffer offer() {
        return mOffer;
    }

    /** The way in the card names. */
    public String provider() {
        return mProvider;
    }

    /** The merge is on its way. */
    public boolean busy() {
        return mBusy;
    }

    /** The offer is too old to send: the card goes with {@link Result#STALE}'s line. */
    boolean expired(long now) {
        return mOffer != null && now - mSince >= KEEP_SECONDS;
    }

    /** The ticket to send now, the card busy from here on; null when there is none to send. */
    @Nullable
    String begin(long now) {
        if (mBusy || mOffer == null || mOffer.offer == null || expired(now)) return null;
        mBusy = true;
        return mOffer.offer;
    }

    /** The service's refusal: what the player is told, and the card as it stands then. */
    Result failed(SocialProblem problem) {
        mBusy = false;
        Result result = resultOf(problem);
        if (result == Result.STALE) mOffer = null;
        if (result == Result.REFUSED && mOffer != null) mOffer = mOffer.refused(MergeOffer.whyOf(problem.why));
        return result;
    }

    static Result resultOf(SocialProblem problem) {
        switch (problem.kind) {
            case MERGE_STALE:
            // The way in is on this account by now, or on another one than the offer says.
            case IDENTITY_EXISTS:
            case IDENTITY_TAKEN:
                return Result.STALE;
            case MERGE_REFUSED:
                return Result.REFUSED;
            case RATE_LIMITED:
                return Result.TOO_MANY;
            case UNAVAILABLE:
                return Result.OFFLINE;
            default:
                // An offer the service cannot read any more.
                return "bad_request".equals(problem.code) ? Result.STALE : Result.FAILED;
        }
    }
}
