package com.dhruvathaide.exifly.ui;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;
import android.widget.ImageView;

import androidx.annotation.RequiresApi;
import androidx.exifinterface.media.ExifInterface;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Loads small previews off the main thread and keeps recent ones in memory. */
public final class ThumbnailLoader {

    private static final String LOG_TAG = "Exifly";
    private static final int THREADS = 2;
    private static final int CACHE_SHARE = 8;
    /** Keeps panoramas and long screenshots below the size Android can draw. */
    private static final int MAX_SIDE = 4096;

    private final ContentResolver resolver;
    private final Handler mainThread = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newFixedThreadPool(THREADS);
    private final LruCache<Request, Bitmap> cache =
            new LruCache<>((int) (Runtime.getRuntime().maxMemory() / 1024 / CACHE_SHARE)) {
                @Override
                protected int sizeOf(Request request, Bitmap bitmap) {
                    return Math.max(1, bitmap.getByteCount() / 1024);
                }
            };

    private record Request(Uri uri, int size) {}

    public ThumbnailLoader(ContentResolver resolver) {
        this.resolver = resolver;
    }

    /** Shows {@code uri} in {@code view}, decoded so that its shorter side is about {@code size} pixels. */
    public void load(ImageView view, Uri uri, int size) {
        Request request = new Request(uri, size);
        if (request.equals(view.getTag()) && view.getDrawable() != null) return;
        view.setTag(request);
        Bitmap cached = cache.get(request);
        view.setImageBitmap(cached);
        if (cached != null) return;

        executor.execute(() -> {
            // The row may have been recycled for another photo while this request waited.
            if (!request.equals(view.getTag())) return;
            Bitmap bitmap = decodeOrNull(request);
            if (bitmap == null) return;
            cache.put(request, bitmap);
            mainThread.post(() -> {
                if (!request.equals(view.getTag())) return;
                view.setImageBitmap(bitmap);
                view.setAlpha(0f);
                view.animate().alpha(1f).setDuration(180);
            });
        });
    }

    public void close() {
        executor.shutdownNow();
    }

    /** A missing preview is not an error, since the row still shows why a photo cannot be read. */
    private Bitmap decodeOrNull(Request request) {
        try {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? decode(request)
                    : decodeLegacy(request);
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            Log.w(LOG_TAG, "No preview: " + e.getClass().getSimpleName());
            return null;
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private Bitmap decode(Request request) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, request.uri),
                (decoder, info, source) -> {
                    int width = info.getSize().getWidth();
                    int height = info.getSize().getHeight();
                    float scale = Math.min(1f, Math.min(
                            (float) request.size / Math.min(width, height), (float) MAX_SIDE / Math.max(width, height)));
                    decoder.setTargetSize(Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
                });
    }

    private Bitmap decodeLegacy(Request request) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream in = resolver.openInputStream(request.uri)) {
            BitmapFactory.decodeStream(in, null, options);
        }
        options.inJustDecodeBounds = false;
        int longerSide = Math.max(options.outWidth, options.outHeight);
        options.inSampleSize = Math.max(1, Math.max(
                Math.min(options.outWidth, options.outHeight) / request.size, 2 * longerSide / MAX_SIDE));
        Bitmap bitmap;
        try (InputStream in = resolver.openInputStream(request.uri)) {
            bitmap = BitmapFactory.decodeStream(in, null, options);
        }
        if (bitmap == null) throw new IOException("Unsupported image");

        int rotation;
        try (InputStream in = resolver.openInputStream(request.uri)) {
            if (in == null) throw new IOException("Empty image");
            rotation = new ExifInterface(in).getRotationDegrees();
        }
        if (rotation == 0) return bitmap;
        Matrix matrix = new Matrix();
        matrix.postRotate(rotation);
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
    }
}
