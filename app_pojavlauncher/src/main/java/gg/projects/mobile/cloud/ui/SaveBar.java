package gg.projects.mobile.cloud.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import net.kdt.pojavlaunch.R;

import gg.projects.mobile.mods.Motion;

/**
 * The bar under an editor while it has unsaved changes: one line (what saving does), "Vazgeç" and "Kaydet". It slides
 * up when the first change is made and down when the changes are saved or undone (transform only; reduced motion
 * shows and hides it). In landscape the words and the buttons share one line: stacked they took half of the page.
 */
final class SaveBar {
    private final FrameLayout mHost;
    private final LinearLayout mLine;
    private final LinearLayout mButtons;
    private final TextView mText;
    private final Button mSave;
    private final Button mCancel;
    private boolean mShown;
    @Nullable
    private CharSequence mLabel;

    SaveBar(Context c, FrameLayout host, final Runnable onCancel, final Runnable onSave) {
        mHost = host;
        LinearLayout bar = new LinearLayout(c) {
            @Override
            protected void onConfigurationChanged(Configuration now) {
                super.onConfigurationChanged(now);
                arrange(now);
            }
        };
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(CloudUi.color(c, R.color.projects_obsidian_900));
        View hairline = new View(c);
        hairline.setBackgroundColor(CloudUi.color(c, R.color.projects_obsidian_700));
        bar.addView(hairline, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, CloudUi.dp(c, 1))));
        mText = CloudUi.text(c, "", 13.5f, R.color.projects_ash_300, false);
        mText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        mLine = new LinearLayout(c);
        mLine.setGravity(Gravity.CENTER_VERTICAL);
        mLine.addView(mText);
        mButtons = new LinearLayout(c);
        mButtons.setOrientation(LinearLayout.HORIZONTAL);
        mCancel = CloudUi.button(c, c.getString(R.string.projects_cloud_settings_cancel), false, v -> onCancel.run());
        mButtons.addView(mCancel);
        mSave = CloudUi.button(c, c.getString(R.string.projects_cloud_settings_save), true, v -> onSave.run());
        mButtons.addView(mSave);
        mLine.addView(mButtons);
        bar.addView(mLine, CloudUi.matchWrap());
        arrange(c.getResources().getConfiguration());
        host.addView(bar);
    }

    private void arrange(Configuration now) {
        Context c = mHost.getContext();
        boolean wide = now.orientation == Configuration.ORIENTATION_LANDSCAPE;
        mLine.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        mText.setPadding(CloudUi.dp(c, 20), CloudUi.dp(c, wide ? 8 : 10), CloudUi.dp(c, 20), CloudUi.dp(c, wide ? 8 : 0));
        mText.setLayoutParams(wide ? CloudUi.weight(1f) : CloudUi.matchWrap());
        mButtons.setPadding(CloudUi.dp(c, wide ? 0 : 16), CloudUi.dp(c, 8), CloudUi.dp(c, 16), CloudUi.dp(c, wide ? 8 : 12));
        mButtons.setLayoutParams(wide ? wrap() : CloudUi.matchWrap());
        for (Button b : new Button[]{mCancel, mSave}) {
            b.setMinWidth(wide ? CloudUi.dp(c, 132) : 0);
            LinearLayout.LayoutParams lp = wide ? wrap() : CloudUi.weight(1f);
            if (b == mSave) lp.setMarginStart(CloudUi.dp(c, 10));
            b.setLayoutParams(lp);
        }
    }

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    View saveButton() {
        return mSave;
    }

    /** The main button's words instead of "Kaydet" ("Kaydet ve başlat"); null for "Kaydet". */
    void setSaveLabel(@Nullable CharSequence label) {
        mLabel = label;
    }

    void set(boolean show, boolean saving, CharSequence words) {
        Context c = mHost.getContext();
        mSave.setEnabled(!saving);
        mCancel.setEnabled(!saving);
        mSave.setText(saving ? c.getString(R.string.projects_cloud_settings_saving)
                : mLabel != null ? mLabel : c.getString(R.string.projects_cloud_settings_save));
        mText.setText(saving ? c.getString(R.string.projects_cloud_settings_saving) : words);
        if (show == mShown) return;
        mShown = show;
        final View bottom = mHost;
        bottom.animate().cancel();
        if (show) {
            bottom.setVisibility(View.VISIBLE);
            if (Motion.enabled(c)) {
                bottom.post(() -> {
                    bottom.setTranslationY(bottom.getHeight());
                    bottom.animate().translationY(0f).setDuration(220).setInterpolator(Motion.EASE_OUT).start();
                });
            }
        } else if (Motion.enabled(c) && bottom.getHeight() > 0) {
            bottom.animate().translationY(bottom.getHeight()).setDuration(Motion.EXIT_MS).setInterpolator(Motion.EASE_OUT)
                    .withEndAction(() -> {
                        bottom.setVisibility(View.GONE);
                        bottom.setTranslationY(0f);
                    }).start();
        } else {
            bottom.setVisibility(View.GONE);
        }
    }
}
