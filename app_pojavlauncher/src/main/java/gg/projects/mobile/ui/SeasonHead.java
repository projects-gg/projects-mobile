package gg.projects.mobile.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;

import java.lang.ref.SoftReference;

import gg.projects.mobile.mods.Motion;
import gg.projects.mobile.season.SeasonSkin;
import gg.projects.mobile.season.Seasons;

/**
 * PHONE-061: the season's key art across the head of the home screen's Projects card, the emblem and the name on its
 * dark foot, which fades into the card. The card's background draws it, so every home layout has it, clipped to the
 * card's corners; its room is there from the first frame and the picture comes in when it is read. Nothing outside a
 * season.
 */
final class SeasonHead extends Drawable {
    /** The dragon's head from the top of the whole painting, which the files hold the upper {@link #KEPT} of. */
    private static final float HEAD = 0.27f;
    private static final float KEPT = 0.8f;
    private static final long FADE_MS = 220;

    /** The last picture read: a rotation, or the way back from the settings, shows it at once. */
    private static SeasonSkin sSkin;
    private static SoftReference<Bitmap> sArt = new SoftReference<>(null);

    private final Drawable mCard;
    private final int mHeight;
    private final float mDensity;
    private final int mSurface;
    private final Path mBand = new Path();
    private final Paint mArtPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint mFadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @Nullable
    private Bitmap mArt;
    private float mShown;

    /** Gives the card its season's head; {@code row} (the emblem and the name) goes down to the picture's foot. */
    static void wear(View card, View row) {
        final Context context = card.getContext();
        final SeasonSkin skin = Seasons.worn(context);
        if (skin == null || row == null) return;
        Resources res = context.getResources();
        int height = res.getDimensionPixelSize(R.dimen.projects_season_head);
        final SeasonHead head = new SeasonHead(context, card.getBackground(), height);
        int top = card.getPaddingTop();
        card.setBackground(head);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) row.getLayoutParams();
        lp.topMargin = height - top - res.getDimensionPixelSize(R.dimen.projects_season_head_row);
        row.setLayoutParams(lp);

        Bitmap art = sSkin == skin ? sArt.get() : null;
        if (art != null) {
            head.show(art, false);
            return;
        }
        final Resources appResources = context.getApplicationContext().getResources();
        // A thread of its own: the app's shared ones may be busy unpacking at a first start.
        new Thread(() -> {
            final Bitmap read;
            try {
                read = BitmapFactory.decodeResource(appResources, art(skin));
            } catch (OutOfMemoryError e) {
                return;
            }
            if (read == null) return;
            Tools.runOnUiThread(() -> {
                sSkin = skin;
                sArt = new SoftReference<>(read);
                head.show(read, Motion.enabled(context));
            });
        }, "season-art").start();
    }

    @DrawableRes
    private static int art(SeasonSkin skin) {
        switch (skin) {
            case WINTER:
                return R.drawable.season_winter;
            case RAMADAN_FEAST:
                return R.drawable.season_ramadan_feast;
            case SACRIFICE_FEAST:
                return R.drawable.season_sacrifice_feast;
            case HALLOWEEN:
                return R.drawable.season_halloween;
            case EVENT:
                return R.drawable.season_event;
            case VALENTINE:
                return R.drawable.season_valentine;
            case RAMADAN:
                return R.drawable.season_ramadan;
            case EASTER:
                return R.drawable.season_easter;
            case APRIL_FOOLS:
                return R.drawable.season_april_fools;
            default:
                return R.drawable.season_holiday;
        }
    }

    private SeasonHead(Context context, Drawable card, int height) {
        mCard = card;
        mHeight = height;
        mDensity = context.getResources().getDisplayMetrics().density;
        mSurface = ContextCompat.getColor(context, R.color.projects_obsidian_900);
    }

    private void show(Bitmap art, boolean fade) {
        mArt = art;
        place();
        if (!fade) {
            mShown = 1;
            invalidateSelf();
            return;
        }
        ValueAnimator in = ValueAnimator.ofFloat(0f, 1f);
        in.setDuration(FADE_MS);
        in.addUpdateListener(a -> {
            mShown = (float) a.getAnimatedValue();
            invalidateSelf();
        });
        in.start();
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        mCard.setBounds(bounds);
        // Inside the card's 1 dp line, with its corners.
        float l = bounds.left + mDensity, t = bounds.top + mDensity, r = bounds.right - mDensity, radius = 9 * mDensity;
        mBand.reset();
        mBand.addRoundRect(new RectF(l, t, r, bounds.top + mHeight), new float[]{radius, radius, radius, radius, 0, 0, 0, 0}, Path.Direction.CW);
        int rgb = mSurface & 0x00FFFFFF;
        // Eased: a straight fade ends in an edge the eye finds.
        mFadePaint.setShader(new LinearGradient(0, bounds.top + mHeight * 0.36f, 0, bounds.top + mHeight,
                new int[]{rgb, 0x1E000000 | rgb, 0x73000000 | rgb, 0xCC000000 | rgb, 0xF5000000 | rgb, mSurface},
                new float[]{0f, 0.2f, 0.45f, 0.68f, 0.86f, 1f}, Shader.TileMode.CLAMP));
        place();
    }

    /** The picture as wide as the card; a wide card shows the strip with the dragon's head. */
    private void place() {
        Rect bounds = getBounds();
        if (mArt == null || bounds.isEmpty()) return;
        float scale = bounds.width() / (float) mArt.getWidth();
        float art = mArt.getHeight() * scale;
        if (art < mHeight) {
            scale *= mHeight / art;
            art = mHeight;
        }
        float head = art / KEPT * HEAD;
        float up = Math.max(0, Math.min(art - mHeight, head - mHeight * 0.42f));
        Matrix matrix = new Matrix();
        matrix.setScale(scale, scale);
        matrix.postTranslate(bounds.left + (bounds.width() - mArt.getWidth() * scale) / 2f, bounds.top - up);
        BitmapShader shader = new BitmapShader(mArt, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setLocalMatrix(matrix);
        mArtPaint.setShader(shader);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        mCard.draw(canvas);
        if (mArt == null || mShown <= 0) return;
        mArtPaint.setAlpha(Math.round(255 * mShown));
        canvas.drawPath(mBand, mArtPaint);
        canvas.drawPath(mBand, mFadePaint);
    }

    @Override
    public void getOutline(@NonNull android.graphics.Outline outline) {
        mCard.getOutline(outline);
    }

    @Override
    public void setAlpha(int alpha) {
        mCard.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        mCard.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
