package com.dhruvathaide.exifly.core;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/** Image containers Exifly recognises, detected from file content and never from the name. */
public enum ImageFormat {
    JPEG("image/jpeg", "jpg"),
    PNG("image/png", "png"),
    WEBP("image/webp", "webp"),
    /** HEIC and AVIF. These are converted to JPEG when cleaned. */
    HEIF("image/heif", "heic"),
    UNSUPPORTED("application/octet-stream", "bin");

    private static final Set<String> HEIF_BRANDS = Set.of(
            "heic", "heix", "heim", "heis", "hevc", "hevx", "mif1", "msf1", "avif", "avis");

    public final String mimeType;
    public final String extension;

    ImageFormat(String mimeType, String extension) {
        this.mimeType = mimeType;
        this.extension = extension;
    }

    public static ImageFormat detect(ByteBuffer data) {
        if (data.limit() < 12) return UNSUPPORTED;
        if ((data.get(0) & 0xFF) == 0xFF && (data.get(1) & 0xFF) == 0xD8) return JPEG;
        if ((data.get(0) & 0xFF) == 0x89 && "PNG".equals(ascii(data, 1, 3))) return PNG;
        if ("RIFF".equals(ascii(data, 0, 4)) && "WEBP".equals(ascii(data, 8, 4))) return WEBP;
        if ("ftyp".equals(ascii(data, 4, 4)) && HEIF_BRANDS.contains(ascii(data, 8, 4))) return HEIF;
        return UNSUPPORTED;
    }

    static String ascii(ByteBuffer data, int offset, int length) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) bytes[i] = data.get(offset + i);
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }
}
