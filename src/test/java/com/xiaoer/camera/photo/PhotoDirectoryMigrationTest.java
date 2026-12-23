package com.xiaoer.camera.photo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhotoDirectoryMigrationTest {
    @TempDir
    Path gameDirectory;

    @Test
    void movesLegacyDirectoryWhenTheNewDirectoryIsAbsent() throws Exception {
        Path legacy = gameDirectory.resolve("photos").resolve("harmony-camera");
        Files.createDirectories(legacy.resolve("nested"));
        Files.writeString(legacy.resolve("photo.png"), "image");
        Files.writeString(legacy.resolve("nested").resolve("data.txt"), "kept");

        Path current = PhotoDirectoryMigration.prepare(gameDirectory);

        assertEquals(gameDirectory.resolve("photos").resolve("xiaoer-camera"), current);
        assertFalse(Files.exists(legacy));
        assertEquals("image", Files.readString(current.resolve("photo.png")));
        assertEquals("kept", Files.readString(current.resolve("nested").resolve("data.txt")));
    }

    @Test
    void leavesBothDirectoriesAloneWhenBothExist() throws Exception {
        Path legacy = gameDirectory.resolve("photos").resolve("harmony-camera");
        Path current = gameDirectory.resolve("photos").resolve("xiaoer-camera");
        Files.createDirectories(legacy);
        Files.createDirectories(current);
        Files.writeString(legacy.resolve("old.txt"), "old");
        Files.writeString(current.resolve("new.txt"), "new");

        Path result = PhotoDirectoryMigration.prepare(gameDirectory);

        assertEquals(current, result);
        assertTrue(Files.exists(legacy.resolve("old.txt")));
        assertEquals("new", Files.readString(current.resolve("new.txt")));
    }
}
