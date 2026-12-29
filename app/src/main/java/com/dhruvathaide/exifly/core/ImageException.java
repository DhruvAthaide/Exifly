package com.dhruvathaide.exifly.core;

import java.io.IOException;

/** A photo could not be read or cleaned, with a reason the interface can explain. */
public final class ImageException extends IOException {

    public enum Reason { UNSUPPORTED, UNREADABLE, DAMAGED, TOO_LARGE, NOT_CLEAN, NOT_SAVED }

    public final Reason reason;

    public ImageException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public ImageException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }
}
