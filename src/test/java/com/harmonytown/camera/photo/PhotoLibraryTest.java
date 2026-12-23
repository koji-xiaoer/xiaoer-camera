package com.harmonytown.camera.photo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhotoLibraryTest {
    @TempDir
    Path tempDir;

    private static void writePng(Path file, int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(30, 100, 90));
        g.fillRect(0, 0, width, height);
        g.dispose();
        ImageIO.write(image, "png", file.toFile());
    }

    @Test
    void scansImagesAndReadsDimensions() throws Exception {
        writePng(tempDir.resolve("a.png"), 320, 180);
        writePng(tempDir.resolve("b.png"), 200, 200);
        Files.writeString(tempDir.resolve("notes.txt"), "ignore me");

        PhotoLibrary library = new PhotoLibrary(tempDir);
        List<PhotoRecord> photos = library.list();

        assertEquals(2, photos.size());
        PhotoRecord a = library.find("a.png");
        assertNotNull(a);
        assertEquals(320, a.width);
        assertEquals(180, a.height);
        assertTrue(a.sizeBytes > 0);
        assertFalse(a.trashed);
        assertEquals("", a.caption);
    }

    @Test
    void persistsCaptionAndFavoriteState() throws Exception {
        writePng(tempDir.resolve("a.png"), 10, 10);
        PhotoLibrary library = new PhotoLibrary(tempDir);

        library.update("a.png", record -> {
            record.caption = "午后的风";
            record.favorite = true;
        });

        PhotoLibrary reloaded = new PhotoLibrary(tempDir);
        PhotoRecord record = reloaded.find("a.png");
        assertNotNull(record);
        assertEquals("午后的风", record.caption);
        assertTrue(record.favorite);
    }

    @Test
    void readsSidecarMetadataAndDeletesItWithThePhoto() throws Exception {
        Path image = tempDir.resolve("a.png");
        writePng(image, 10, 10);
        PhotoMetadata metadata = new PhotoMetadata();
        metadata.playerName = "Alice";
        metadata.serverName = "Secret Server";
        metadata.dimension = "minecraft:overworld";
        metadata.x = 1.5;
        metadata.y = 70.0;
        metadata.z = -3.5;
        metadata.dayTime = 12345L;
        metadata.day = 0L;
        metadata.weather = "rain";
        metadata.fov = 70.0f;
        metadata.width = 10;
        metadata.height = 10;
        metadata.shaderPack = "Test Shader";
        PhotoMetadataIO.write(image, metadata);

        PhotoLibrary library = new PhotoLibrary(tempDir);
        PhotoRecord record = library.find("a.png");
        assertNotNull(record);
        assertNotNull(record.metadata);
        assertEquals("Alice", record.metadata.playerName);
        assertEquals("Secret Server", record.metadata.serverName);
        assertEquals(1.5, record.metadata.x);
        assertEquals("Test Shader", record.metadata.shaderPack);
        assertFalse(Files.readString(tempDir.resolve("library.json")).contains("Secret Server"));

        library.deleteToTrash(List.of("a.png"));
        library.permanentDelete(List.of("a.png"));
        assertFalse(Files.exists(image));
        assertFalse(Files.exists(PhotoMetadataIO.sidecarOf(image)));
    }

    @Test
    void ignoresCorruptEmptyAndFutureSidecars() throws Exception {
        Path a = tempDir.resolve("a.png");
        Path b = tempDir.resolve("b.png");
        Path c = tempDir.resolve("c.png");
        writePng(a, 10, 10);
        writePng(b, 10, 10);
        writePng(c, 10, 10);
        Files.writeString(PhotoMetadataIO.sidecarOf(a), "{not valid json");
        Files.writeString(PhotoMetadataIO.sidecarOf(b), "");
        Files.writeString(PhotoMetadataIO.sidecarOf(c), "{\"schemaVersion\":2,\"serverName\":\"future\"}");

        PhotoLibrary library = new PhotoLibrary(tempDir);

        assertNull(library.find("a.png").metadata);
        assertNull(library.find("b.png").metadata);
        assertNull(library.find("c.png").metadata);
        assertEquals(3, library.list().size());
    }

    @Test
    void emptyTrashRemovesSidecars() throws Exception {
        Path image = tempDir.resolve("a.png");
        writePng(image, 10, 10);
        PhotoMetadataIO.write(image, new PhotoMetadata());
        PhotoLibrary library = new PhotoLibrary(tempDir);
        library.deleteToTrash(List.of("a.png"));

        assertEquals(1, library.emptyTrash());

        assertNull(library.find("a.png"));
        assertFalse(Files.exists(PhotoMetadataIO.sidecarOf(image)));
    }

    @Test
    void loadsLegacyIndexAndDropsRemoteFields() throws Exception {
        writePng(tempDir.resolve("a.png"), 10, 10);
        Files.writeString(tempDir.resolve("library.json"),
                "{\"photos\":[{\"id\":\"a.png\",\"createdAt\":123,\"caption\":\"old\",\"favorite\":true,"
                        + "\"uploaded\":true,\"siteFile\":\"site-a.jpg\",\"uploadedAt\":42}]}");

        PhotoLibrary library = new PhotoLibrary(tempDir);

        PhotoRecord record = library.find("a.png");
        assertNotNull(record);
        assertEquals("old", record.caption);
        assertTrue(record.favorite);
        String index = Files.readString(tempDir.resolve("library.json"));
        assertFalse(index.contains("uploaded"));
        assertFalse(index.contains("siteFile"));
    }

    @Test
    void trashRestoreAndEmptyTrash() throws Exception {
        writePng(tempDir.resolve("a.png"), 10, 10);
        writePng(tempDir.resolve("b.png"), 10, 10);
        PhotoLibrary library = new PhotoLibrary(tempDir);

        assertEquals(List.of("a.png"), library.deleteToTrash(List.of("a.png", "missing.png")));
        assertTrue(library.find("a.png").trashed);
        assertTrue(Files.exists(tempDir.resolve("a.png")));
        assertEquals(List.of("a.png"), library.restore(List.of("a.png")));
        assertFalse(library.find("a.png").trashed);

        library.deleteToTrash(List.of("a.png", "b.png"));
        assertEquals(2, library.emptyTrash());
        assertNull(library.find("a.png"));
        assertFalse(Files.exists(tempDir.resolve("a.png")));
        assertTrue(library.list().isEmpty());
    }

    @Test
    void permanentDeleteRemovesFileAndRecord() throws Exception {
        writePng(tempDir.resolve("a.png"), 10, 10);
        PhotoLibrary library = new PhotoLibrary(tempDir);
        library.deleteToTrash(List.of("a.png"));

        assertEquals(1, library.permanentDelete(List.of("a.png")));
        assertNull(library.find("a.png"));
        assertFalse(Files.exists(tempDir.resolve("a.png")));
    }

    @Test
    void refusesTraversalAndUnknownIds() throws Exception {
        writePng(tempDir.resolve("a.png"), 10, 10);
        PhotoLibrary library = new PhotoLibrary(tempDir);

        assertNull(library.find("../a.png"));
        assertNull(library.find("a.png/../a.png"));
        assertThrows(java.io.IOException.class, () -> library.fileOf("../a.png"));
        assertThrows(java.io.IOException.class, () -> library.update("nope.png", r -> r.caption = "x"));
    }

    @Test
    void removesRecordsForFilesThatDisappeared() throws Exception {
        writePng(tempDir.resolve("a.png"), 10, 10);
        PhotoLibrary library = new PhotoLibrary(tempDir);
        Files.delete(tempDir.resolve("a.png"));

        library.refresh();

        assertTrue(library.list().isEmpty());
    }

    @Test
    void recoversFromCorruptIndex() throws Exception {
        writePng(tempDir.resolve("a.png"), 10, 10);
        Files.writeString(tempDir.resolve("library.json"), "{not valid json");

        PhotoLibrary library = new PhotoLibrary(tempDir);

        assertEquals(1, library.list().size());
        assertTrue(Files.exists(tempDir.resolve("library.json.corrupt")));
    }

    @Test
    void createsThumbnailBytes() throws Exception {
        writePng(tempDir.resolve("a.png"), 800, 400);
        PhotoLibrary library = new PhotoLibrary(tempDir);
        ThumbnailService thumbnails = new ThumbnailService(library);

        byte[] bytes = thumbnails.thumbnail("a.png", 200);

        assertTrue(bytes.length > 100);
        BufferedImage thumb = ImageIO.read(new java.io.ByteArrayInputStream(bytes));
        assertNotNull(thumb);
        assertEquals(200, thumb.getWidth());
        assertEquals(100, thumb.getHeight());
    }
}
