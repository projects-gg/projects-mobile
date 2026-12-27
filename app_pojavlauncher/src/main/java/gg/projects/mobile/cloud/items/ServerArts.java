package gg.projects.mobile.cloud.items;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.MainThread;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.google.gson.JsonObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import gg.projects.mobile.ProjectsContent;
import gg.projects.mobile.content.ContentException;
import gg.projects.mobile.content.Hashes;
import gg.projects.mobile.content.RootIndex;
import gg.projects.mobile.content.Snapshot;
import gg.projects.mobile.launch.ConnectTarget;
import gg.projects.mobile.social.Json;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Which server's own art an account's inventory draws with, and its files (PHONE-059; docs/content-format.md "Item art",
 * services/cloud-afk README "Pack art"), as the site's {@code pickArtSource}: the signed Projects document on its hosts;
 * else, once that is known, the pack art set the account's machine named; else none. Everything is checked by size and
 * SHA-256 before it is read, kept in the app's cache, and asked for only while an inventory is open. Whatever goes wrong
 * (no connection, a damaged file, a picture too big for a phone) leaves the game's own pictures.
 */
public final class ServerArts {
    private static final String TAG = "ProjectsServerArt";
    private static final long MAX_DOC_BYTES = 2L << 20;
    private static final long MAX_FILE_BYTES = 8L << 20;
    /** A sheet of items and a menu picture as pixels: 8192 cells of 32, and four times the format's largest picture. */
    private static final long MAX_SHEET_PIXELS = 8L << 20;
    private static final long MAX_GLYPH_PIXELS = 4L << 20;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService DOCS = Executors.newSingleThreadExecutor();
    private static final ExecutorService PICTURES = Executors.newFixedThreadPool(2);

    public interface Ready {
        /** {@code failed}: this server has art, but its document did not come (with no art at all it is false). */
        @MainThread
        void ready(@Nullable ServerArt art, boolean failed);
    }

