package com.dhruvathaide.exifly.core;

import android.os.Build;

import androidx.exifinterface.media.ExifInterface;

import com.dhruvathaide.exifly.core.ImageException.Reason;
import com.dhruvathaide.exifly.core.PhotoReport.Location;
import com.dhruvathaide.exifly.core.PhotoReport.Tag;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Reads the private details stored in a photo. */
public final class MetadataReader {

    private static final String[] TAGS = {
            ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_SPEED,
            ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_PROCESSING_METHOD,
            ExifInterface.TAG_GPS_AREA_INFORMATION,
            ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_SOFTWARE,
            ExifInterface.TAG_BODY_SERIAL_NUMBER, ExifInterface.TAG_CAMERA_OWNER_NAME,
            ExifInterface.TAG_LENS_MAKE, ExifInterface.TAG_LENS_MODEL, ExifInterface.TAG_LENS_SERIAL_NUMBER,
            ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT, ExifInterface.TAG_IMAGE_DESCRIPTION,
            ExifInterface.TAG_USER_COMMENT, ExifInterface.TAG_IMAGE_UNIQUE_ID,
            ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, ExifInterface.TAG_FLASH, ExifInterface.TAG_WHITE_BALANCE};

    private static final int MAX_VALUE_LENGTH = 500;

    private MetadataReader() {}

    /**
     * @param file a private copy of the photo
     * @param data the content of the same file
     */
    public static PhotoReport read(File file, ByteBuffer data) throws IOException {
        ImageFormat format = ImageFormat.detect(data);
        if (format == ImageFormat.UNSUPPORTED) {
            throw new ImageException(Reason.UNSUPPORTED, "Not a JPEG, PNG, WebP, HEIC or AVIF file");
        }
        if (format == ImageFormat.HEIF && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            throw new ImageException(Reason.UNSUPPORTED, "HEIC needs Android 9 or newer");
        }
        ExifInterface exif = new ExifInterface(file);
        List<Tag> tags = readTags(exif);
        double[] coordinates = exif.getLatLong();
        boolean hidden = exif.hasAttribute(ExifInterface.TAG_GPS_LATITUDE);

        return new PhotoReport(
                format,
                toLocation(coordinates),
                coordinates != null || hidden,
                cameraName(clean(exif.getAttribute(ExifInterface.TAG_MAKE)),
                        clean(exif.getAttribute(ExifInterface.TAG_MODEL))),
                clean(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)),
                List.copyOf(tags),
                format == ImageFormat.HEIF ? heifKinds(exif, tags) : MetadataStripper.scan(data));
    }

    private static List<Tag> readTags(ExifInterface exif) {
        List<Tag> tags = new ArrayList<>();
        for (String name : TAGS) {
            String value = clean(exif.getAttribute(name));
            if (value != null) tags.add(new Tag(name, value));
        }
        return tags;
    }

    /**
     * ExifInterface finds nothing, without an error, in files it cannot parse. The image width is
     * always set after a successful read, so a missing width means the content is unknown.
     */
    private static Set<MetadataKind> heifKinds(ExifInterface exif, List<Tag> tags) {
        Set<MetadataKind> kinds = EnumSet.noneOf(MetadataKind.class);
        if (!tags.isEmpty()) kinds.add(MetadataKind.EXIF);
        if (exif.hasAttribute(ExifInterface.TAG_XMP)) kinds.add(MetadataKind.XMP);
        if (exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0) <= 0) kinds.add(MetadataKind.UNREADABLE);
        return kinds;
    }

    /** Android zeroes the coordinates it hides, which would otherwise look like a point off Africa. */
    private static Location toLocation(double[] coordinates) {
        if (coordinates == null) return null;
        double latitude = coordinates[0];
        double longitude = coordinates[1];
        boolean valid = Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180
                && (latitude != 0 || longitude != 0);
        return valid ? new Location(latitude, longitude) : null;
    }

    /** Many cameras repeat the brand, as in "NIKON CORPORATION" and "NIKON Z 6". */
    private static String cameraName(String make, String model) {
        if (make == null) return model;
        if (model == null) return make;
        String brand = make.split(" ")[0];
        return model.regionMatches(true, 0, brand, 0, brand.length()) ? model : make + " " + model;
    }

    private static String clean(String value) {
        if (value == null) return null;
        String trimmed = value.replace("\0", "").trim();
        if (trimmed.isEmpty()) return null;
        return trimmed.length() > MAX_VALUE_LENGTH ? trimmed.substring(0, MAX_VALUE_LENGTH) + "\u2026" : trimmed;
    }
}
