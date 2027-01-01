package gg.projects.mobile.season;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;

import com.kdt.mcgui.ProgressLayout;

import gg.projects.mobile.ProjectsContent;
import gg.projects.mobile.content.Snapshot;

/**
 * Keeps the home screen in the right season while it is open: when Studio's calendar arrives, at the moment the look
 * changes, and on the way back to the launcher. The launcher starts again in its new colours, as it does for a new
 * language. One timer to the next change and none while the home screen is away; a dialog or running work is never cut
 * off, the change waits for them.
 */
public final class SeasonClock implements ProjectsContent.Listener {
    private static final long BUSY_MS = 2000;
    /** Past the change by a little, so the clock is over it too. */
    private static final long AFTER_MS = 250;
    /** A longer wait wakes once in between: the phone's date may have been changed meanwhile. */
    private static final long LONGEST_MS = 6 * 3600_000L;

    /** The look the launcher last started again for: one a phone does not take on is not tried over and over. */
    @Nullable
    private static String sTried;

    private final Activity mActivity;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final Runnable mLook = this::look;

    public SeasonClock(Activity activity) {
        mActivity = activity;
    }

    public void start() {
        ProjectsContent.addListener(this);
        // After the first frame: an outdated look is replaced by a restart, which a resuming activity must not do yet.
        mMain.post(mLook);
    }

    public void stop() {
        ProjectsContent.removeListener(this);
        mMain.removeCallbacks(mLook);
    }

    @Override
    public void onContent(@Nullable Snapshot snapshot, boolean refreshing) {
        if (snapshot == null || snapshot.config == null) return;
        Seasons.keep(mActivity, snapshot.config.themeJson);
        mMain.removeCallbacks(mLook);
        mMain.post(mLook);
    }

    private void look() {
        mMain.removeCallbacks(mLook);
        if (mActivity.isFinishing() || mActivity.isChangingConfigurations()) return;
        if (Seasons.outdated(mActivity)) {
            String look = Seasons.look(mActivity);
            if (look.equals(sTried)) return;
            if (mActivity.hasWindowFocus() && !ProgressLayout.hasProcesses()) {
                sTried = look;
                mActivity.recreate();
            } else {
                mMain.postDelayed(mLook, BUSY_MS);
            }
            return;
        }
        sTried = null;
        Long change = Seasons.nextChange(mActivity);
        if (change != null) mMain.postDelayed(mLook, Math.min(Math.max(0, change - System.currentTimeMillis()) + AFTER_MS, LONGEST_MS));
    }
}
