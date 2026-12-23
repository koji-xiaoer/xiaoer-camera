package com.harmonytown.camera.remote;

/**
 * Privacy switches for a future remote upload. Coordinates and the server name
 * are private by default, including when this object is omitted.
 */
public record RemoteUploadOptions(boolean redactCoordinates, boolean redactServerName) {
    public static RemoteUploadOptions privacyDefaults() {
        return new RemoteUploadOptions(true, true);
    }
}
