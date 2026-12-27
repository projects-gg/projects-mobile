package gg.projects.mobile.cloud.items;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

import androidx.annotation.MainThread;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * A server's own art while an inventory shows it: the document ({@link ArtDoc}) and the pictures it needs right now. A
 * picture is asked for when it is first drawn and comes in the background ({@link ServerArts}); one that does not come
 * leaves the game's own picture. Main thread.
 */
public final class ServerArt {
    interface Loader {
        /** Reads or downloads {@code file} and hands its picture on (main thread); null when it cannot be had. */
        void load(ArtDoc.FileRef file, boolean sheet, Loaded loaded);
    }

    interface Loaded {
        /** {@code seen}: a menu picture's {@link #seen(int[], int, int)}; null for an item sheet. */
        void loaded(@Nullable Bitmap picture, @Nullable double[] seen);
    }

    /** All pictures of one window together; more than this a phone does not hold for a menu. */
    private static final int MAX_BYTES = 48 << 20;

    public final ArtDoc doc;
    private final Loader mLoader;
    private final Map<String, Bitmap> mPictures = new HashMap<>();
    /** What is seen of each menu picture that came (shares of its size); kept when the pictures go, it is a few numbers. */
    private final Map<String, double[]> mSeen = new HashMap<>();
    private final Set<String> mComing = new HashSet<>();
    private final Set<String> mMissing = new HashSet<>();
    private final Paint mPixels = new Paint();
    private int mBytes;
    @Nullable
    private Runnable mChanged;

    ServerArt(ArtDoc doc, Loader loader) {
        this.doc = doc;
        mLoader = loader;
        mPixels.setFilterBitmap(false);
        mPixels.setAntiAlias(false);
        mPixels.setDither(false);
    }

    /** What to do when a picture came (the view draws again); null when nobody looks any more. */
    @MainThread
    public void setListener(@Nullable Runnable changed) {
        mChanged = changed;
    }

    /** Nobody looks: the pictures go (their files stay on the phone), and what did not come is tried again next time. */
    @MainThread
    public void release() {
        mChanged = null;
        mPictures.clear();
        mMissing.clear();
        mBytes = 0;
    }

    /** A new window: only its own pictures ({@code files}' hashes) and the item sheets stay in memory. */
    @MainThread
    public void keepGlyphs(Set<String> files) {
        Iterator<Map.Entry<String, Bitmap>> all = mPictures.entrySet().iterator();
        while (all.hasNext()) {
            Map.Entry<String, Bitmap> one = all.next();
            if (doc.isSheet(one.getKey()) || files.contains(one.getKey())) continue;
            mBytes -= one.getValue().getByteCount();
            all.remove();
        }
    }

    @Nullable
    private Bitmap picture(final ArtDoc.FileRef file, boolean sheet) {
        Bitmap there = mPictures.get(file.sha256);
        if (there != null) return there;
        if (mMissing.contains(file.sha256) || !mComing.add(file.sha256)) return null;
        mLoader.load(file, sheet, (picture, seen) -> {
            mComing.remove(file.sha256);
            if (mChanged == null) return;
            if (picture == null || mBytes + picture.getByteCount() > MAX_BYTES) {
                mMissing.add(file.sha256);
            } else {
                mPictures.put(file.sha256, picture);
                mBytes += picture.getByteCount();
                if (seen != null) mSeen.put(file.sha256, seen);
            }
            mChanged.run();
        });
        return null;
    }

    /**
     * Draws the server's own picture of an item into the {@code size}-pixel square at (x, y). False when it has none: the
     * game's picture goes there. While the picture comes nothing is drawn, so the plain item never flashes first.
     */
    @MainThread
    public boolean drawItem(Canvas canvas, ItemArt game, String id, @Nullable Integer cmd, @Nullable String model, boolean enchanted,
                            int x, int y, int size) {
        ArtDoc.Cell cell = doc.cell(id, cmd, model, size);
        if (cell == null) return false;
        Bitmap sheet = picture(cell.atlas.file, true);
        if (sheet == null) return !mMissing.contains(cell.atlas.file.sha256);
        int side = cell.atlas.size;
        if (cell.x + side > sheet.getWidth() || cell.y + side > sheet.getHeight()) return false;
        game.drawCut(canvas, sheet, cell.atlas.file.sha256, new Rect(cell.x, cell.y, cell.x + side, cell.y + side), id, enchanted, x, y, size);
        return true;
    }

    /** An item sheet that was needed did not come: those items show the game's own pictures. */
    @MainThread
    public boolean itemsMissing() {
        for (String file : mMissing) if (doc.isSheet(file)) return true;
        return false;
    }

    /** What is seen of a menu picture, as [left, top, right, bottom] in GUI pixels; null until it came. */
    @MainThread
    @Nullable
    public double[] seen(ArtDoc.Glyph glyph) {
        double[] part = glyph.file == null ? null : mSeen.get(glyph.file.sha256);
        return part == null ? null : new double[]{part[0] * glyph.width, part[1] * glyph.height, part[2] * glyph.width, part[3] * glyph.height};
    }

    /** The part of a picture that is not see-through, as [left, top, right, bottom] shares of its size; null when nothing is. */
    @Nullable
    static double[] seen(int[] argb, int width, int height) {
        int left = width;
        int top = -1;
        int right = -1;
        int bottom = -1;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (argb[y * width + x] >>> 24 == 0) continue;
                if (top < 0) top = y;
                bottom = y;
                if (x < left) left = x;
                if (x > right) right = x;
            }
        }
        if (top < 0) return null;
        return new double[]{(double) left / width, (double) top / height, (right + 1.0) / width, (bottom + 1.0) / height};
    }

    /** Draws a menu picture into {@code to} (nothing while it comes, or when it cannot be had). */
    @MainThread
    public void drawGlyph(Canvas canvas, ArtDoc.Glyph glyph, Rect to) {
        if (glyph.file == null) return;
        Bitmap picture = picture(glyph.file, false);
        if (picture != null) canvas.drawBitmap(picture, null, to, mPixels);
    }
}
