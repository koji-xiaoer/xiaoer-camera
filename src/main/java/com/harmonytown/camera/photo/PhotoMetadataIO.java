package com.harmonytown.camera.photo;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/** Reads and writes per-photo sidecar JSON files. */
public final class PhotoMetadataIO {
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .serializeNulls()
            .disableHtmlEscaping()
            .create();

    private PhotoMetadataIO() {
    }

    public static Path sidecarOf(Path image) {
        return image.resolveSibling(image.getFileName().toString() + ".json");
    }

    public static PhotoMetadata read(Path image) {
        Path sidecar = sidecarOf(image);
        if (!Files.isRegularFile(sidecar)) {
            return null;
        }
        try {
            String json = Files.readString(sidecar, StandardCharsets.UTF_8);
            if (json.isBlank()) {
                return null;
            }
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) {
                return null;
            }
            JsonObject object = parsed.getAsJsonObject();
            if (object.has("schemaVersion") && object.get("schemaVersion").getAsInt() > 1) {
                // A future sidecar format must be upgraded explicitly, not
                // silently reinterpreted as schemaVersion 1.
                return null;
            }
            return GSON.fromJson(object, PhotoMetadata.class);
        } catch (Exception e) {
            // A damaged sidecar should not hide the photo itself.
            return null;
        }
    }

    public static void write(Path image, PhotoMetadata metadata) throws IOException {
        Path sidecar = sidecarOf(image);
        Path temp = sidecar.resolveSibling(sidecar.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            Files.writeString(temp, GSON.toJson(metadata), StandardCharsets.UTF_8);
            try {
                Files.move(temp, sidecar, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, sidecar, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
