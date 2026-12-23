package com.harmonytown.camera.remote;

import com.harmonytown.camera.photo.PhotoMetadata;

import java.util.ArrayList;
import java.util.List;

/**
 * A redacted upload bundle. Use {@link #create(List, String, RemoteUploadOptions)}
 * so metadata redaction is applied before it reaches a provider.
 */
public final class RemoteUploadRequest {
    private final List<RemotePhoto> photos;
    private final String note;
    private final RemoteUploadOptions options;

    private RemoteUploadRequest(List<RemotePhoto> photos, String note, RemoteUploadOptions options) {
        this.photos = List.copyOf(photos);
        this.note = note == null ? "" : note;
        this.options = options;
    }

    public static RemoteUploadRequest create(List<RemotePhoto> photos, String note, RemoteUploadOptions options) {
        RemoteUploadOptions effective = options == null ? RemoteUploadOptions.privacyDefaults() : options;
        List<RemotePhoto> safe = new ArrayList<>();
        if (photos != null) {
            for (RemotePhoto photo : photos) {
                if (photo == null) {
                    continue;
                }
                PhotoMetadata metadata = photo.metadata() == null ? null
                        : photo.metadata().redacted(effective.redactCoordinates(), effective.redactServerName());
                safe.add(new RemotePhoto(photo.imageData(), photo.fileName(), photo.contentType(),
                        photo.caption(), metadata));
            }
        }
        return new RemoteUploadRequest(safe, note, effective);
    }

    /** Convenience for the default privacy policy. */
    public static RemoteUploadRequest createWithDefaults(List<RemotePhoto> photos, String note) {
        return create(photos, note, RemoteUploadOptions.privacyDefaults());
    }

    public List<RemotePhoto> photos() {
        return photos;
    }

    public String note() {
        return note;
    }

    public RemoteUploadOptions options() {
        return options;
    }
}
