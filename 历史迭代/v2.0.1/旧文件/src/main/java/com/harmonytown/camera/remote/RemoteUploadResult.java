package com.harmonytown.camera.remote;

import java.util.List;

public record RemoteUploadResult(List<String> remoteFiles) {
    public RemoteUploadResult {
        remoteFiles = remoteFiles == null ? List.of() : List.copyOf(remoteFiles);
    }
}
