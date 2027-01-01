package gg.projects.mobile.ui;

import android.animation.ValueAnimator;
import android.content.Context;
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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import net.kdt.pojavlaunch.R;

import java.util.ArrayList;
import java.util.List;

import gg.projects.mobile.mods.Motion;
import gg.projects.mobile.season.PlayTrim;
import gg.projects.mobile.season.SeasonSkin;
import gg.projects.mobile.season.Seasons;
import gg.projects.mobile.season.Stroke;

/**
 * The gold play actions (M14; the desktop's PlayButton, design.md's "one loud thing"): a hextech
 * cut face with the gold gradient (gold-200 → 400 → 500 → 600), an inner bevel (a light top edge,
 * an ember foot), optionally seated in a darker socket plate, darker while pressed. A sheen crosses
 * it once when the action is accepted ({@link #sheen}); nothing moves on its own.
 *
 * <p>PHONE-061: in a season OYNA also wears its ornament ({@link PlayTrim}): snow on its top edge, tiles at its ends, a
 * web in its corner. What lies on the edge rises above the view, so its parent must not clip ({@link #risesAbove}).
 */
public final class PlayButtonDrawable extends Drawable {
    private final Paint mSocketPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFacePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFocusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mSocket = new Path();
    private final Path mFace = new Path();
    private final Path mFocusRing = new Path();
    private final RectF mFaceRect = new RectF();
    private final Matrix mSheenMatrix = new Matrix();
    private final Rect mPadding;

    private final boolean mWithSocket;
    private final float mSocketInset;
    private final float mCut;
    private final float mDensity;
    private final int mGold200, mGold400, mGold500, mGold600, mDisabled, mInk;

    private boolean mPressed;
    private boolean mEnabled = true;
    private boolean mFocused;
    private float mSheen = -1f;
    private ValueAnimator mSheenAnimator;
    private LinearGradient mFaceUp, mFaceDown;
    private int mAlpha = 255;

    /** One path of the season's ornament, in px from the drawable's own origin. */
    private static final class Mark {
        final Path path;
        final int color;
        final float width;

        Mark(Path path, int color, float width) {
            this.path = path;
            this.color = color;
            this.width = width;
        }
    }

    /** A disabled button's ornament steps back with it. */
    private static final float QUIET = 0.45f;

    @Nullable
    private final SeasonSkin mSkin;
    private final int mWord, mSocketTop, mSocketFoot;
    private final Paint mMarkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Mark> mEngraved = new ArrayList<>();
    private final List<Mark> mOnEdge = new ArrayList<>();

    public PlayButtonDrawable(Context context, boolean withSocket) {
        mDensity = context.getResources().getDisplayMetrics().density;
        mWithSocket = withSocket;
        mSocketInset = withSocket ? 3 * mDensity : 0f;
        mCut = (withSocket ? 11 : 9) * mDensity;
        mGold200 = ContextCompat.getColor(context, R.color.projects_gold_200);
        mGold400 = ContextCompat.getColor(context, R.color.projects_gold_400);
        mGold500 = ContextCompat.getColor(context, R.color.projects_gold_500);
        mGold600 = ContextCompat.getColor(context, R.color.projects_gold_600);
        mDisabled = ContextCompat.getColor(context, R.color.projects_obsidian_700);
        mInk = ContextCompat.getColor(context, R.color.projects_ember_900);
        mWord = ContextCompat.getColor(context, R.color.projects_on_gold);
        mSocketTop = (mInk & 0x00FFFFFF) | 0xE6000000;
        mSocketFoot = (ContextCompat.getColor(context, R.color.projects_obsidian_950) & 0x00FFFFFF) | 0xF2000000;
        mSkin = withSocket ? Seasons.worn(context) : null;
        mMarkPaint.setStrokeCap(Paint.Cap.ROUND);
        mFocusPaint.setStyle(Paint.Style.STROKE);
        mFocusPaint.setStrokeWidth(2 * mDensity);
        // MOB-PARITY: the focus ring (a keyboard, a gamepad). gold-200 drawn on the face vanished into its gold top.
        // OYNA rings its face in the socket's gap with gold-300 (design.md §8: 2 dp, 2 dp out); the socketless
        // "Projects'e katıl" has no room outside, so an ember ring sits inside its face.
        mFocusPaint.setColor(withSocket ? ContextCompat.getColor(context, R.color.projects_gold_300)
                : (ContextCompat.getColor(context, R.color.projects_ember_900) & 0x00FFFFFF) | 0xD9000000);
        int h = Math.round(16 * mDensity + mSocketInset), v = Math.round(8 * mDensity + mSocketInset);
        mPadding = new Rect(h, v, h, v);
    }

