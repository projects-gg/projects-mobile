package gg.projects.mobile.social;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import gg.projects.mobile.social.SocialModel.Profile;

/**
 * HESAP-KURTARMA: the other Projects account a refused way in belongs to and the service's offer to merge it into the
 * signed-in one ({@code 409 identity_taken} with {@code merge}). Read as the desktop reads it: anything this version
 * cannot use is no offer at all, and the refusal stays the plain "taken" line. Pure Java.
 *
 * <p>The sealed offer is a bearer ticket: {@link #toString} hides it, and only {@link SocialService} sends it.
 */
public final class MergeOffer {
    /** Why the merge is not the player's to make. */
    public enum Why {
        /** The other account has another way in as well: the player takes this one off there first. */
        OTHER_WAYS,
        /** One of the two is suspended or banned: staff only. */
        RESTRICTED,
        /** A staff account, or a reason this version does not know: staff only. */
        STAFF
    }

    /** What a merge moves into this account. */
    public static final class Brings {
        public final int friends;
        public final int crews;
        public final int badges;
        /** Its Minecraft link and Projects skin come along (this account has none). */
        public final boolean minecraft;

        Brings(int friends, int crews, int badges, boolean minecraft) {
            this.friends = friends;
            this.crews = crews;
            this.badges = badges;
            this.minecraft = minecraft;
        }
    }

    private static final Pattern DISCORD_PICTURE =
            Pattern.compile("https://cdn\\.discordapp\\.com/avatars/([0-9]{15,20})/((?:a_)?[0-9a-f]{32})\\.png(?:\\?.*)?");
    /** Longest sealed offer taken (the service's are well under 1 KB). */
    static final int MAX_OFFER = 4096;

    /** The ticket a merge sends back; null when the merge is not the player's. */
    @Nullable
    final String offer;
    public final boolean allowed;
    /** Why not, when {@link #allowed} is false. */
    @Nullable
    public final Why why;
    /** The way in the service named; null for one this version does not know. */
    @Nullable
    private final String mProvider;
    public final String name;
    @Nullable
    public final String username;
    /** An {@code https://} picture, or null. */
    @Nullable
    public final String avatar;
    /** {@code YYYY-MM-DD}, or null when the service did not say. */
    @Nullable
    public final String createdOn;
    @Nullable
    public final String lastSeenOn;
    /** Its ways in, Discord first; one this version does not know is left out. */
    public final List<String> ways;
    /** What moves, or null when the service did not say. */
    @Nullable
    public final Brings brings;

    private MergeOffer(@Nullable String offer, boolean allowed, @Nullable Why why, @Nullable String provider, String name,
                       @Nullable String username, @Nullable String avatar, @Nullable String createdOn,
                       @Nullable String lastSeenOn, List<String> ways, @Nullable Brings brings) {
        this.offer = offer;
        this.allowed = allowed;
        this.why = why;
        this.mProvider = provider;
        this.name = name;
        this.username = username;
        this.avatar = avatar;
        this.createdOn = createdOn;
        this.lastSeenOn = lastSeenOn;
        this.ways = ways;
        this.brings = brings;
    }

    /**
     * A refusal's {@code merge}; null without an object, the account's name or {@code allowed}, and for an allowed
     * merge without its offer.
     */
    @Nullable
    public static MergeOffer read(@Nullable JsonElement value) {
        JsonObject merge = value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
        JsonObject account = Json.obj(merge, "account");
        if (account == null || !isBoolean(merge.get("allowed"))) return null;
        boolean allowed = merge.get("allowed").getAsBoolean();
        String username = text(account, "username");
        String name = text(account, "name");
        if (name == null) name = username;
        if (name == null) return null;
        String offer = allowed ? Json.str(merge, "offer") : null;
        if (allowed && (offer == null || offer.isEmpty() || offer.length() > MAX_OFFER)) return null;

        List<String> named = new ArrayList<>();
        for (JsonElement way : Json.arr(account, "ways")) {
            if (way.isJsonPrimitive() && way.getAsJsonPrimitive().isString()) named.add(way.getAsString());
        }
        List<String> ways = new ArrayList<>();
        for (String known : new String[]{SignInFlow.DISCORD, SignInFlow.MICROSOFT}) if (named.contains(known)) ways.add(known);

        JsonObject moved = Json.obj(merge, "brings");
        Brings brings = moved == null ? null : new Brings(count(moved, "friends"), count(moved, "crews"),
                count(moved, "badges"), Json.bool(moved, "minecraft", false));
        String avatar = text(account, "avatar");
        String provider = Json.str(merge, "provider");
        return new MergeOffer(offer, allowed, allowed ? null : whyOf(Json.str(merge, "why")),
                SignInFlow.isProvider(provider) ? provider : null, name, username,
                avatar != null && avatar.startsWith("https://") ? avatar : null, day(account, "createdOn"),
                day(account, "lastSeenOn"), Collections.unmodifiableList(ways), brings);
    }

    /** {@code why} of a refusal; unknown or missing: staff only, the safe reading. */
    static Why whyOf(@Nullable String why) {
        if ("other_ways".equals(why)) return Why.OTHER_WAYS;
        if ("restricted".equals(why)) return Why.RESTRICTED;
        return Why.STAFF;
    }

    /** The same account after the service refused the merge itself: the reason now, the ticket gone. */
    MergeOffer refused(Why reason) {
        return new MergeOffer(null, false, reason, mProvider, name, username, avatar, createdOn, lastSeenOn, ways, null);
    }

    /** The way in the card names: the service's, else the one that was being linked ({@code linked}). */
    public String provider(String linked) {
        return mProvider == null ? linked : mProvider;
    }

    /** The other account's way in besides {@code provider}; null when the service named none. */
    @Nullable
    public String otherWay(String provider) {
        for (String way : ways) if (!way.equals(provider)) return way;
        return null;
    }

    /** The account as a face is drawn: its Discord picture (the only kind the service sends), else its letter. */
    public Profile face() {
        Matcher picture = DISCORD_PICTURE.matcher(avatar == null ? "" : avatar);
        boolean drawn = picture.matches();
        String discord = drawn ? picture.group(1) : null;
        return new Profile(drawn ? discord : "merge", username == null ? name : username, name, "discord",
                drawn ? picture.group(2) : null, null, discord);
    }

    private static boolean isBoolean(@Nullable JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean();
    }

    @Nullable
    private static String text(JsonObject from, String key) {
        String value = Json.str(from, key);
        value = value == null ? "" : value.trim();
        return value.isEmpty() ? null : value;
    }

    @Nullable
    private static String day(JsonObject from, String key) {
        String value = Json.str(from, key);
        return value != null && value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") ? value : null;
    }

    private static int count(JsonObject from, String key) {
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE, Json.num(from, key, 0)));
    }

    @NonNull
    @Override
    public String toString() {
        return "MergeOffer{allowed=" + allowed + ", why=" + why + ", offer=" + (offer == null ? "none" : "<sealed>") + "}";
    }
}
