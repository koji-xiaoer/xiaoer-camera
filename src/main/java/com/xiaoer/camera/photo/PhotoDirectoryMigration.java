package com.xiaoer.camera.photo;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Moves the pre-3.0.0 photo directory to the xiaoer-camera directory before
 * either directory is scanned. If both directories already exist, both are
 * left untouched so no user data is overwritten.
 */
public final class PhotoDirectoryMigration {
    public static final String CURRENT_DIRECTORY = "xiaoer-camera";
    private static final String LEGACY_DIRECTORY = "harmony-camera";

    private PhotoDirectoryMigration() {
    }

    public static synchronized Path prepare(Path gameDirectory) throws IOException {
        Path photos = gameDirectory.resolve("photos");
        Path legacy = photos.resolve(LEGACY_DIRECTORY);
        Path current = photos.resolve(CURRENT_DIRECTORY);
        if (Files.isDirectory(legacy) && !Files.exists(current)) {
            Files.createDirectories(photos);
            try {
                Files.move(legacy, current, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(legacy, current);
            }
        }
        return current;
    }
}
