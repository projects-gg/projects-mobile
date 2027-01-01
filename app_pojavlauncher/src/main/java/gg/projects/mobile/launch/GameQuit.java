package gg.projects.mobile.launch;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.Nullable;

import net.kdt.pojavlaunch.TestStorageActivity;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A game that failed only after the player quit it (the launcher's CRASH-EXIT, `failed_after_quit` in
 * pl-mc): a mod or the game tripping over something it already let go of. It costs the player nothing, so
 * the exit screen says nothing and the launcher opens, as after any other quit.
 */
public final class GameQuit {
    private GameQuit() {}

    /** What the client logs as it begins its normal shutdown ({@code Minecraft.stop}); a crash never gets there. */
    private static final Pattern STOPPING = Pattern.compile(
            "^(?:\\[[^\\]]*\\] )?\\[(?:Render thread|Client thread|main)/INFO\\](?: \\[[^\\]]*\\])?: Stopping!\\s*$", Pattern.MULTILINE);
    /** The world the game hosts starts being saved as its server stops ... */
    private static final Pattern SAVE_STARTED = Pattern.compile(
            "^(?:\\[[^\\]]*\\] )?\\[Server thread/INFO\\](?: \\[[^\\]]*\\])?: (?:Stopping server|Saving worlds)\\s*$", Pattern.MULTILINE);
    /** ... and is on disk once this is logged (1.16 and newer). */
    private static final String SAVED = "All dimensions are saved";

    /** How far the game got with closing before it ended. */
    enum Close {
        /** It was not closing, or a crash made it close. */
        NONE,
        /** It was closing and its world's save had not finished. */
        SAVE_CUT,
        /** It was closing with nothing left to save. */
        SAVED
    }

    /**
     * The log shows the game's normal shutdown and no crash before it; {@link Close#SAVED} with no world save left
     * unfinished (a version that does not log the save's end counts as unfinished). Minecraft's report about its own
     * slow close ("Client shutdown", 15 seconds after the quit; since 26.2 it then exits with -8) is no crash, also
     * when it comes before the shutdown's first line: for "Bağlan" the clock starts as the window is asked to close.
     */
    static Close close(@Nullable String log) {
        if (log == null) return Close.NONE;
        int stopping = last(STOPPING, log);
        if (stopping < 0) return Close.NONE;
        int crash = GameEnd.firstCrash(log);
        if (crash >= 0 && crash < stopping) return Close.NONE;
        int save = last(SAVE_STARTED, log);
        return save < 0 || log.indexOf(SAVED, save) >= 0 ? Close.SAVED : Close.SAVE_CUT;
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