    /** The season's ornament rises above the button's own bounds. */
    public boolean risesAbove() {
        return mSkin != null && !PlayTrim.of(mSkin, PlayTrim.HEIGHT * 4).edge.isEmpty();
    }

    /** The season's ornament for a face {@code l t r b} px: drawn for a face 48 high, scaled to this one. */
    private void trim(float l, float t, float r, float b) {
        mEngraved.clear();
        mOnEdge.clear();
        if (mSkin == null || b <= t) return;
        float scale = (b - t) / PlayTrim.HEIGHT;
        Matrix place = new Matrix();
        place.setScale(scale, scale);
        place.postTranslate(l, t);
        PlayTrim trim = PlayTrim.of(mSkin, (r - l) / scale);
        marks(trim.face, place, scale, mEngraved);
        marks(trim.edge, place, scale, mOnEdge);
    }

    @android.annotation.SuppressLint("RestrictedApi") // The parser vector drawables use; the ornaments are SVG paths.
    private void marks(List<Stroke> strokes, Matrix place, float scale, List<Mark> out) {
        for (Stroke stroke : strokes) {
            Path path = androidx.core.graphics.PathParser.createPathFromPathData(stroke.path);
            if (path == null) continue;
            path.transform(place);
            int color = stroke.fill != 0 ? stroke.fill : stroke.stroke;
            if (color == Stroke.INK) color = mWord;
            color = (color & 0x00FFFFFF) | Math.round((color >>> 24) * stroke.opacity) << 24;
            out.add(new Mark(path, color, stroke.fill != 0 ? 0 : stroke.width * scale));
        }
    }

    private void drawMarks(Canvas canvas, List<Mark> marks) {
        for (Mark mark : marks) {
            mMarkPaint.setStyle(mark.width > 0 ? Paint.Style.STROKE : Paint.Style.FILL);
            mMarkPaint.setStrokeWidth(mark.width);
            mMarkPaint.setColor(mark.color);
            mMarkPaint.setAlpha(Math.round((mark.color >>> 24) * (mAlpha / 255f) * (mEnabled ? 1f : QUIET)));
            canvas.drawPath(mark.path, mMarkPaint);
        }
    }

    /** How long one crossing of the sheen takes. */
    public static final long SHEEN_MS = 650;

