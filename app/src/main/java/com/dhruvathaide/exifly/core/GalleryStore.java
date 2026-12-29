package com.dhruvathaide.exifly.core;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.annotation.RequiresApi;

import com.dhruvathaide.exifly.core.ImageException.Reason;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Saves cleaned photos to the public Pictures/CleanExif folder. */
public final class GalleryStore {

    public static final String FOLDER = Environment.DIRECTORY_PICTURES + "/CleanExif";

    private static final int COPY_BUFFER = 64 * 1024;

    private GalleryStore() {}

    /** Saves {@code photo} under {@code baseName}, picking a free name when that one is taken. */
    public static Uri save(Context context, File photo, String baseName, ImageFormat format) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        try {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? saveScoped(resolver, photo, baseName, format)
                    : saveToSharedStorage(resolver, photo, baseName, format);
        } catch (IOException | IllegalStateException | IllegalArgumentException | SecurityException e) {
            throw new ImageException(Reason.NOT_SAVED, "Could not save the photo to " + FOLDER, e);
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private static Uri saveScoped(ContentResolver resolver, File photo, String baseName, ImageFormat format)
            throws IOException {
        ContentValues values = describe(baseName + "." + format.extension, format);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = insert(resolver, values);
        boolean saved = false;
        try {
            try (OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) throw new IOException("The gallery did not open " + uri);
                copy(photo, out);
            }
            ContentValues visible = new ContentValues();
            visible.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(uri, visible, null, null);
            saved = true;
            return uri;
        } finally {
            if (!saved) resolver.delete(uri, null, null);
        }
    }

    /** Android 9 and older have no scoped folders, so the file is written directly and then indexed. */
    @SuppressWarnings("deprecation")
    private static Uri saveToSharedStorage(ContentResolver resolver, File photo, String baseName, ImageFormat format)
            throws IOException {
        File folder = new File(Environment.getExternalStorageDirectory(), FOLDER);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not create " + folder);
        File target = createFile(folder, baseName, format.extension);
        boolean saved = false;
        try {
            try (OutputStream out = new FileOutputStream(target)) {
                copy(photo, out);
            }
            ContentValues values = describe(target.getName(), format);
            values.put(MediaStore.MediaColumns.DATA, target.getAbsolutePath());
            Uri uri = insert(resolver, values);
            saved = true;
            return uri;
        } finally {
            if (!saved) target.delete();
        }
    }

    private static File createFile(File folder, String baseName, String extension) throws IOException {
        File file = new File(folder, baseName + "." + extension);
        for (int copy = 1; !file.createNewFile(); copy++) {
            file = new File(folder, baseName + " (" + copy + ")." + extension);
        }
        return file;
    }

    private static ContentValues describe(String displayName, ImageFormat format) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, format.mimeType);
        return values;
    }

    private static Uri insert(ContentResolver resolver, ContentValues values) throws IOException {
        Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("The gallery rejected the photo");
        return uri;
    }

    private static void copy(File source, OutputStream out) throws IOException {
        try (InputStream in = new FileInputStream(source)) {
            byte[] buffer = new byte[COPY_BUFFER];
            for (int count = in.read(buffer); count != -1; count = in.read(buffer)) out.write(buffer, 0, count);
        }
    }
}
