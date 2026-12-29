package com.dhruvathaide.exifly.core;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Reads the EXIF orientation flag and writes an EXIF block that holds nothing else.
 * Without that flag most portrait photos would appear sideways after cleaning.
 */
final class Orientation {

    static final int NORMAL = 1;

    private static final int TAG = 0x0112;
    private static final int TYPE_SHORT = 3;
    private static final int BLOCK_SIZE = 26;

    private Orientation() {}

    /** Returns the orientation in a TIFF block, or {@link #NORMAL} when it is absent or invalid. */
    static int read(ByteBuffer tiff) {
        if (tiff.limit() < 8) return NORMAL;
        String order = ImageFormat.ascii(tiff, 0, 2);
        if (!order.equals("II") && !order.equals("MM")) return NORMAL;
        ByteBuffer data = tiff.duplicate()
                .order(order.equals("II") ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);

        int directory = data.getInt(4);
        if (directory < 8 || directory > data.limit() - 2) return NORMAL;
        int entries = data.getShort(directory) & 0xFFFF;
        for (int i = 0; i < entries; i++) {
            int entry = directory + 2 + i * 12;
            if (entry > data.limit() - 12) return NORMAL;
            if ((data.getShort(entry) & 0xFFFF) != TAG) continue;
            int value = data.getShort(entry + 8) & 0xFFFF;
            boolean valid = data.getShort(entry + 2) == TYPE_SHORT && value >= 1 && value <= 8;
            return valid ? value : NORMAL;
        }
        return NORMAL;
    }

    /** Builds a TIFF block whose only entry is the given orientation. */
    static byte[] block(int orientation) {
        return ByteBuffer.allocate(BLOCK_SIZE)
                .put((byte) 'M').put((byte) 'M').putShort((short) 42).putInt(8)
                .putShort((short) 1)
                .putShort((short) TAG).putShort((short) TYPE_SHORT).putInt(1)
                .putShort((short) orientation).putShort((short) 0)
                .putInt(0)
                .array();
    }

    /** True when the TIFF block is exactly what {@link #block} produces. */
    static boolean isMinimal(ByteBuffer tiff) {
        return tiff.limit() == BLOCK_SIZE && tiff.duplicate().rewind().equals(ByteBuffer.wrap(block(read(tiff))));
    }
}
