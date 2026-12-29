package com.dhruvathaide.exifly.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Random;
import java.util.Set;

/** Runs real tagged files through the stripper. Every private value in them contains "Secret". */
public class MetadataStripperTest {

    private static final String[] FILES = {"baseline.jpg", "progressive.jpg", "tagged.png", "tagged.webp"};
    private static final int ROTATED = 6;

    @Test
    public void strip_taggedFiles_removesEveryPrivateValue() throws IOException {
        for (String name : FILES) {
            byte[] source = load(name);
            assertTrue(name, text(source).contains("Secret"));
            assertFalse(name, text(strip(source)).contains("Secret"));
        }
    }

    @Test
    public void strip_cleanedFiles_findsNothingLeftAndChangesNothing() throws IOException {
        for (String name : FILES) {
            byte[] cleaned = strip(load(name));
            assertEquals(name, Set.of(), MetadataStripper.scan(ByteBuffer.wrap(cleaned)));
            assertArrayEquals(name, cleaned, strip(cleaned));
        }
    }

    @Test
    public void strip_taggedFiles_keepsRotationAndColourProfile() throws IOException {
        for (String name : FILES) {
            byte[] cleaned = strip(load(name));
            assertTrue(name, text(cleaned).contains(text(Orientation.block(ROTATED))));
            String profile = name.endsWith("jpg") ? "ICC_PROFILE" : name.endsWith("png") ? "iCCP" : "ICCP";
            assertTrue(name, text(cleaned).contains(profile));
        }
    }

    @Test
    public void scan_taggedFiles_reportsWhatIsInside() throws IOException {
        assertEquals(EnumSet.complementOf(EnumSet.of(MetadataKind.UNREADABLE)),
                MetadataStripper.scan(ByteBuffer.wrap(load("baseline.jpg"))));
        assertEquals(
                EnumSet.of(MetadataKind.EXIF, MetadataKind.XMP, MetadataKind.COMMENT, MetadataKind.TRAILING_DATA),
                MetadataStripper.scan(ByteBuffer.wrap(load("tagged.png"))));
        assertEquals(
                EnumSet.of(MetadataKind.EXIF, MetadataKind.XMP, MetadataKind.TRAILING_DATA),
                MetadataStripper.scan(ByteBuffer.wrap(load("tagged.webp"))));
    }

    @Test
    public void strip_unknownFormat_isRejected() {
        byte[] gif = "GIF89a............".getBytes(StandardCharsets.ISO_8859_1);
        ImageException error = assertThrows(ImageException.class, () -> strip(gif));
        assertEquals(ImageException.Reason.UNSUPPORTED, error.reason);
    }

    /** Damaged input must either clean fully or fail with an IOException, never crash or leak. */
    @Test
    public void strip_damagedFiles_failsSafely() throws IOException {
        Random random = new Random(7);
        for (String name : FILES) {
            byte[] source = load(name);
            for (int round = 0; round < 3000; round++) {
                byte[] damaged = Arrays.copyOf(source, 1 + random.nextInt(source.length));
                for (int i = 0; i < 4; i++) damaged[random.nextInt(damaged.length)] = (byte) random.nextInt(256);
                try {
                    byte[] cleaned = strip(damaged);
                    assertEquals(name, Set.of(), MetadataStripper.scan(ByteBuffer.wrap(cleaned)));
                } catch (IOException expected) {
                    assertTrue(expected instanceof ImageException);
                }
            }
        }
    }

    private static byte[] strip(byte[] source) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        MetadataStripper.strip(ByteBuffer.wrap(source), out);
        return out.toByteArray();
    }

    private static byte[] load(String name) throws IOException {
        try (InputStream in = MetadataStripperTest.class.getResourceAsStream("/" + name)) {
            return in.readAllBytes();
        }
    }

    private static String text(byte[] data) {
        return new String(data, StandardCharsets.ISO_8859_1);
    }
}