    /** One crossing of the sheen; none with animations off. Returns true when it plays. */
    public boolean sheen(Context context) {
        if (!Motion.enabled(context)) return false;
        if (mSheenAnimator != null) mSheenAnimator.cancel();
        mSheenAnimator = ValueAnimator.ofFloat(0f, 1f);
        mSheenAnimator.setDuration(SHEEN_MS);
        mSheenAnimator.setInterpolator(new android.view.animation.PathInterpolator(0.45f, 0f, 0.25f, 1f));
        mSheenAnimator.addUpdateListener(a -> {
            mSheen = (float) a.getAnimatedValue();
            invalidateSelf();
        });
        mSheenAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                mSheen = -1f;
                invalidateSelf();
            }
        });
        mSheenAnimator.start();
        return true;
    }

    private static void chamfer(Path path, float l, float t, float r, float b, float cut) {
        cut = Math.min(cut, Math.min(r - l, b - t) / 2f);
        path.reset();
        path.moveTo(l + cut, t);
        path.lineTo(r, t);
        path.lineTo(r, b - cut);
        path.lineTo(r - cut, b);
        path.lineTo(l, b);
        path.lineTo(l, t + cut);
        path.close();
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        chamfer(mSocket, bounds.left, bounds.top, bounds.right, bounds.bottom, mCut + mSocketInset * 0.6f);
        float l = bounds.left + mSocketInset, t = bounds.top + mSocketInset;
        float r = bounds.right - mSocketInset, b = bounds.bottom - mSocketInset;
        mFaceRect.set(l, t, r, b);
        chamfer(mFace, l, t, r, b, mCut);
        float ring = mWithSocket ? -Math.min(2 * mDensity, mSocketInset - mDensity) : 3 * mDensity;
        chamfer(mFocusRing, l + ring, t + ring, r - ring, b - ring, mCut - ring * 0.4f);
        mSocketPaint.setShader(new LinearGradient(0, bounds.top, 0, bounds.bottom,
                mSocketTop, mSocketFoot, Shader.TileMode.CLAMP));
        mFaceUp = new LinearGradient(0, t, 0, b, new int[]{mGold200, mGold400, mGold500, mGold600},
                new float[]{0f, 0.38f, 0.62f, 1f}, Shader.TileMode.CLAMP);
        mFaceDown = new LinearGradient(0, t, 0, b, new int[]{mGold400, mGold500, mGold600, mGold600},
                new float[]{0f, 0.35f, 0.8f, 1f}, Shader.TileMode.CLAMP);
        float band = (r - l) / 3f;
        mSheenPaint.setShader(new LinearGradient(0, 0, band, 0,
                new int[]{0x00FFFFFF, 0x8CFFFFFF, 0x00FFFFFF}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        trim(l, t, r, b);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        if (mWithSocket) {
            mSocketPaint.setAlpha(mAlpha);
            canvas.drawPath(mSocket, mSocketPaint);
        }
        if (!mEnabled) {
            mFacePaint.setShader(null);
            mFacePaint.setColor(mDisabled);
            mFacePaint.setAlpha(mAlpha);
            canvas.drawPath(mFace, mFacePaint);
            drawMarks(canvas, mOnEdge);
            return;
        }
        mFacePaint.setColor(0xFFFFFFFF);
        mFacePaint.setShader(mPressed ? mFaceDown : mFaceUp);
        mFacePaint.setAlpha(mAlpha);
        canvas.drawPath(mFace, mFacePaint);

        int save = canvas.save();
        canvas.clipPath(mFace);
        // Inner bevel: a light top edge and an ember foot (the desktop's inset shadows).
        // An event's bunting hangs there instead: a straight line through its cord reads as a mistake.
        if (mSkin != SeasonSkin.EVENT) {
            mEdgePaint.setColor(mPressed ? 0x40FFFFFF : 0x8CFFFFFF);
            mEdgePaint.setAlpha(Math.round(mEdgePaint.getAlpha() * (mAlpha / 255f)));
            canvas.drawRect(mFaceRect.left, mFaceRect.top, mFaceRect.right, mFaceRect.top + mDensity, mEdgePaint);
        }
        mEdgePaint.setColor(mInk);
        mEdgePaint.setAlpha(Math.round(0x59 * (mAlpha / 255f)));
        canvas.drawRect(mFaceRect.left, mFaceRect.bottom - 2 * mDensity, mFaceRect.right, mFaceRect.bottom, mEdgePaint);
        drawMarks(canvas, mEngraved);
        if (mSheen >= 0f) {
            float width = mFaceRect.width();
            float band = width / 3f;
            float x = mFaceRect.left - band * 1.4f + (width + band * 2.8f) * mSheen;
            mSheenMatrix.reset();
            mSheenMatrix.setTranslate(x, 0);
            mSheenMatrix.postSkew(-0.32f, 0f, x, mFaceRect.centerY());
            Shader sheen = mSheenPaint.getShader();
            sheen.setLocalMatrix(mSheenMatrix);
            // Before Android 8 the paint keeps the shader as it was when set: set it again.
            mSheenPaint.setShader(sheen);
            mSheenPaint.setAlpha(mAlpha);
            canvas.drawRect(mFaceRect, mSheenPaint);
        }
        canvas.restoreToCount(save);

        if (mFocused) canvas.drawPath(mFocusRing, mFocusPaint);
        drawMarks(canvas, mOnEdge);
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(@NonNull int[] state) {
        boolean pressed = false, enabled = false, focused = false;
        for (int s : state) {
            if (s == android.R.attr.state_pressed) pressed = true;
            else if (s == android.R.attr.state_enabled) enabled = true;
            else if (s == android.R.attr.state_focused) focused = true;
        }
        boolean changed = pressed != mPressed || enabled != mEnabled || focused != mFocused;
        mPressed = pressed;
        mEnabled = enabled;
        mFocused = focused;
        if (changed) invalidateSelf();
        return changed;
    }

    @Override
    public boolean getPadding(@NonNull Rect padding) {
        padding.set(mPadding);
        return true;
    }

    @Override
    public void setAlpha(int alpha) {
        mAlpha = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        mFacePaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
