package com.dhruvathaide.exifly.core;

import static com.dhruvathaide.exifly.core.ImageFormat.ascii;

import com.dhruvathaide.exifly.core.ImageException.Reason;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.zip.CRC32;

/**
 * Rewrites JPEG, PNG and WebP files without their metadata.
 *
 * <p>Each format keeps an explicit list of the parts needed to draw the picture and drops the rest,
 * so data Exifly has never heard of is removed too. Compressed pixels are copied byte for byte,
 * which means there is no loss of quality. The colour profile and the rotation flag are kept.
 */
public final class MetadataStripper {

    private static final int COPY_BUFFER = 64 * 1024;

    private static final Set<String> PNG_KEEP = Set.of(
            "IHDR", "PLTE", "IDAT", "IEND", "tRNS", "cHRM", "gAMA", "iCCP", "sBIT", "sRGB",
            "cICP", "mDCV", "cLLI", "bKGD", "pHYs", "acTL", "fcTL", "fdAT");

    // ponytail: ANMF frames are copied whole, parse their sub-chunks if hidden data ever turns up there
    private static final Set<String> WEBP_KEEP = Set.of(
            "VP8X", "VP8 ", "VP8L", "ALPH", "ANIM", "ANMF", "ICCP");

    private static final int WEBP_EXIF_FLAG = 0x08;
    private static final int WEBP_XMP_FLAG = 0x04;

    private MetadataStripper() {}

    /**
     * Writes a clean copy of {@code source} to {@code target}.
     *
     * @return what was removed. The set is empty when the source was already clean.
     */
    public static Set<MetadataKind> strip(ByteBuffer source, OutputStream target) throws IOException {
        ByteBuffer data = source.duplicate();
        data.rewind();
        try {
            return switch (ImageFormat.detect(data)) {
                case JPEG -> stripJpeg(data, target);
                case PNG -> stripPng(data, target);
                case WEBP -> stripWebp(data, target);
                case HEIF, UNSUPPORTED ->
                        throw new ImageException(Reason.UNSUPPORTED, "No lossless cleaner for this format");
            };
        } catch (IndexOutOfBoundsException e) {
            throw new ImageException(Reason.DAMAGED, "The file ends in the middle of a block", e);
        }
    }

    /** Lists the metadata in {@code source} without writing anything. */
    public static Set<MetadataKind> scan(ByteBuffer source) throws IOException {
        return strip(source, new DiscardingStream());
    }

    // JPEG

    private static Set<MetadataKind> stripJpeg(ByteBuffer data, OutputStream out) throws IOException {
        Set<MetadataKind> removed = EnumSet.noneOf(MetadataKind.class);
        int limit = data.limit();
        int pos = 2;
        boolean hasPixels = false;
        boolean hasOrientation = false;
        writeMarker(out, 0xD8);

        while (true) {
            if (pos < limit && u8(data, pos) != 0xFF) throw damaged("Expected a JPEG marker at " + pos);
            while (pos < limit && u8(data, pos) == 0xFF) pos++;
            boolean truncated = pos >= limit;
            int marker = truncated ? 0xD9 : u8(data, pos++);

            if (marker == 0xD9) {
                if (!hasPixels) throw damaged("The JPEG has no picture data");
                writeMarker(out, 0xD9);
                if (hasContent(data, pos, limit)) removed.add(MetadataKind.TRAILING_DATA);
                return removed;
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) continue;

            int length = u16(data, pos);
            int start = pos + 2;
            int end = pos + length;
            if (length < 2 || end > limit) throw damaged("Invalid JPEG segment length at " + pos);

            if (marker == 0xE1 && startsWith(data, start, end, "Exif\0\0")) {
                ByteBuffer tiff = slice(data, start + 6, end);
                int orientation = Orientation.read(tiff);
                if (!Orientation.isMinimal(tiff) || hasOrientation) removed.add(MetadataKind.EXIF);
                if (orientation != Orientation.NORMAL && !hasOrientation) {
                    writeSegment(out, 0xE1, concat("Exif\0\0", Orientation.block(orientation)));
                    hasOrientation = true;
                }
            } else if (marker == 0xE0 && startsWith(data, start, end, "JFIF\0") && end - start >= 14) {
                byte[] header = bytes(data, start, start + 14);
                header[12] = 0;
                header[13] = 0;
                writeSegment(out, 0xE0, header);
                if (end - start > 14) removed.add(MetadataKind.EMBEDDED_IMAGE);
            } else if (marker == 0xEE && startsWith(data, start, end, "Adobe") && end - start >= 12) {
                writeSegment(out, 0xEE, bytes(data, start, start + 12));
                if (end - start > 12) removed.add(MetadataKind.OTHER);
            } else if (isJpegStructure(marker)
                    || (marker == 0xE2 && startsWith(data, start, end, "ICC_PROFILE\0"))) {
                writeMarker(out, marker);
                copy(data, pos, end, out);
            } else {
                removed.add(jpegKind(data, marker, start, end));
            }

            pos = end;
            if (marker == 0xDA) {
                hasPixels = true;
                int scanEnd = endOfScan(data, pos);
                copy(data, pos, scanEnd, out);
                pos = scanEnd;
            }
        }
    }

