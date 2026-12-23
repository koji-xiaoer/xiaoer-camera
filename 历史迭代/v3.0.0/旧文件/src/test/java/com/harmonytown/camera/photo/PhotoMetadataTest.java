package com.harmonytown.camera.photo;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PhotoMetadataTest {
    private static PhotoMetadata sample() {
        PhotoMetadata metadata = new PhotoMetadata();
        metadata.capturedAt = "2026-12-23T18:25:00+08:00";
        metadata.playerName = "Alice";
        metadata.serverName = "Secret Server";
        metadata.dimension = "minecraft:overworld";
        metadata.x = 1.5;
        metadata.y = 70.0;
        metadata.z = -3.5;
        metadata.dayTime = 12345L;
        metadata.day = 0L;
        metadata.weather = "clear";
        metadata.fov = 70.0f;
        metadata.width = 1920;
        metadata.height = 1080;
        metadata.shaderPack = "Test Shader";
        metadata.cameraMode = "first_person";
        return metadata;
    }

    @Test
    void copyRetainsAllCapturedFields() {
        PhotoMetadata copy = sample().copy();

        assertEquals(1, copy.schemaVersion);
        assertEquals("2026-12-23T18:25:00+08:00", copy.capturedAt);
        assertEquals("Alice", copy.playerName);
        assertEquals("Secret Server", copy.serverName);
        assertEquals("minecraft:overworld", copy.dimension);
        assertEquals(1.5, copy.x);
        assertEquals(70.0, copy.y);
        assertEquals(-3.5, copy.z);
        assertEquals(12345L, copy.dayTime);
        assertEquals(0L, copy.day);
        assertEquals("clear", copy.weather);
        assertEquals(70.0f, copy.fov);
        assertEquals(1920, copy.width);
        assertEquals(1080, copy.height);
        assertEquals("Test Shader", copy.shaderPack);
        assertEquals("first_person", copy.cameraMode);
    }

    @Test
    void copyIsIndependent() {
        PhotoMetadata original = sample();
        PhotoMetadata copy = original.copy();

        copy.x = 99.0;
        copy.playerName = "Bob";

        assertEquals(1.5, original.x);
        assertEquals("Alice", original.playerName);
    }

    @Test
    void schemaVersionDefaultsToOne() {
        assertEquals(1, new PhotoMetadata().schemaVersion);
    }
}
