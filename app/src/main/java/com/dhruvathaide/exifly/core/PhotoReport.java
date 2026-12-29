package com.dhruvathaide.exifly.core;

import java.util.List;
import java.util.Set;

/**
 * Everything Exifly found inside one photo.
 *
 * @param location      where the photo was taken, or null when no readable coordinates exist
 * @param hasLocation   true when the photo holds location data, even if Android hid the values
 * @param camera        camera maker and model, or null
 * @param takenAt       raw EXIF date in the form {@code yyyy:MM:dd HH:mm:ss}, or null
 * @param tags          readable EXIF values in display order
 * @param kinds         kinds of metadata stored in the file
 */
public record PhotoReport(
        ImageFormat format,
        Location location,
        boolean hasLocation,
        String camera,
        String takenAt,
        List<Tag> tags,
        Set<MetadataKind> kinds) {

    public record Location(double latitude, double longitude) {}

    public record Tag(String name, String value) {}

    public boolean isClean() {
        return kinds.isEmpty() && tags.isEmpty() && !hasLocation;
    }
}
