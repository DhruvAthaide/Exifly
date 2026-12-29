package com.dhruvathaide.exifly.core;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Chooses names for cleaned photos. Neither kind includes an extension. */
public final class FileNames {

    private static final int MAX_LENGTH = 100;
    /** File systems allow 255 bytes, which must also fit the extension and a number for duplicates. */
    private static final int MAX_BYTES = 200;
    private static final int RANDOM_LENGTH = 10;

    private FileNames() {}

    /** Camera names such as IMG_20240518_094107 give away the date, so the default is random. */
    public static String random() {
        return "photo_" + UUID.randomUUID().toString().replace("-", "").substring(0, RANDOM_LENGTH);
    }

    /** Keeps the original name, minus its extension and anything unsafe in a file name. */
    public static String fromOriginal(String original) {
        int dot = original.lastIndexOf('.');
        String base = dot > 0 ? original.substring(0, dot) : original;
        String safe = base.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").replaceAll("^\\.+", "").trim();
        if (safe.isEmpty()) return random();
        return shorten(safe);
    }

    private static String shorten(String name) {
        int end = Math.min(name.length(), MAX_LENGTH);
        while (name.substring(0, end).getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) end--;
        // Never keep half of a two part character, such as an emoji.
        if (end < name.length() && Character.isHighSurrogate(name.charAt(end - 1))) end--;
        return name.substring(0, end);
    }
}
