package com.harmonytown.camera.remote;

import java.io.IOException;

/**
 * Extension point for a future remote photo server. The local-only v2.0 build
 * deliberately ships no implementation; another mod or an add-on can register
 * one through {@link RemotePhotoTargets}.
 */
public interface RemotePhotoTarget {
    /** Stable, unique id for this target. */
    String id();

    /** Human-readable name for a future server chooser. */
    String displayName();

    /**
     * Uploads an already-redacted request. Providers receive image bytes and
     * metadata, never the local sidecar path, and must use request.photos().metadata().
     */
    RemoteUploadResult upload(RemoteUploadRequest request) throws IOException;
}
