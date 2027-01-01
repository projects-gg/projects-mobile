package net.kdt.pojavlaunch;

import static net.kdt.pojavlaunch.Tools.shareLog;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Keep;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import gg.projects.mobile.launch.ConnectTarget;
import gg.projects.mobile.launch.EndInspector;
import gg.projects.mobile.launch.EndSteps;
import gg.projects.mobile.launch.GameEnd;
import gg.projects.mobile.launch.GameQuit;
import gg.projects.mobile.launch.ProjectsRelaunch;
import gg.projects.mobile.launch.SodiumFallback;

@Keep
public class ExitActivity extends AppCompatActivity {
    /** Projects fork: the game process may still be writing its last log lines when this opens. */
    private static final long SETTLE_MS = 400;
    /** Projects fork: the server "Bağlan" closed the game for ({@link ConnectTarget#wire()}). */
    private static final String EXTRA_CONNECT = "connect";

    @Nullable
    private EndInspector.Ending mEnding;

    /** Projects fork: in the app's language on Android 12 and older too (13+ has the app locale). */
    @Override
    protected void attachBaseContext(Context newBase) {
        Context base = net.kdt.pojavlaunch.utils.LocaleUtils.setLocale(newBase);
        super.attachBaseContext(base);
        gg.projects.mobile.season.Seasons.dress(this, base);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Projects fork: Android may have ended the launcher process while the game ran. A new one has
        // not set the storage paths up yet, and the game log is read and shared from there.
        if (Tools.checkStorageRoot(this)) Tools.initStorageConstants(getApplicationContext());
        int code = -1;
        boolean isSignal = false;
        Bundle extras = getIntent().getExtras();
        if(extras != null) {
            code = extras.getInt("code",-1);
            isSignal = extras.getBoolean("isSignal", false);
        }
        // Projects fork: when Sodium kept the game from starting, it is switched off and the player
        // is told in one line, with "start again" (upstream offered to delete it before every start).
        // Otherwise one short, code-free sentence and the step that helps replace upstream's exit code and
        // log file name (gg.projects.mobile.launch.GameEnd).
        final int exitCode = code;
        final boolean signal = isSignal;
        final String connect = extras == null ? null : extras.getString(EXTRA_CONNECT);
        final Context app = getApplicationContext();
        // The activity made again (the phone's theme or language changed under it) keeps what it found.
        mEnding = (EndInspector.Ending) getLastCustomNonConfigurationInstance();
        if (mEnding != null) {
            show(mEnding);
            return;
        }
        new Handler(Looper.getMainLooper()).postDelayed(() -> PojavApplication.sExecutorService.execute(() -> {
            EndInspector.Ending found;
            try {
                found = EndInspector.inspect(app, exitCode, signal);
            } catch (RuntimeException e) {
                Log.w("ExitActivity", "exit not inspected", e);
                found = null;
            }
            final EndInspector.Ending ending = found;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                mEnding = ending;
                if (ending != null && ending.sodium.outcome == SodiumFallback.Outcome.NONE && ending.step == GameEnd.Step.LAUNCHER) {
                    // The player quit and the game failed, or took too long, while it closed: no message.
                    Log.i("ExitActivity", "game exit " + exitCode + " after the player quit: no message");
                    ConnectTarget target = ConnectTarget.read(connect);
                    if (target != null) ProjectsRelaunch.startConnect(app, target);
                    else GameQuit.openLauncher(app);
                    finish();
                } else {
                    show(ending);
                }
            });
        }), SETTLE_MS);
    }

    @Override
    public Object onRetainCustomNonConfigurationInstance() {
        return mEnding;
    }

    private void show(@Nullable EndInspector.Ending ending) {
        SodiumFallback.Result result = ending == null ? null : ending.sodium;
        if (ending != null && result.outcome == SodiumFallback.Outcome.NONE) {
            EndSteps.show(this, ending, dialog -> finish());
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setOnDismissListener(dialog -> ExitActivity.this.finish());
        if (result != null && result.outcome == SodiumFallback.Outcome.PROJECTS) {
            builder.setMessage(R.string.projects_sodium_crash_projects)
                    .setPositiveButton(R.string.projects_sodium_start_again, (d, w) -> ProjectsRelaunch.start(this))
                    .setNegativeButton(R.string.projects_close, null);
        } else if (result != null && result.outcome == SodiumFallback.Outcome.OWN_PROFILE && result.modsDir != null) {
            final java.io.File mods = result.modsDir;
            builder.setMessage(R.string.projects_sodium_crash_own)
                    .setPositiveButton(R.string.projects_sodium_disable_and_start, (d, w) -> {
                        final Context app = getApplicationContext();
                        PojavApplication.sExecutorService.execute(() -> {
                            SodiumFallback.disableOwn(mods);
                            ProjectsRelaunch.start(app);
                        });
                    })
                    .setNegativeButton(R.string.projects_close, null);
        } else {
            builder.setMessage(R.string.projects_game_closed)
                    .setPositiveButton(R.string.projects_close, null)
                    .setNeutralButton(R.string.projects_share_log, (dialog, which) -> shareLog(this));
        }
        builder.show();
    }

    public static void showExitMessage(Context ctx, int code, boolean isSignal) {
        // Projects fork (FIX2): a game that failed while closing for "Bağlan" is not followed by a start.
        // One that only closed too slowly goes on into the server it was closed for.
        String connect = gg.projects.mobile.launch.GameConnect.gameFailed();
        Intent i = new Intent(ctx,ExitActivity.class);
        if (connect != null) i.putExtra(EXTRA_CONNECT, connect);
        i.putExtra("code",code);
        i.putExtra("isSignal", isSignal);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }

}
