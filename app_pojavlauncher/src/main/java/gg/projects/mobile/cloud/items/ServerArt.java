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
        void loaded(@Nullable Bitmap picture);
    }

    /** All pictures of one window together; more than this a phone does not hold for a menu. */
    private static final int MAX_BYTES = 48 << 20;

    public final ArtDoc doc;
    private final Loader mLoader;
    private final Map<String, Bitmap> mPictures = new HashMap<>();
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
        mLoader.load(file, sheet, picture -> {
            mComing.remove(file.sha256);
            if (mChanged == null) return;
            if (picture == null || mBytes + picture.getByteCount() > MAX_BYTES) {
                mMissing.add(file.sha256);
            } else {
                mPictures.put(file.sha256, picture);
                mBytes += picture.getByteCount();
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

    /** Draws a menu picture into {@code to} (nothing while it comes, or when it cannot be had). */
    @MainThread
    public void drawGlyph(Canvas canvas, ArtDoc.Glyph glyph, Rect to) {
        if (glyph.file == null) return;
        Bitmap picture = picture(glyph.file, false);
        if (picture != null) canvas.drawBitmap(picture, null, to, mPixels);
    }
}
