package com.harmonytown.camera.web;

import com.harmonytown.camera.photo.PhotoLibrary;
import com.harmonytown.camera.photo.PhotoRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UploadServiceTest {
    @TempDir
    Path tempDir;

    private MockSiteServer site;
    private SiteClient client;
    private PhotoLibrary library;
    private UploadService service;

    private static void writePng(Path file, int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(40, 120, 110));
        g.fillRect(0, 0, width, height);
        g.dispose();
        ImageIO.write(image, "png", file.toFile());
    }

    @BeforeEach
    void setUp() throws Exception {
        Path photos = tempDir.resolve("photos");
        Files.createDirectories(photos);
        for (String name : List.of("a.png", "b.png", "c.png")) {
            writePng(photos.resolve(name), 64, 36);
        }
        site = new MockSiteServer();
        client = new SiteClient(site.uri(), tempDir.resolve("site-session.json"));
        library = new PhotoLibrary(photos);
        service = new UploadService(library, client);
    }

    @AfterEach
    void tearDown() {
        site.close();
    }

    @Test
    void uploadsApprovedBatchAndPublishesAlbumPost() throws Exception {
        client.login("tester", "secret");
        library.update("a.png", record -> record.caption = "海风很轻");

        UploadService.UploadResult result = service.upload(
                List.of("a.png", "b.png"), "周末的景色", true);

        assertEquals(2, result.uploaded());
        assertEquals(2, result.siteFiles().size());
        assertEquals(2, site.postImages.size());
        assertTrue(site.postTexts.get(0).contains("周末的景色"));
        assertTrue(site.postTexts.get(0).contains("海风很轻"));
        PhotoRecord uploaded = library.find("a.png");
        assertTrue(uploaded.uploaded);
        assertTrue(uploaded.uploadedAt > 0);
        assertEquals(result.siteFiles().get(0), uploaded.siteFile);
    }

    @Test
    void rejectsRawBatchLargerThanThirtyBeforeCallingSite() {
        List<String> ids = new ArrayList<>(Collections.nCopies(31, "a.png"));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.upload(ids, "", true));

        assertTrue(error.getMessage().contains("30"));
    }

    @Test
    void rejectsAlreadyUploadedPhotos() throws Exception {
        client.login("tester", "secret");
        service.upload(List.of("a.png"), "", true);
        int uploadsBefore = site.multipartUploads.get();

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.upload(List.of("a.png"), "", true));

        assertTrue(error.getMessage().contains("已经上传"));
        assertEquals(uploadsBefore, site.multipartUploads.get());
    }

    @Test
    void rejectsUnapprovedBatchAndTrashedPhotos() throws Exception {
        client.login("tester", "secret");

        assertThrows(IllegalArgumentException.class, () -> service.upload(List.of("a.png"), "", false));
        library.deleteToTrash(List.of("a.png"));
        assertThrows(IllegalArgumentException.class, () -> service.upload(List.of("a.png"), "", true));
        assertEquals(0, site.postImages.size());
    }

    @Test
    void reportsMissingSiteLogin() {
        SiteException error = assertThrows(SiteException.class,
                () -> service.upload(List.of("a.png"), "", true));

        assertEquals(401, error.httpStatus());
        assertEquals("LOGIN_REQUIRED", error.siteStatus());
    }

    @Test
    void reportsPartialUploadWithoutMarkingPhotos() throws Exception {
        client.login("tester", "secret");
        site.failUploadsAfter = 1;

        SiteException error = assertThrows(SiteException.class,
                () -> service.upload(List.of("a.png", "b.png"), "", true));

        assertTrue(error.getMessage().contains("已上传 1 张"));
        assertFalse(library.find("a.png").uploaded);
        assertFalse(library.find("b.png").uploaded);
    }

    @Test
    void doesNotMarkPhotosWhenPublishingFails() throws Exception {
        client.login("tester", "secret");
        site.failPost = true;

        SiteException error = assertThrows(SiteException.class,
                () -> service.upload(List.of("a.png"), "", true));

        assertTrue(error.getMessage().contains("post failed"));
        assertFalse(library.find("a.png").uploaded);
    }
}
