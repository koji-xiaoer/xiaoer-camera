package com.harmonytown.camera.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SiteClientTest {
    @TempDir
    Path tempDir;

    private MockSiteServer site;
    private SiteClient client;

    @BeforeEach
    void setUp() throws Exception {
        site = new MockSiteServer();
        client = new SiteClient(site.uri(), tempDir.resolve("site-session.json"));
    }

    @AfterEach
    void tearDown() {
        site.close();
    }

    @Test
    void loginThenSessionCheckAndCookiePersistence() throws Exception {
        assertFalse(client.status(true).loggedIn());
        SiteClient.SiteStatus login = client.login("tester", "secret");
        assertTrue(login.loggedIn());
        assertEquals("tester", login.username());
        assertTrue(client.status(true).loggedIn());

        SiteClient second = new SiteClient(site.uri(), tempDir.resolve("site-session.json"));
        assertTrue(second.status(true).loggedIn());
        assertEquals("tester", second.status(true).username());
    }

    @Test
    void rejectsWrongPassword() {
        SiteException error = assertThrows(SiteException.class, () -> client.login("tester", "wrong"));
        assertEquals("账号或密码错误", error.getMessage());
        assertFalse(client.status(true).loggedIn());
    }

    @Test
    void uploadsMultipartAndPublishesAlbumPost() throws Exception {
        client.login("tester", "secret");
        String siteFile = client.uploadImage(new byte[]{1, 2, 3, 4}, "photo.png", "image/png");
        assertEquals("site-1.jpg", siteFile);
        assertEquals(1, site.multipartUploads.get());

        Map<String, String> captions = new LinkedHashMap<>();
        captions.put(siteFile, "海风很轻");
        client.publishPost("本批说明", List.of(siteFile), captions);

        assertEquals(List.of("site-1.jpg"), site.postImages);
        String text = site.postTexts.get(0);
        assertTrue(text.startsWith("[ALBUM:游戏摄影]\n"));
        assertTrue(text.contains("本批说明"));
        assertTrue(text.contains("[CAPS:{\"site-1.jpg\":\"海风很轻\"}]"));
    }

    @Test
    void fallsBackToChunkUpload() throws Exception {
        site.failMultipart = true;
        client.login("tester", "secret");

        String siteFile = client.uploadImage(new byte[400_000], "photo.png", "image/png");

        assertTrue(siteFile.startsWith("chunk-"));
        assertTrue(site.chunkUploads.get() >= 1);
        assertEquals(0, site.multipartUploads.get());
    }

    @Test
    void uploadRequiresLogin() {
        SiteException error = assertThrows(SiteException.class,
                () -> client.uploadImage(new byte[]{1}, "photo.png", "image/png"));
        assertEquals("LOGIN_REQUIRED", error.siteStatus());
    }

    @Test
    void expiredSessionIsReported() throws Exception {
        client.login("tester", "secret");
        site.expireSession = true;
        SiteClient.SiteStatus status = client.status(true);
        assertFalse(status.loggedIn());
        assertEquals("站点会话已过期，请重新登录", status.message());
    }

    @Test
    void corruptSessionFileStartsLoggedOut() throws Exception {
        Path cookieFile = tempDir.resolve("corrupt-session.json");
        Files.writeString(cookieFile, "{not valid json");

        SiteClient client = new SiteClient(site.uri(), cookieFile);

        assertFalse(client.status(true).loggedIn());
        assertTrue(Files.exists(tempDir.resolve("corrupt-session.json.corrupt")));
    }
}
