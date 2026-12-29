package com.dhruvathaide.exifly.ui;

import android.net.Uri;

import com.dhruvathaide.exifly.core.ImageException;
import com.dhruvathaide.exifly.core.PhotoProcessor.CleanedPhoto;
import com.dhruvathaide.exifly.core.PhotoReport;

/**
 * One photo in the list. Instances never change, each step produces a new one.
 *
 * @param report  what was found, or null until the photo has been checked
 * @param cleaned the saved copy, or null until the photo has been cleaned
 * @param error   why the last step failed, or null
 */
public record PhotoItem(
        long id,
        Uri source,
        String name,
        Stage stage,
        PhotoReport report,
        CleanedPhoto cleaned,
        ImageException.Reason error) {

    public enum Stage { CHECKING, READY, CLEANING, CLEANED, FAILED }

    static PhotoItem checking(long id, Uri source, String name) {
        return new PhotoItem(id, source, name, Stage.CHECKING, null, null, null);
    }

    PhotoItem checked(String displayName, PhotoReport found) {
        return new PhotoItem(id, source, displayName, Stage.READY, found, null, null);
    }

    PhotoItem cleaning() {
        return new PhotoItem(id, source, name, Stage.CLEANING, report, null, null);
    }

    PhotoItem cleaned(CleanedPhoto copy) {
        return new PhotoItem(id, source, name, Stage.CLEANED, report, copy, null);
    }

    PhotoItem failed(ImageException.Reason reason) {
        return new PhotoItem(id, source, name, Stage.FAILED, report, null, reason);
    }

    /** A failed save can be tried again. Every other failure would only repeat itself. */
    boolean canBeCleaned() {
        return stage == Stage.READY
                || (stage == Stage.FAILED && report != null && error == ImageException.Reason.NOT_SAVED);
    }

    boolean revealsLocation() {
        return report != null && report.hasLocation();
    }
}