    /** Frame headers, Huffman and quantisation tables, restart intervals and scan headers. */
    private static boolean isJpegStructure(int marker) {
        return (marker >= 0xC0 && marker <= 0xCF && marker != 0xC8) || (marker >= 0xDA && marker <= 0xDF);
    }

    private static MetadataKind jpegKind(ByteBuffer data, int marker, int start, int end) {
        if (marker == 0xFE) return MetadataKind.COMMENT;
        if (marker == 0xED) return MetadataKind.IPTC;
        if (marker == 0xE1 && startsWith(data, start, end, "Exif")) return MetadataKind.EXIF;
        if (marker == 0xE1 && startsWith(data, start, end, "http://ns.adobe.com/")) return MetadataKind.XMP;
        if (marker == 0xE2 && startsWith(data, start, end, "MPF\0")) return MetadataKind.EMBEDDED_IMAGE;
        if (marker == 0xE0 && startsWith(data, start, end, "JFXX\0")) return MetadataKind.EMBEDDED_IMAGE;
        return MetadataKind.OTHER;
    }

    /** Finds the marker that ends the compressed data, skipping stuffed bytes and restart markers. */
    private static int endOfScan(ByteBuffer data, int from) {
        int last = data.limit() - 1;
        for (int i = from; i < last; i++) {
            if (data.get(i) != (byte) 0xFF) continue;
            int next = u8(data, i + 1);
            if (next != 0x00 && next != 0xFF && (next < 0xD0 || next > 0xD7)) return i;
        }
        return data.limit();
    }

    private static void writeMarker(OutputStream out, int marker) throws IOException {
        out.write(0xFF);
        out.write(marker);
    }

    private static void writeSegment(OutputStream out, int marker, byte[] payload) throws IOException {
        writeMarker(out, marker);
        int length = payload.length + 2;
        out.write(length >>> 8);
        out.write(length);
        out.write(payload);
    }

    // PNG

    private static Set<MetadataKind> stripPng(ByteBuffer data, OutputStream out) throws IOException {
        Set<MetadataKind> removed = EnumSet.noneOf(MetadataKind.class);
        boolean hasOrientation = false;
        int pos = 8;
        copy(data, 0, pos, out);

        while (true) {
            int length = data.getInt(pos);
            String type = ascii(data, pos + 4, 4);
            int start = pos + 8;
            if (length < 0 || length > data.limit() - start - 4) {
                throw damaged("Invalid PNG chunk length at " + pos);
            }
            int end = start + length + 4;

            if (PNG_KEEP.contains(type)) {
                copy(data, pos, end, out);
            } else if (type.equals("eXIf")) {
                ByteBuffer tiff = slice(data, start, start + length);
                int orientation = Orientation.read(tiff);
                if (!Orientation.isMinimal(tiff) || hasOrientation) removed.add(MetadataKind.EXIF);
                if (orientation != Orientation.NORMAL && !hasOrientation) {
                    writePngChunk(out, type, Orientation.block(orientation));
                    hasOrientation = true;
                }
            } else {
                removed.add(pngKind(data, type, start, start + length));
            }

            pos = end;
            if (type.equals("IEND")) {
                if (hasContent(data, pos, data.limit())) removed.add(MetadataKind.TRAILING_DATA);
                return removed;
            }
        }
    }

    private static MetadataKind pngKind(ByteBuffer data, String type, int start, int end) {
        return switch (type) {
            case "iTXt" -> startsWith(data, start, end, "XML:com.adobe.xmp")
                    ? MetadataKind.XMP : MetadataKind.COMMENT;
            case "tEXt", "zTXt" -> startsWith(data, start, end, "Raw profile type")
                    ? MetadataKind.EXIF : MetadataKind.COMMENT;
            default -> MetadataKind.OTHER;
        };
    }

    private static void writePngChunk(OutputStream out, String type, byte[] payload) throws IOException {
        byte[] body = concat(type, payload);
        CRC32 crc = new CRC32();
        crc.update(body);
        out.write(ByteBuffer.allocate(4).putInt(payload.length).array());
        out.write(body);
        out.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }

    // WebP

    private record WebpChunk(String type, int start, int length) {
        long paddedSize() {
            return 8L + length + (length & 1);
        }
    }

