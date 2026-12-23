package com.harmonytown.camera.photo;

/**
 * Metadata for one locally stored photo. The id is the file name in the
 * library directory; it never contains a path separator.
 */
public final class PhotoRecord {
    public String id = "";
    public long createdAt;
    public long fileMtime;
    public long sizeBytes;
    public int width;
    public int height;
    public String caption = "";
    public boolean favorite;
    public boolean trashed;
    public boolean uploaded;
    public String siteFile = "";
    public long uploadedAt;

    public PhotoRecord() {
    }

    public PhotoRecord(PhotoRecord other) {
        this.id = other.id;
        this.createdAt = other.createdAt;
        this.fileMtime = other.fileMtime;
        this.sizeBytes = other.sizeBytes;
        this.width = other.width;
        this.height = other.height;
        this.caption = other.caption == null ? "" : other.caption;
        this.favorite = other.favorite;
        this.trashed = other.trashed;
        this.uploaded = other.uploaded;
        this.siteFile = other.siteFile == null ? "" : other.siteFile;
        this.uploadedAt = other.uploadedAt;
    }

    public PhotoRecord copy() {
        return new PhotoRecord(this);
    }
}