    private final Context mApp;
    private final OkHttpClient mHttp;
    /** {@code …/api/v1/}. */
    private final String mApi;
    private final ArtFiles mFiles;
    /** The documents read last (a phone holds two servers' at most). Only on {@link #DOCS}. */
    private final Map<String, ArtDoc> mDocs = new LinkedHashMap<String, ArtDoc>(4, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, ArtDoc> eldest) {
            return size() > 2;
        }
    };

    /** The content names a signed document and it did not come at the last look. Only on {@link #DOCS}. */
    private boolean mSignedLost;

    public ServerArts(Context app, OkHttpClient http, String api) {
        mApp = app;
        mHttp = http;
        mApi = api;
        mFiles = new ArtFiles(new File(app.getCacheDir(), "server-art"));
    }

    /** The art for an account on {@code host} whose machine named {@code set} (null: none); {@code ready} gets it, or null and why. */
    @MainThread
    public void art(final String host, @Nullable final String set, final Ready ready) {
        DOCS.execute(() -> {
            ServerArt art = null;
            try {
                art = pick(host, set);
            } catch (RuntimeException | OutOfMemoryError e) {
                Log.w(TAG, "server art not read: " + e.getClass().getSimpleName());
            }
            final ServerArt found = art;
            // The account's machine names a set only for a server that has one; the signed document is about Projects' own.
            ConnectTarget server = ConnectTarget.server(host);
            final boolean failed = found == null && (ArtDoc.isSet(set) || mSignedLost && server != null && server.projects);
            MAIN.post(() -> ready.ready(found, failed));
        });
    }

    @WorkerThread
    @Nullable
    private ServerArt pick(String host, @Nullable final String set) {
        final Snapshot content = ProjectsContent.latestBlocking(mApp);
        ArtDoc signed = signed(content);
        if (signed != null && signed.appliesTo(host)) {
            return new ServerArt(signed, (file, sheet, loaded) -> load(file, sheet, loaded, () ->
                    ProjectsContent.repository(mApp).verifiedFile(content, file.path, file.sha256, file.size)));
        }
        ArtDoc pack = ArtDoc.isSet(set) ? pack(set) : null;
        if (pack == null) return null;
        return new ServerArt(pack, (file, sheet, loaded) -> load(file, sheet, loaded, () ->
                ArtDoc.isPackFile(file.path) ? fetch(mApi + "pack-art/" + set + "/" + file.path, file.size) : null));
    }

    @Nullable
    private ArtDoc signed(Snapshot content) {
        RootIndex.DocRef ref = content.index == null ? null : content.index.itemArt();
        mSignedLost = false;
        if (ref == null) return null;
        String sha256 = ref.sha256();
        ArtDoc known = mDocs.get(sha256);
        if (known != null) return known;
        mSignedLost = true;
        String name = sha256 + ".json";
        byte[] bytes = mFiles.read(name, sha256, ref.size);
        if (bytes == null) {
            try {
                bytes = ProjectsContent.repository(mApp).verifiedFile(content, ref.path, sha256, ref.size);
            } catch (ContentException e) {
                Log.i(TAG, "the Projects item art did not come: " + e.getMessage());
                return null;
            }
            mFiles.keep(name, bytes);
        }
        ArtDoc doc = remember(sha256, ArtDoc.signed(parse(bytes)));
        mSignedLost = doc == null;
        return doc;
    }

    @Nullable
    private ArtDoc pack(String set) {
        ArtDoc known = mDocs.get(set);
        if (known != null) return known;
        // The service checked the set's name against what is in it; a kept copy says its set itself.
        String name = "pack-" + set + ".json";
        byte[] bytes = mFiles.read(name, null, MAX_DOC_BYTES);
        ArtDoc doc = bytes == null ? null : ArtDoc.pack(parse(bytes), set);
        if (doc == null) {
            bytes = fetch(mApi + "pack-art/" + set + "/doc.json", MAX_DOC_BYTES);
            doc = bytes == null ? null : ArtDoc.pack(parse(bytes), set);
            if (doc != null) mFiles.keep(name, bytes);
        }
        return remember(set, doc);
    }

    @Nullable
    private ArtDoc remember(String key, @Nullable ArtDoc doc) {
        if (doc != null) mDocs.put(key, doc);
        return doc;
    }

    @Nullable
    private static JsonObject parse(byte[] bytes) {
        return Json.parseObject(new String(bytes, StandardCharsets.UTF_8));
    }

    // ---- pictures ----

    private interface Source {
        @Nullable
        byte[] bytes() throws ContentException;
    }

    private void load(final ArtDoc.FileRef file, final boolean sheet, final ServerArt.Loaded loaded, final Source source) {
        PICTURES.execute(() -> {
            Bitmap picture = null;
            double[] seen = null;
            try {
                picture = decode(bytes(file, source), sheet ? MAX_SHEET_PIXELS : MAX_GLYPH_PIXELS);
                if (picture != null && !sheet) {
                    int[] argb = new int[picture.getWidth() * picture.getHeight()];
                    picture.getPixels(argb, 0, picture.getWidth(), 0, 0, picture.getWidth(), picture.getHeight());
                    seen = ServerArt.seen(argb, picture.getWidth(), picture.getHeight());
                }
            } catch (ContentException e) {
                Log.i(TAG, "a picture did not come: " + e.getMessage());
            } catch (RuntimeException | OutOfMemoryError e) {
                Log.w(TAG, "a picture was not read: " + e.getClass().getSimpleName());
            }
            final Bitmap done = picture;
            final double[] part = seen;
            MAIN.post(() -> loaded.loaded(done, part));
        });
    }

    @Nullable
    private byte[] bytes(ArtDoc.FileRef file, Source source) throws ContentException {
        if (file.size > MAX_FILE_BYTES) return null;
        String name = file.sha256 + ".png";
        byte[] kept = mFiles.read(name, file.sha256, file.size);
        if (kept != null) return kept;
        byte[] bytes = source.bytes();
        if (bytes == null || bytes.length != file.size || !file.sha256.equals(Hashes.sha256Hex(bytes))) return null;
        mFiles.keep(name, bytes);
        return bytes;
    }

    /** The picture, its size checked before its pixels are read (a small file can claim a huge one). */
    @Nullable
    private static Bitmap decode(@Nullable byte[] bytes, long maxPixels) {
        if (bytes == null) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        if (options.outWidth <= 0 || options.outHeight <= 0 || (long) options.outWidth * options.outHeight > maxPixels) return null;
        options.inJustDecodeBounds = false;
        options.inScaled = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    }

    /** One GET; the body (at most {@code limit} bytes), or null for any trouble. */
    @WorkerThread
    @Nullable
    private byte[] fetch(String url, long limit) {
        try (Response response = mHttp.newCall(new Request.Builder().url(url).build()).execute()) {
            ResponseBody body = response.body();
            if (!response.isSuccessful() || body == null || body.contentLength() > limit) {
                Log.i(TAG, "art answered " + response.code());
                return null;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(16 * 1024);
            byte[] buffer = new byte[16 * 1024];
            InputStream in = body.byteStream();
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (out.size() + n > limit) return null;
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } catch (IOException | RuntimeException e) {
            Log.i(TAG, "art did not come: " + e.getClass().getSimpleName());
            return null;
        }
    }
}
