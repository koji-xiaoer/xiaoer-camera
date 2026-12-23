package com.harmonytown.camera.photo;

/**
 * Capture-time metadata stored in a per-photo JSON sidecar. Null values mean
 * that the field was absent (older photos) or was intentionally redacted.
 */
public final class PhotoMetadata {
    public int schemaVersion = 1;
    public String capturedAt;
    public String playerName;
    public String serverName;
    public String dimension;
    public Double x;
    public Double y;
    public Double z;
    public Long dayTime;
    public Long day;
    public String weather;
    public Float fov;
    public Integer width;
    public Integer height;
    public String shaderPack;
    public String cameraMode;

    public PhotoMetadata copy() {
        PhotoMetadata copy = new PhotoMetadata();
        copy.schemaVersion = schemaVersion;
        copy.capturedAt = capturedAt;
        copy.playerName = playerName;
        copy.serverName = serverName;
        copy.dimension = dimension;
        copy.x = x;
        copy.y = y;
        copy.z = z;
        copy.dayTime = dayTime;
        copy.day = day;
        copy.weather = weather;
        copy.fov = fov;
        copy.width = width;
        copy.height = height;
        copy.shaderPack = shaderPack;
        copy.cameraMode = cameraMode;
        return copy;
    }

    /**
     * Produces the view that a future remote provider may upload. Coordinates
     * and the server name are the two default-private fields; player name,
     * shader pack and world details remain because the caller explicitly
     * chooses the redaction policy.
     */
    public PhotoMetadata redacted(boolean redactCoordinates, boolean redactServerName) {
        PhotoMetadata copy = copy();
        if (redactCoordinates) {
            copy.x = null;
            copy.y = null;
            copy.z = null;
        }
        if (redactServerName) {
            copy.serverName = null;
        }
        return copy;
    }

    /** Default privacy policy for remote uploads. */
    public PhotoMetadata redactedByDefault() {
        return redacted(true, true);
    }
}
