package com.dhruvathaide.exifly.core;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;

import androidx.annotation.RequiresApi;

import com.dhruvathaide.exifly.core.ImageException.Reason;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

/**
 * Inspects and cleans photos. Work happens on private copies in the cache folder, and a photo only
 * reaches the gallery after a second scan of the finished file finds no metadata.
 */
public final class PhotoProcessor {

    /** Large enough for any phone photo, small enough to stop a hostile app filling the storage. */
    private static final long MAX_BYTES = 256L * 1024 * 1024;
    private static final int COPY_BUFFER = 64 * 1024;
    private static final int JPEG_QUALITY = 95;
    private static final String WORK_FOLDER = "work";
    private static final long STARTED_MILLIS = System.currentTimeMillis();

    private PhotoProcessor() {}

    public record CleanedPhoto(Uri uri, ImageFormat format) {}

    public static PhotoReport inspect(Context context, Uri source) throws IOException {
        File copy = createWorkFile(context);
        try {
            importPhoto(context, source, copy);
            return MetadataReader.read(copy, map(copy));
        } catch (OutOfMemoryError e) {
            throw tooLarge(e);
        } finally {
            copy.delete();
        }
    }

    public static CleanedPhoto clean(Context context, Uri source, String baseName) throws IOException {
        File original = createWorkFile(context);
        File converted = createWorkFile(context);
        File cleaned = createWorkFile(context);
        try {
            importPhoto(context, source, original);
            boolean convert = ImageFormat.detect(map(original)) == ImageFormat.HEIF;
            if (convert) convertToJpeg(original, converted);

            ByteBuffer data = map(convert ? converted : original);
            ImageFormat format = ImageFormat.detect(data);
            try (OutputStream out = new BufferedOutputStream(new FileOutputStream(cleaned), COPY_BUFFER)) {
                MetadataStripper.strip(data, out);
            }
            verify(cleaned);
            return new CleanedPhoto(GalleryStore.save(context, cleaned, baseName, format), format);
        } catch (OutOfMemoryError e) {
            throw tooLarge(e);
        } finally {
            original.delete();
            converted.delete();
            cleaned.delete();
        }
    }

    /**
     * Removes copies left behind if Android stopped the app in the middle of a job. Newer files are
     * kept, because another Exifly window may be working on them.
     */
    public static void clearWorkFiles(Context context) {
        File[] leftovers = workFolder(context).listFiles();
        if (leftovers == null) return;
        for (File file : leftovers) {
            // Some file systems only store full seconds.
            if (file.lastModified() < STARTED_MILLIS - 1000) file.delete();
        }
    }

    private static void verify(File cleaned) throws IOException {
        PhotoReport report = MetadataReader.read(cleaned, map(cleaned));
        if (!report.isClean()) {
            throw new ImageException(Reason.NOT_CLEAN, "Metadata remained after cleaning: " + report.kinds());
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(cleaned.getPath(), bounds);
        if (bounds.outWidth <= 0) throw new ImageException(Reason.DAMAGED, "The cleaned photo cannot be opened");
    }

    private static void importPhoto(Context context, Uri source, File target) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(source);
             OutputStream out = new FileOutputStream(target)) {
            if (in == null) throw new ImageException(Reason.UNREADABLE, "The photo has no content");
            byte[] buffer = new byte[COPY_BUFFER];
            long total = 0;
            for (int count = in.read(buffer); count != -1; count = in.read(buffer)) {
                total += count;
                if (total > MAX_BYTES) throw new ImageException(Reason.TOO_LARGE, "The photo exceeds 256 MB");
                out.write(buffer, 0, count);
            }
        } catch (ImageException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // Other apps serve these files and can fail with any unchecked exception.
            boolean storageFull = target.getUsableSpace() < COPY_BUFFER;
            throw new ImageException(storageFull ? Reason.NOT_SAVED : Reason.UNREADABLE, "The photo could not be read", e);
        }
    }

    private static void convertToJpeg(File source, File target) throws IOException {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            throw new ImageException(Reason.UNSUPPORTED, "HEIC needs Android 9 or newer");
        }
        Bitmap bitmap = decode(source);
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(target), COPY_BUFFER)) {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) {
                throw new ImageException(Reason.DAMAGED, "The photo could not be converted to JPEG");
            }
        } finally {
            bitmap.recycle();
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private static Bitmap decode(File source) throws IOException {
        try {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(source),
                    (decoder, info, src) -> decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE));
        } catch (ImageDecoder.DecodeException e) {
            throw new ImageException(Reason.UNSUPPORTED, "This phone cannot decode the photo", e);
        }
    }

    /** A damaged or hostile file can claim any size, so this is a normal outcome and not a crash. */
    private static ImageException tooLarge(OutOfMemoryError cause) {
        return new ImageException(Reason.TOO_LARGE, "Not enough memory for the photo", cause);
    }

    private static ByteBuffer map(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file); FileChannel channel = in.getChannel()) {
            return channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size());
        }
    }

    private static File createWorkFile(Context context) throws IOException {
        File folder = workFolder(context);
        if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) {
            throw new IOException("Could not create " + folder);
        }
        return File.createTempFile("photo", null, folder);
    }

    private static File workFolder(Context context) {
        return new File(context.getCacheDir(), WORK_FOLDER);
    }
}
