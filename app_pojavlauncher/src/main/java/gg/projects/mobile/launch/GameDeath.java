package gg.projects.mobile.launch;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.WorkerThread;

import net.kdt.pojavlaunch.prefs.LauncherPreferences;

/**
 * A game whose process simply went away: Android killed it for its memory, or it crashed where nothing of ours could
 * catch it. No exit screen opens for those, so the launcher asks Android (11 and newer) what became of the last
 * game and says it once, while the player still wonders.
 */
public final class GameDeath {
    private GameDeath() {}

    private static final String TAG = "GameEnd";
    private static final String PREFS = "projects_game_end";
    private static final String KEY_CHECKED = "death_checked";
    private static final String GAME_PROCESS = ":game";
    /** An older end is no news any more. */
    private static final long FRESH_MS = 30 * 60_000;
    private static final int SIGKILL = 9;
    /** What the game's process leaves with Android right before it ends itself. */
    private static final byte[] LEFT = {'l', 'e', 'f', 't'};

    @Nullable
    private static volatile Context sGame;

    /** The game's process is about to start the game. */
    static void gameStarting(Context context) {
        sGame = context.getApplicationContext();
    }

    /** This process ends itself now: whatever Android notes about its end, the phone did not take the game away. */
    public static void leaving() {
        Context game = sGame;
        if (game == null || Build.VERSION.SDK_INT < 30) return;
        try {
            ActivityManager manager = (ActivityManager) game.getSystemService(Context.ACTIVITY_SERVICE);
            if (manager != null) manager.setProcessStateSummary(LEFT);
        } catch (RuntimeException e) {
            Log.w(TAG, "end not noted", e);
        }
    }

    /** What to tell about the last game, or null (almost always); each game is looked at until its end is known. */
    @Nullable
    @WorkerThread
    public static EndInspector.Ending look(Context context) {
        if (Build.VERSION.SDK_INT < 30) return null;
        LaunchRecord record = LaunchRecord.read(context);
        if (record == null) return null;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.getLong(KEY_CHECKED, 0) == record.startedAt) return null;
        ApplicationExitInfo info;
        try {
            info = lastGame(context, record.startedAt);
        } catch (RuntimeException e) {
            Log.w(TAG, "ends not read", e);
            return null;
        }
        if (info == null) return null; // it runs, or Android did not note it
        prefs.edit().putLong(KEY_CHECKED, record.startedAt).apply();
        boolean left = info.getProcessStateSummary() != null && info.getProcessStateSummary().length > 0;
        Cause cause = cause(info.getReason(), info.getStatus(), left, ActivityManager.isLowMemoryKillReportSupported());
        Log.i(TAG, "last game's process: reason " + info.getReason() + ", status " + info.getStatus() + (left ? ", left by itself" : "") + ": " + cause);
        if (cause == Cause.NONE || System.currentTimeMillis() - info.getTimestamp() > FRESH_MS) return null;
        LaunchRecord.consume(context);
        GameEnd.Facts facts = new GameEnd.Facts();
        int recommended = LauncherPreferences.findBestRAMAllocation(context);
        facts.canLowerMemory = LauncherPreferences.DEFAULT_PREF.getInt(EndInspector.PREF_MEMORY, recommended) > recommended;
        GameEnd.End end = GameEnd.End.of(cause == Cause.MEMORY ? GameEnd.Kind.KILLED : GameEnd.Kind.UNKNOWN);
        EndInspector.Ending ending = new EndInspector.Ending(end, GameEnd.step(end, facts), new SodiumFallback.Result(SodiumFallback.Outcome.NONE, null));
        ending.profileKey = record.profileKey;
        ending.memory = recommended;
        return ending;
    }

    @Nullable
    @RequiresApi(30)
    private static ApplicationExitInfo lastGame(Context context, long since) {
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) return null;
        ApplicationExitInfo last = null;
        for (ApplicationExitInfo info : manager.getHistoricalProcessExitReasons(context.getPackageName(), 0, 16)) {
            if (info.getProcessName() == null || !info.getProcessName().endsWith(GAME_PROCESS) || info.getTimestamp() < since) continue;
            if (last == null || info.getTimestamp() > last.getTimestamp()) last = info;
        }
        return last;
    }

    enum Cause { NONE, MEMORY, CRASH }

    /**
     * {@code left}: the process ended itself. Phones that do not report a kill for memory note the bare signal,
     * which then is the phone's: our own ends are marked, and the player's swipe has a reason of its own.
     */
    static Cause cause(int reason, int status, boolean left, boolean reportsMemory) {
        if (left) return Cause.NONE;
        switch (reason) {
            case 3: // ApplicationExitInfo.REASON_LOW_MEMORY
                return Cause.MEMORY;
            case 2: // REASON_SIGNALED
                return status == SIGKILL && !reportsMemory ? Cause.MEMORY : Cause.NONE;
            case 5: // REASON_CRASH_NATIVE
                return Cause.CRASH;
            default:
                return Cause.NONE;
        }
    }
}
