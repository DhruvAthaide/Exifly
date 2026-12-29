package com.dhruvathaide.exifly.core;

/** Types of embedded data that can identify a person, a place or a device. */
public enum MetadataKind {
    EXIF,
    XMP,
    IPTC,
    COMMENT,
    EMBEDDED_IMAGE,
    TRAILING_DATA,
    OTHER,
    /** The phone could not read the file well enough to say what it holds. */
    UNREADABLE
}
