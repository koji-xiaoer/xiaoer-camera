package com.harmonytown.camera.photo;

import com.harmonytown.camera.remote.RemotePhoto;
import com.harmonytown.camera.remote.RemoteUploadRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PhotoMetadataTest {
    private static PhotoMetadata sample() {
        PhotoMetadata metadata = new PhotoMetadata();
        metadata.playerName = "Alice";
        metadata.serverName = "Secret Server";
        metadata.dimension = "minecraft:overworld";
        metadata.x = 1.5;
        metadata.y = 70.0;
        metadata.z = -3.5;
        metadata.weather = "clear";
        metadata.shaderPack = "Test Shader";
        return metadata;
    }

    @Test
    void defaultRedactionRemovesCoordinatesAndServer() {
        PhotoMetadata redacted = sample().redactedByDefault();

        assertNull(redacted.x);
        assertNull(redacted.y);
        assertNull(redacted.z);
        assertNull(redacted.serverName);
        assertEquals("Alice", redacted.playerName);
        assertEquals("minecraft:overworld", redacted.dimension);
        assertEquals("Test Shader", redacted.shaderPack);
    }

    @Test
    void redactionCanBeDisabledExplicitly() {
        PhotoMetadata metadata = sample();
        PhotoMetadata shared = metadata.redacted(false, false);

        assertEquals(1.5, shared.x);
        assertEquals("Secret Server", shared.serverName);
    }

    @Test
    void uploadRequestAppliesTheDefaultPrivacyPolicy() {
        RemoteUploadRequest request = RemoteUploadRequest.createWithDefaults(
                java.util.List.of(new RemotePhoto(new byte[]{1, 2, 3}, "photo.png", "image/png",
                        "caption", sample())), "note");

        PhotoMetadata metadata = request.photos().get(0).metadata();
        assertNull(metadata.x);
        assertNull(metadata.serverName);
        assertEquals("photo.png", request.photos().get(0).fileName());
        assertEquals(1, request.photos().get(0).imageData()[0]);
        assertEquals("note", request.note());
        assertEquals(true, request.options().redactCoordinates());
    }
}
