package gg.projects.mobile.launch;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import net.kdt.pojavlaunch.Architecture;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.multirt.MultiRTUtils;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import gg.projects.mobile.content.PackState;
import gg.projects.mobile.join.ProjectsProfile;

/** Gathers what is known about a game that ended with an error and asks {@link GameEnd} for its next step. */
public final class EndInspector {
    private EndInspector() {}

    private static final String TAG = "GameEnd";
    private static final String PREFS = "projects_game_end";
    private static final String KEY_LAST = "last";
    private static final String KEY_COUNT = "count";
    /** Settings → Java: the heap ({@code allocation}) and the player's own JVM arguments ({@code javaArgs}). */
    static final String PREF_MEMORY = "allocation";
    static final String PREF_ARGS = "javaArgs";

    /** Everything the exit screen shows and its button needs. */
    public static final class Ending {
        public final GameEnd.End end;
        public final GameEnd.Step step;
        public final SodiumFallback.Result sodium;
        /** The names of the mods to blame, as the player knows them. */
        public final List<String> mods = new ArrayList<>();
        /** TURN_OFF: the jars to switch off. */
        public final List<File> jars = new ArrayList<>();
        /** MORE_MEMORY, LESS_MEMORY: the new heap in MB. */
        public int memory;
        /** NEWER_JAVA: the runtime to start on. */
        @Nullable public String runtime;
        @Nullable public String profileKey;
        /** The same end came the last time too. */
        public boolean again;

        Ending(GameEnd.End end, GameEnd.Step step, SodiumFallback.Result sodium) {
            this.end = end;
            this.step = step;
            this.sodium = sodium;
        }
    }

    /** Looks at the game that just ended with an error (exit {@code code}); runs once per game. */
    @WorkerThread
    public static Ending inspect(Context context, int code, boolean signal) {
        LaunchRecord record = LaunchRecord.read(context);
        LaunchRecord.consume(context);
        long age = record == null ? -1 : System.currentTimeMillis() - record.startedAt;
        if (age < 0 || age > SodiumFallback.MAX_RECORD_AGE_MS) record = null;

        SodiumFallback.Result sodium = SodiumFallback.inspect(context, record, code, signal);
        File logFile = Tools.DIR_GAME_HOME == null ? null : new File(Tools.DIR_GAME_HOME, "latestlog.txt");
        String log = logFile == null ? null : SodiumFallback.tail(logFile, SodiumFallback.LOG_TAIL_BYTES);
        boolean truncated = logFile != null && logFile.length() > SodiumFallback.LOG_TAIL_BYTES;
        String crash = null;
        String fatal = null;
        if (record != null) {
            File gameDir = new File(record.gameDir);
            crash = SodiumFallback.newest(new File(gameDir, "crash-reports"), "crash-", ".txt", record.startedAt);
            fatal = SodiumFallback.newest(gameDir, "hs_err_pid", ".log", record.startedAt);
        }
        GameEnd.End end = GameEnd.diagnose(log, truncated, crash, fatal);

        GameEnd.Facts facts = new GameEnd.Facts();
        facts.startup = record != null && SodiumCrash.duringStartup(log, truncated, age);
        ModIds.TurnOff off = null;
        List<String> ids = new ArrayList<>();
        File modsDir = record == null ? null : new File(record.gameDir, "mods");
        if (modsDir != null && modsDir.isDirectory()) {
            Map<String, ModIds.Info> jars = ModIds.folder(modsDir);
            for (GameEnd.Mod mod : end.mods) ids.add(mod.id);
            if (ids.isEmpty()) {
                String id = ModIds.idOfClass(modsDir, jars, end.classes);
                if (id != null) ids.add(id);
                else if (!end.mixinIds.isEmpty()) ids.add(end.mixinIds.get(0));
            }
            off = ModIds.turnOff(jars, managed(record), ids);
            facts.canTurnOff = !off.jars.isEmpty();
            facts.packMod = off.managed && !off.needed;
        }
        MinecraftProfile profile = record == null ? null : profile(record.profileKey);
        facts.ownRenderer = record != null && record.profileRenderer != null;
        facts.hasOwnArgs = !LauncherPreferences.DEFAULT_PREF.getString(PREF_ARGS, "").trim().isEmpty()
                || (profile != null && profile.javaArgs != null && !profile.javaArgs.trim().isEmpty());
        int device = Tools.getTotalDeviceMemory(context);
        int recommended = LauncherPreferences.findBestRAMAllocation(context);
        int current = LauncherPreferences.DEFAULT_PREF.getInt(PREF_MEMORY, recommended);
        int more = GameEnd.moreMemory(current, device, Architecture.is32BitsDevice());
        int less = GameEnd.lessMemory(current, recommended);
        facts.canRaiseMemory = more > 0;
        facts.canLowerMemory = less > 0;
        String runtime = end.java > 0 && profile != null ? MultiRTUtils.getNearestJreName(end.java) : null;
        facts.hasNewerJava = runtime != null;
        facts.repeated = repeated(context, record, end, ids);

        Ending ending = new Ending(end, GameEnd.step(end, facts), sodium);
        ending.again = facts.repeated > 1;
        ending.profileKey = record == null ? null : record.profileKey;
        ending.runtime = runtime;
        ending.memory = ending.step == GameEnd.Step.MORE_MEMORY ? more : less;
        for (GameEnd.Mod mod : end.mods) ending.mods.add(off != null && off.names.containsKey(mod.id) ? off.names.get(mod.id) : mod.name);
        if (ending.mods.isEmpty() && off != null) {
            for (String id : ids) ending.mods.add(off.names.containsKey(id) ? off.names.get(id) : id);
        }
        if (off != null) for (String jar : off.jars) ending.jars.add(new File(modsDir, jar));
        Log.i(TAG, "game exit " + code + (signal ? " (signal)" : "") + ": " + end.kind + ", mods " + ids + ", step " + ending.step
                + ", time " + facts.repeated + ", Sodium " + sodium.outcome);
        return ending;
    }

    /** The jars the Projects pack put into the folder; a profile of the player's has none. */
    private static Set<String> managed(LaunchRecord record) {
        if (!ProjectsProfile.KEY.equals(record.profileKey)) return Collections.emptySet();
        PackState state = PackState.load(new File(record.gameDir));
        Set<String> names = new HashSet<>();
        if (state != null) for (String path : state.files.keySet()) if (path.startsWith("mods/")) names.add(path.substring(5));
        return names;
    }

    @Nullable
    static MinecraftProfile profile(@Nullable String key) {
        if (key == null) return null;
        try {
            LauncherProfiles.load();
            return LauncherProfiles.mainProfileJson.profiles.get(key);
        } catch (RuntimeException e) {
            Log.w(TAG, "profile not read", e);
            return null;
        }
    }

    /** How many times in a row the same profile ended the same way; a game that ended well in between starts over. */
    private static int repeated(Context context, @Nullable LaunchRecord record, GameEnd.End end, List<String> ids) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (end.kind == GameEnd.Kind.QUIT || record == null) {
            prefs.edit().clear().apply();
            return 1;
        }
        String shape = record.profileKey + '|' + end.kind + '|' + ids + '|' + (end.classes.isEmpty() ? "" : end.classes.get(0));
        int count = !record.afterGoodEnd && shape.equals(prefs.getString(KEY_LAST, null)) ? prefs.getInt(KEY_COUNT, 0) + 1 : 1;
        prefs.edit().putString(KEY_LAST, shape).putInt(KEY_COUNT, count).apply();
        return count;
    }
}
