package gg.projects.mobile.season;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import net.kdt.pojavlaunch.BuildConfig;

import java.util.TimeZone;

import gg.projects.mobile.content.ThemeConfig;

/**
 * The season the launcher wears. Studio's calendar is kept from the last content that arrived, so a start needs no
 * network and no wait: an activity knows its look before it draws anything.
 *
 * <p>A season's colours are ordinary resources under a qualifier no phone has (mobile country code 999, the skin's
 * index as the network code). {@link #dress} gives an activity that qualifier, and every {@code @color} in layouts,
 * drawables and themes follows without knowing about seasons. Notifications use the application's context and keep the
 * brand's gold.
 */
public final class Seasons {
    private Seasons() {}

    private static final String TAG = "Seasons";
    /** "Sezon Teması" in the settings (the default preferences); on unless the player turned it off. */
    public static final String KEY_ON = "projects_season_theme";

    private static final String PREFS = "projects_season";
    private static final String KEY_THEME = "theme";
    /** Debug builds only: a {@link SeasonSkin}'s name, worn whatever the date (screenshots). */
    private static final String KEY_DEBUG_SKIN = "debug_skin";

    private static final int NO_COUNTRY = 999;

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Keeps {@code theme} of the config that arrived ({@code LauncherConfig.themeJson}) for this and later starts. */
    static void keep(Context context, @Nullable String themeJson) {
        SharedPreferences prefs = prefs(context);
        String kept = prefs.getString(KEY_THEME, null);
        if (themeJson == null ? kept == null : themeJson.equals(kept)) return;
        prefs.edit().putString(KEY_THEME, themeJson).apply();
    }

    private static boolean on(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_ON, true);
    }

    private static SeasonNow now(Context context) {
        if (!on(context)) return SeasonNow.NONE;
        return ThemeConfig.read(prefs(context).getString(KEY_THEME, null)).at(System.currentTimeMillis(), TimeZone.getDefault());
    }

    /** What an activity opened now should wear; null is the brand's own look. */
    @Nullable
    private static SeasonSkin wanted(Context context) {
        if (BuildConfig.DEBUG && on(context)) {
            String forced = prefs(context).getString(KEY_DEBUG_SKIN, null);
            if (forced != null) return SeasonSkin.valueOf(forced);
        }
        return SeasonSkin.of(now(context));
    }

    /** The name of the look asked for now. */
    static String look(Context context) {
        return String.valueOf(wanted(context));
    }

    /** When the look may change next (epoch ms), or null. */
    @Nullable
    static Long nextChange(Context context) {
        return now(context).until;
    }

    /** What {@code context}'s resources are dressed in. */
    @Nullable
    public static SeasonSkin worn(Context context) {
        Configuration config = context.getResources().getConfiguration();
        return config.mcc == NO_COUNTRY ? SeasonSkin.at(config.mnc) : null;
    }

    /** {@code activity} wears another look than the date, Studio or the player asks for now. */
    public static boolean outdated(Activity activity) {
        return worn(activity) != wanted(activity);
    }

    /**
     * Puts the season's colours on {@code activity}: called from its attachBaseContext, after its own base is attached
     * and before anything reads its resources. {@code base} is that base (the app's language is already in it). On the
     * activity itself, not on the base: AppCompat makes the base anew and leaves the country code behind.
     */
    public static void dress(Activity activity, Context base) {
        try {
            SeasonSkin skin = wanted(base);
            if (skin == null) return;
            Configuration season = new Configuration();
            // Only what is set here overrides the phone's own configuration (before Android 7 a new one scales fonts to 1).
            season.fontScale = 0;
            season.mcc = NO_COUNTRY;
            season.mnc = skin.index;
            // The activity's resources are made from this, without the base's own overrides: the language goes along.
            Configuration current = base.getResources().getConfiguration();
            if (Build.VERSION.SDK_INT >= 24) season.setLocales(current.getLocales());
            else season.setLocale(current.locale);
            activity.applyOverrideConfiguration(season);
        } catch (RuntimeException e) {
            // Never block a start over a look.
            Log.w(TAG, "season not worn", e);
        }
    }
}
