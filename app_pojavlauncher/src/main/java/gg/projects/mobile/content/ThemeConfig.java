package gg.projects.mobile.content;

import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.EnumMap;
import java.util.Map;

import gg.projects.mobile.season.Occasion;
import gg.projects.mobile.season.Season;
import gg.projects.mobile.season.SeasonCalendar;
import gg.projects.mobile.season.SeasonTheme;

/** Reads the config's {@code theme}. A broken part falls back to its automatic value, never to a broken look. */
public final class ThemeConfig {
    private ThemeConfig() {}

    /** From the text {@link LauncherConfig#themeJson} kept; anything unreadable is no season. */
    public static SeasonTheme read(@Nullable String json) {
        if (json == null) return SeasonTheme.NONE;
        try {
            return read(JsonParser.parseString(json));
        } catch (JsonParseException e) {
            return SeasonTheme.NONE;
        }
    }

    static SeasonTheme read(@Nullable JsonElement value) {
        if (value == null || !value.isJsonObject()) return SeasonTheme.NONE;
        JsonObject theme = value.getAsJsonObject();
        String season = text(theme, "season");
        JsonElement calendar = theme.get("calendar");
        return new SeasonTheme(season == null ? Season.NONE : Season.of(season),
                calendar != null && calendar.isJsonObject() ? calendar(calendar.getAsJsonObject()) : null);
    }

    private static SeasonCalendar calendar(JsonObject calendar) {
        Map<Occasion, SeasonCalendar.Rule> rules = new EnumMap<>(Occasion.class);
        for (Occasion occasion : Occasion.values()) {
            JsonElement rule = calendar.get(occasion.wire);
            if (rule == null || !rule.isJsonObject()) continue;
            JsonObject o = rule.getAsJsonObject();
            JsonElement off = o.get("off");
            rules.put(occasion, new SeasonCalendar.Rule(
                    off != null && off.isJsonPrimitive() && off.getAsJsonPrimitive().isBoolean() && off.getAsBoolean(),
                    text(o, "from"), text(o, "to"), days(o, "daysBefore"), days(o, "daysAfter")));
        }
        String pick = text(calendar, "pick");
        return new SeasonCalendar(pick == null ? null : Season.of(pick),
                Rfc3339.parse(text(calendar, "pickFrom")), Rfc3339.parse(text(calendar, "pickUntil")), rules);
    }

    @Nullable
    private static String text(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }

    @Nullable
    private static Long days(JsonObject object, String key) {
        try {
            return JsonFields.optionalInteger(object, key, 0, 255);
        } catch (JsonFields.Unreadable e) {
            return null;
        }
    }
}