    /** WebP states its total size and contents up front, so chunks are chosen before any are written. */
    private static Set<MetadataKind> stripWebp(ByteBuffer source, OutputStream out) throws IOException {
        ByteBuffer data = source.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        Set<MetadataKind> removed = EnumSet.noneOf(MetadataKind.class);
        List<WebpChunk> kept = new ArrayList<>();
        int orientation = Orientation.NORMAL;
        boolean extended = false;

        long declaredEnd = 8L + (data.getInt(4) & 0xFFFFFFFFL);
        if (declaredEnd > data.limit() + 1L) throw damaged("The WebP file is incomplete");
        int limit = (int) Math.min(declaredEnd, data.limit());
        int pos = 12;
        while (pos <= limit - 8) {
            String type = ascii(data, pos, 4);
            int length = data.getInt(pos + 4);
            int start = pos + 8;
            if (length < 0 || length > limit - start) throw damaged("Invalid WebP chunk length at " + pos);

            if (WEBP_KEEP.contains(type)) {
                kept.add(new WebpChunk(type, start, length));
                extended |= type.equals("VP8X");
            } else if (type.equals("EXIF")) {
                int prefix = startsWith(data, start, start + length, "Exif\0\0") ? 6 : 0;
                ByteBuffer tiff = slice(data, start + prefix, start + length);
                if (!Orientation.isMinimal(tiff) || orientation != Orientation.NORMAL) removed.add(MetadataKind.EXIF);
                if (orientation == Orientation.NORMAL) orientation = Orientation.read(tiff);
            } else {
                removed.add(type.equals("XMP ") ? MetadataKind.XMP : MetadataKind.OTHER);
            }
            pos = start + length + (length & 1);
        }
        if (hasContent(data, Math.min(pos, data.limit()), data.limit())) removed.add(MetadataKind.TRAILING_DATA);
        if (kept.isEmpty()) throw damaged("The WebP file has no picture data");

        boolean writeOrientation = extended && orientation != Orientation.NORMAL;
        byte[] exif = writeOrientation ? Orientation.block(orientation) : new byte[0];
        long size = 4 + (writeOrientation ? 8L + exif.length : 0);
        for (WebpChunk chunk : kept) size += chunk.paddedSize();

        out.write(toBytes("RIFF"));
        out.write(littleEndian((int) size));
        out.write(toBytes("WEBP"));
        for (WebpChunk chunk : kept) {
            out.write(toBytes(chunk.type));
            out.write(littleEndian(chunk.length));
            if (chunk.type.equals("VP8X")) {
                byte[] header = bytes(data, chunk.start, chunk.start + chunk.length);
                header[0] = (byte) (header[0] & ~(WEBP_EXIF_FLAG | WEBP_XMP_FLAG)
                        | (writeOrientation ? WEBP_EXIF_FLAG : 0));
                out.write(header);
            } else {
                copy(data, chunk.start, chunk.start + chunk.length, out);
            }
            if ((chunk.length & 1) == 1) out.write(0);
        }
        if (writeOrientation) {
            out.write(toBytes("EXIF"));
            out.write(littleEndian(exif.length));
            out.write(exif);
        }
        return removed;
    }

    private static byte[] littleEndian(int value) {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array();
    }

    // Shared helpers

    private static int u8(ByteBuffer data, int pos) {
        return data.get(pos) & 0xFF;
    }

    private static int u16(ByteBuffer data, int pos) {
        return u8(data, pos) << 8 | u8(data, pos + 1);
    }

    private static boolean startsWith(ByteBuffer data, int start, int end, String prefix) {
        return end - start >= prefix.length() && ascii(data, start, prefix.length()).equals(prefix);
    }

    /** Cameras often pad files with zeros, which carry no information. */
    private static boolean hasContent(ByteBuffer data, int start, int end) {
        for (int i = start; i < end; i++) {
            if (data.get(i) != 0) return true;
        }
        return false;
    }

    private static ByteBuffer slice(ByteBuffer data, int start, int end) {
        ByteBuffer view = data.duplicate();
        view.position(start);
        view.limit(end);
        return view.slice();
    }

    private static byte[] bytes(ByteBuffer data, int start, int end) {
        byte[] result = new byte[end - start];
        slice(data, start, end).get(result);
        return result;
    }

    private static byte[] toBytes(String text) {
        return text.getBytes(StandardCharsets.ISO_8859_1);
    }

    private static byte[] concat(String prefix, byte[] payload) throws IOException {
        ByteArrayOutputStream joined = new ByteArrayOutputStream();
        joined.write(toBytes(prefix));
        joined.write(payload);
        return joined.toByteArray();
    }

    private static void copy(ByteBuffer data, int start, int end, OutputStream out) throws IOException {
        ByteBuffer view = slice(data, start, end);
        byte[] buffer = new byte[Math.min(COPY_BUFFER, Math.max(1, view.remaining()))];
        while (view.hasRemaining()) {
            int count = Math.min(buffer.length, view.remaining());
            view.get(buffer, 0, count);
            out.write(buffer, 0, count);
        }
    }

    private static ImageException damaged(String message) {
        return new ImageException(Reason.DAMAGED, message);
    }

    private static final class DiscardingStream extends OutputStream {
        @Override
        public void write(int value) {}

        @Override
        public void write(byte[] source, int offset, int length) {}
    }
}
