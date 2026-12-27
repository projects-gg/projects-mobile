package gg.projects.mobile.launch;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import net.kdt.pojavlaunch.TestStorageActivity;
import net.kdt.pojavlaunch.Tools;

import java.io.File;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A game that failed only after the player quit it (the launcher's CRASH-EXIT, `failed_after_quit` in
 * pl-mc): a mod or the game tripping over something it already let go of. It costs the player nothing, so
 * the exit screen says nothing and the launcher opens, as after any other quit.
 */
public final class GameQuit {
    private GameQuit() {}

    private static final int LOG_TAIL_BYTES = 768 * 1024;
    /** What the client logs as it begins its normal shutdown ({@code Minecraft.stop}); a crash never gets there. */
    private static final Pattern STOPPING = Pattern.compile(
            "^(?:\\[[^\\]]*\\] )?\\[(?:Render thread|Client thread|main)/INFO\\](?: \\[[^\\]]*\\])?: Stopping!\\s*$", Pattern.MULTILINE);
    /** The world the game hosts starts being saved as its server stops ... */
    private static final Pattern SAVE_STARTED = Pattern.compile(
            "^(?:\\[[^\\]]*\\] )?\\[Server thread/INFO\\](?: \\[[^\\]]*\\])?: (?:Stopping server|Saving worlds)\\s*$", Pattern.MULTILINE);
    /** ... and is on disk once this is logged (1.16 and newer). */
    private static final String SAVED = "All dimensions are saved";
    private static final String CRASH_SAVED = "Crash report saved to: #@!@#";

    /** The game that just ended had been played, and failed only while it was closing. */
    @WorkerThread
    public static boolean failedAfterQuit() {
        if (Tools.DIR_GAME_HOME == null) return false;
        File file = new File(Tools.DIR_GAME_HOME, "latestlog.txt");
        String log = SodiumFallback.tail(file, LOG_TAIL_BYTES);
        return failedAfterQuit(log) && (file.length() > LOG_TAIL_BYTES || SodiumCrash.soundWasUp(log));
    }

    /**
     * The log shows the game's normal shutdown, no crash report saved before it, and no world save left
     * unfinished (a version that does not log the save's end counts as unfinished).
     */
    static boolean failedAfterQuit(@Nullable String log) {
        if (log == null) return false;
        int stopping = last(STOPPING, log);
        if (stopping < 0) return false;
        int crash = log.indexOf(CRASH_SAVED);
        if (crash >= 0 && crash < stopping) return false;
        int save = last(SAVE_STARTED, log);
        return save < 0 || log.indexOf(SAVED, save) >= 0;
    }

    private static int last(Pattern pattern, String log) {
        Matcher m = pattern.matcher(log);
        int at = -1;
        while (m.find()) at = m.start();
        return at;
    }

    /** The launcher, where a quit game leaves the player. */
    public static void openLauncher(Context context) {
        context.startActivity(new Intent(context, TestStorageActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }
}
