package gg.projects.mobile.launch;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.provider.Settings;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.appcompat.app.AlertDialog;

import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;
import java.util.List;

/** What the exit screen says about a game's end and what its main button does ({@link GameEnd.Step}). */
public final class EndSteps {
    private EndSteps() {}

    private static final String TAG = "GameEnd";

    /** The end's message over {@code activity}: the step, "Kapatın", and the log to share where somebody may need it. */
    public static void show(final Activity activity, final EndInspector.Ending ending, @Nullable DialogInterface.OnDismissListener closed) {
        new AlertDialog.Builder(activity)
                .setMessage(message(activity, ending))
                .setPositiveButton(button(activity, ending), (d, w) -> take(activity, ending))
                .setNegativeButton(R.string.projects_close, null)
                .setNeutralButton(R.string.projects_share_log, (d, w) -> Tools.shareLog(activity))
                .setOnDismissListener(closed)
                .show();
    }

    /** One short sentence: what happened, and what is left to the player when the button cannot do it. */
    public static String message(Context context, EndInspector.Ending ending) {
        String first = ending.mods.isEmpty() ? "" : ending.mods.get(0);
        boolean several = ending.mods.size() > 1;
        switch (ending.end.kind) {
            case SAVE_CUT:
                return context.getString(R.string.projects_end_save_cut);
            case HEAP_FULL:
                return context.getString(ending.step == GameEnd.Step.MORE_MEMORY ? R.string.projects_end_heap : R.string.projects_end_heap_most);
            case MEMORY_SHORT:
                return context.getString(ending.step == GameEnd.Step.LESS_MEMORY ? R.string.projects_end_memory : R.string.projects_end_memory_apps);
            case DISK_FULL:
                return context.getString(R.string.projects_end_disk);
            case JAVA_ARGS:
                if (ending.step == GameEnd.Step.RESET_ARGS) return context.getString(R.string.projects_end_args);
                break;
            case JAVA_OLD:
                if (ending.step == GameEnd.Step.NEWER_JAVA) return context.getString(R.string.projects_end_java);
                if (!first.isEmpty()) return several ? several(context, ending.mods) : context.getString(R.string.projects_end_mod_wrong, first);
                break;
            case MOD_MISSING:
                return several ? several(context, ending.mods) : context.getString(R.string.projects_end_mod_missing, first, ending.end.other);
            case MOD_WRONG:
                return several ? several(context, ending.mods) : context.getString(R.string.projects_end_mod_wrong, first);
            case MOD_CLASH:
                return several ? several(context, ending.mods) : context.getString(R.string.projects_end_mod_clash, first, ending.end.other);
            case MOD_FAILED:
                return several ? several(context, ending.mods) : context.getString(R.string.projects_end_mod_failed, first);
            case GRAPHICS:
                if (ending.step == GameEnd.Step.DEFAULT_RENDERER) return context.getString(R.string.projects_end_renderer);
                break;
            case UNKNOWN:
                if (ending.step == GameEnd.Step.TURN_OFF || ending.step == GameEnd.Step.MODS_SCREEN) {
                    return context.getString(R.string.projects_end_mod_maybe, first);
                }
                break;
            default:
                break;
        }
        return context.getString(ending.again ? R.string.projects_end_again : R.string.projects_game_closed);
    }

    /** "Bu modlar oyunu durdurdu: A, B ve 2 mod daha." */
    private static String several(Context context, List<String> mods) {
        if (mods.size() == 2) return context.getString(R.string.projects_end_mods_two, mods.get(0), mods.get(1));
        return context.getString(R.string.projects_end_mods_more, mods.get(0), mods.get(1), mods.size() - 2);
    }

    /** The main button's words. */
    public static String button(Context context, EndInspector.Ending ending) {
        switch (ending.step) {
            case TURN_OFF:
                return context.getString(ending.jars.size() > 1 ? R.string.projects_end_do_mods_off : R.string.projects_end_do_mod_off);
            case MODS_SCREEN:
                return context.getString(R.string.projects_end_do_mods);
            case MORE_MEMORY:
                return context.getString(R.string.projects_end_do_memory_more);
            case LESS_MEMORY:
                return context.getString(R.string.projects_end_do_memory_less);
            case RESET_ARGS:
                return context.getString(R.string.projects_end_do_args);
            case NEWER_JAVA:
                return context.getString(R.string.projects_end_do_java);
            case DEFAULT_RENDERER:
                return context.getString(R.string.projects_end_do_renderer);
            case STORAGE:
                return context.getString(R.string.projects_end_do_storage);
            default:
                return context.getString(R.string.projects_sodium_start_again);
        }
    }

    /** Takes the step and starts the game again, where the step is about the game. */
    public static void take(Activity activity, final EndInspector.Ending ending) {
        final Context app = activity.getApplicationContext();
        if (ending.step == GameEnd.Step.STORAGE) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS));
            } catch (ActivityNotFoundException | SecurityException e) {
                Log.w(TAG, "no storage settings", e);
                GameQuit.openLauncher(app);
            }
            return;
        }
        if (ending.step == GameEnd.Step.MODS_SCREEN) {
            ProjectsRelaunch.startMods(app);
            return;
        }
        PojavApplication.sExecutorService.execute(() -> {
            try {
                change(ending);
            } catch (RuntimeException e) {
                // The start comes anyway: it ends the same way and says so again.
                Log.w(TAG, "step " + ending.step + " not taken", e);
            }
            ProjectsRelaunch.start(app);
        });
    }

    @WorkerThread
    @SuppressLint("ApplySharedPref") // the game's own process reads them next
    private static void change(EndInspector.Ending ending) {
        switch (ending.step) {
            case TURN_OFF:
                for (File jar : ending.jars) switchOff(jar);
                break;
            case MORE_MEMORY:
            case LESS_MEMORY:
                LauncherPreferences.DEFAULT_PREF.edit().putInt(EndInspector.PREF_MEMORY, ending.memory).commit();
                LauncherPreferences.PREF_RAM_ALLOCATION = ending.memory;
                break;
            case RESET_ARGS:
                LauncherPreferences.DEFAULT_PREF.edit().putString(EndInspector.PREF_ARGS, "").commit();
                LauncherPreferences.PREF_CUSTOM_JAVA_ARGS = "";
                edit(ending.profileKey, profile -> profile.javaArgs = null);
                break;
            case NEWER_JAVA:
                edit(ending.profileKey, profile -> profile.javaDir = Tools.LAUNCHERPROFILES_RTPREFIX + ending.runtime);
                break;
            case DEFAULT_RENDERER:
                edit(ending.profileKey, profile -> profile.pojavRendererName = null);
                break;
            default:
                break;
        }
    }

    /** {@code <name>.jar.disabled}, as the mods screen does it; the player renames it back to use it again. */
    private static void switchOff(File jar) {
        File disabled = new File(jar.getParentFile(), jar.getName() + ".disabled");
        if (disabled.exists() && !disabled.delete()) Log.w(TAG, "an older copy stays: " + disabled.getName());
        if (!jar.renameTo(disabled)) Log.w(TAG, "could not switch off " + jar.getName());
    }

    private interface Edit {
        void on(MinecraftProfile profile);
    }

    private static void edit(@Nullable String key, Edit edit) {
        MinecraftProfile profile = EndInspector.profile(key);
        if (profile == null) return;
        edit.on(profile);
        LauncherProfiles.write();
    }
}
