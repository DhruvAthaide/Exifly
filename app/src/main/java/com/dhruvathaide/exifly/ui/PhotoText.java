package com.dhruvathaide.exifly.ui;

import android.content.Context;

import androidx.annotation.StringRes;

import com.dhruvathaide.exifly.R;
import com.dhruvathaide.exifly.core.ImageException;
import com.dhruvathaide.exifly.core.MetadataKind;
import com.dhruvathaide.exifly.core.PhotoReport;
import com.dhruvathaide.exifly.core.PhotoReport.Location;

import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Turns photo data into text for the screen. */
final class PhotoText {

    private PhotoText() {}

    static String name(Context context, PhotoItem photo) {
        return photo.name().isEmpty() ? context.getString(R.string.photo_unnamed) : photo.name();
    }

    /** Uses a decimal point in every language, because map apps read the same text. */
    static String coordinates(Location location) {
        return String.format(Locale.US, "%.5f, %.5f", location.latitude(), location.longitude());
    }

    static String location(Context context, PhotoReport report) {
        if (report.location() != null) return coordinates(report.location());
        if (report.kinds().contains(MetadataKind.UNREADABLE)) return context.getString(R.string.location_unknown);
        return context.getString(report.hasLocation() ? R.string.location_hidden : R.string.location_none);
    }

    static String takenAt(String exifDate) {
        SimpleDateFormat exif = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US);
        // Cameras without a set clock write zeros, which would otherwise be read as a real date.
        exif.setLenient(false);
        try {
            return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(exif.parse(exifDate));
        } catch (ParseException e) {
            return exifDate;
        }
    }

    static String kinds(Context context, PhotoReport report) {
        List<String> names = new ArrayList<>();
        for (MetadataKind kind : report.kinds()) names.add(context.getString(kindName(kind)));
        return String.join("\n", names);
    }

    /** The most revealing values, one per line. */
    static String highlights(Context context, PhotoReport report) {
        List<String> lines = new ArrayList<>();
        if (report.hasLocation()) lines.add(location(context, report));
        if (report.camera() != null) lines.add(report.camera());
        if (report.takenAt() != null) lines.add(takenAt(report.takenAt()));
        return lines.isEmpty() ? kinds(context, report) : String.join("\n", lines);
    }

    @StringRes
    static int kindName(MetadataKind kind) {
        return switch (kind) {
            case EXIF -> R.string.kind_exif;
            case XMP -> R.string.kind_xmp;
            case IPTC -> R.string.kind_iptc;
            case COMMENT -> R.string.kind_comment;
            case EMBEDDED_IMAGE -> R.string.kind_embedded_image;
            case TRAILING_DATA -> R.string.kind_trailing_data;
            case OTHER -> R.string.kind_other;
            case UNREADABLE -> R.string.kind_unreadable;
        };
    }

    @StringRes
    static int error(ImageException.Reason reason) {
        return switch (reason) {
            case UNSUPPORTED -> R.string.error_unsupported;
            case UNREADABLE -> R.string.error_unreadable;
            case DAMAGED -> R.string.error_damaged;
            case TOO_LARGE -> R.string.error_too_large;
            case NOT_CLEAN -> R.string.error_not_clean;
            case NOT_SAVED -> R.string.error_not_saved;
        };
    }
}
