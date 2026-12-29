package com.dhruvathaide.exifly.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;

import androidx.exifinterface.media.ExifInterface;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Runs the whole pipeline on a device, from a tagged photo to a clean one in the real gallery. */
@RunWith(AndroidJUnit4.class)
public class PhotoProcessorTest {

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final List<Uri> saved = new ArrayList<>();
    private final List<File> copies = new ArrayList<>();

    @Before
    public void allowSaving() throws IOException {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.P) return;
        for (String permission : new String[] {
                Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}) {
            ParcelFileDescriptor result = InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .executeShellCommand("pm grant " + context.getPackageName() + " " + permission);
            try (InputStream done = new ParcelFileDescriptor.AutoCloseInputStream(result)) {
                while (done.read() != -1) continue;
            }
        }
    }

    @After
    public void removeFiles() {
        for (Uri uri : saved) context.getContentResolver().delete(uri, null, null);
        for (File copy : copies) copy.delete();
    }

    @Test
    public void inspect_taggedPhoto_readsPrivateDetails() throws IOException {
        for (String name : new String[] {"baseline.jpg", "tagged.png", "tagged.webp"}) {
            PhotoReport report = PhotoProcessor.inspect(context, photo(name));
            assertTrue(name, report.hasLocation());
            assertEquals(name, 51.5007, report.location().latitude(), 0.0001);
            assertEquals(name, -0.1246, report.location().longitude(), 0.0001);
            assertEquals(name, "SecretMaker SecretPhone 9", report.camera());
            assertEquals(name, "2024:05:18 09:41:07", report.takenAt());
            assertFalse(name, report.isClean());
        }
    }

    @Test
    public void inspect_heicTheLibraryCannotParse_isNotCalledClean() throws IOException {
        byte[] header = {0, 0, 0, 24, 'f', 't', 'y', 'p', 'm', 'i', 'f', '1', 0, 0, 0, 0,
                'm', 'i', 'f', '1', 'h', 'e', 'i', 'x', 0, 0, 0, 8, 'm', 'd', 'a', 't'};
        Uri photo = photo("unparsed.heic", header);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            assertThrows(ImageException.class, () -> PhotoProcessor.inspect(context, photo));
        } else {
            assertFalse(PhotoProcessor.inspect(context, photo).isClean());
        }
    }

    @Test
    public void inspect_hugeDeclaredBlock_failsWithoutCrashing() throws IOException {
        byte[] png = ByteBuffer.allocate(41)
                .putLong(0x89504E470D0A1A0AL)
                .putInt(13).put("IHDR".getBytes(StandardCharsets.US_ASCII)).put(new byte[17])
                .putInt(0x7FFFFFF0).put("eXIf".getBytes(StandardCharsets.US_ASCII))
                .array();
        Uri photo = photo("huge.png", png);
        assertThrows(ImageException.class, () -> PhotoProcessor.inspect(context, photo));
    }

    @Test
    public void clean_taggedPhoto_savesAnIdenticalPictureWithoutMetadata() throws IOException {
        for (String name : new String[] {"baseline.jpg", "progressive.jpg", "tagged.png", "tagged.webp"}) {
            Uri source = photo(name);
            PhotoProcessor.CleanedPhoto cleaned = PhotoProcessor.clean(context, source, "exifly_test");
            saved.add(cleaned.uri());

            PhotoReport report = PhotoProcessor.inspect(context, cleaned.uri());
            assertTrue(name, report.isClean());
            assertEquals(name, cleaned.format().mimeType, context.getContentResolver().getType(cleaned.uri()));
            assertTrue(name, decode(source).sameAs(decode(cleaned.uri())));
            try (InputStream in = context.getContentResolver().openInputStream(cleaned.uri())) {
                assertNotNull(in);
                assertEquals(name, 90, new ExifInterface(in).getRotationDegrees());
            }
        }
    }

    @Test
    public void clean_everyOrientation_isKept() throws IOException {
        for (int orientation = 1; orientation <= 8; orientation++) {
            Uri source = photo("baseline.jpg");
            ExifInterface tagged = new ExifInterface(new File(source.getPath()));
            tagged.setAttribute(ExifInterface.TAG_ORIENTATION, String.valueOf(orientation));
            tagged.saveAttributes();

            Uri cleaned = PhotoProcessor.clean(context, source, "exifly_test").uri();
            saved.add(cleaned);
            try (InputStream in = context.getContentResolver().openInputStream(cleaned)) {
                assertNotNull(in);
                int kept = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0);
                // A photo that is already upright needs no flag.
                assertEquals(orientation, Math.max(kept, ExifInterface.ORIENTATION_NORMAL));
            }
        }
    }

    @Test
    public void clean_finishedOrFailed_leavesNoPrivateCopies() throws IOException {
        saved.add(PhotoProcessor.clean(context, photo("baseline.jpg"), "exifly_test").uri());
        assertThrows(ImageException.class, () -> PhotoProcessor.clean(
                context, Uri.parse("content://missing.provider/photo"), "exifly_test"));
        assertEquals(0, new File(context.getCacheDir(), "work").list().length);
    }

    private Uri photo(String asset) throws IOException {
        File copy = new File(context.getCacheDir(), asset);
        copies.add(copy);
        Context tests = InstrumentationRegistry.getInstrumentation().getContext();
        try (InputStream in = tests.getAssets().open(asset); OutputStream out = new FileOutputStream(copy)) {
            byte[] buffer = new byte[8192];
            for (int count = in.read(buffer); count != -1; count = in.read(buffer)) out.write(buffer, 0, count);
        }
        return Uri.fromFile(copy);
    }

    private Uri photo(String name, byte[] content) throws IOException {
        File file = new File(context.getCacheDir(), name);
        copies.add(file);
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(content);
        }
        return Uri.fromFile(file);
    }

    private Bitmap decode(Uri uri) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(in);
        }
    }
}
