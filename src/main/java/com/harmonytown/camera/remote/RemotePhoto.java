package com.harmonytown.camera.remote;

import com.harmonytown.camera.photo.PhotoMetadata;

/**
 * One photo selected for a future remote upload. Only image bytes and already
 * redacted metadata are exposed; no local path or sidecar path is provided.
 */
public record RemotePhoto(byte[] imageData, String fileName, String contentType, String caption,
                          PhotoMetadata metadata) {
    public RemotePhoto {
        imageData = imageData == null ? new byte[0] : imageData.clone();
        fileName = fileName == null ? "" : fileName;
        contentType = contentType == null ? "" : contentType;
        caption = caption == null ? "" : caption;
    }

    @Override
    public byte[] imageData() {
        return imageData.clone();
    }
}
