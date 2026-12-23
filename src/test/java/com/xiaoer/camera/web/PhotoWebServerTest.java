package com.xiaoer.camera.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhotoWebServerTest {
    @TempDir
    Path tempDir;

    private PhotoWebServer server;
    private String base;
    private String adminToken;
    private String displayToken;
    private final HttpClient http = HttpClient.newHttpClient();

    private static void writePng(Path file, int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(40, 120, 110));
        g.fillRect(0, 0, width, height);
        g.dispose();
        ImageIO.write(image, "png", file.toFile());
    }

    @BeforeEach
    void start() throws Exception {
        Path photos = tempDir.resolve("photos");
        Files.createDirectories(photos);
        writePng(photos.resolve("a.png"), 640, 360);
        writePng(photos.resolve("b.png"), 320, 180);
        server = new PhotoWebServer(photos);
        server.start();
        base = "http://127.0.0.1:" + server.port();
        adminToken = queryValue(server.managementUrl(false), "token");
        displayToken = queryValue(server.displayUrl(), "dtoken");
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    @Test
    void adminAndDisplayTokensAreSeparate() throws Exception {
        HttpResponse<String> noToken = get("/api/photos", null);
        HttpResponse<String> displayOnAdmin = get("/api/photos", displayToken);
        HttpResponse<String> adminOnDisplay = get("/api/display/photos", adminToken);
        HttpResponse<String> display = get("/api/display/photos", displayToken);
        HttpResponse<String> admin = get("/api/photos", adminToken);

        assertEquals(401, noToken.statusCode());
        assertEquals(401, displayOnAdmin.statusCode());
        assertEquals(401, adminOnDisplay.statusCode());
        assertEquals(200, display.statusCode());
        assertEquals(200, admin.statusCode());
        assertFalse(admin.headers().firstValue("Access-Control-Allow-Origin").isPresent());
    }

    @Test
    void acceptsHeaderTokensAndKeepsTrashedPhotosOffTheDisplay() throws Exception {
        HttpResponse<String> admin = getWithHeader("/api/photos", "X-Xiaoer-Token", adminToken);
        HttpResponse<String> display = getWithHeader("/api/display/photos",
                "X-Xiaoer-Display-Token", displayToken);
        assertEquals(200, admin.statusCode());
        assertEquals(200, display.statusCode());

        String id = URLEncoder.encode("a.png", StandardCharsets.UTF_8);
        assertEquals(200, getBytes("/api/display/photos/" + id + "/file?dtoken=" + displayToken).statusCode());
        assertEquals(200, getBytes("/api/display/photos/" + id + "/thumb?s=160&dtoken=" + displayToken).statusCode());

        assertEquals(200, post("/api/photos/delete", adminToken, ids("a.png")).statusCode());
        assertEquals(404, getBytes("/api/display/photos/" + id + "/file?dtoken=" + displayToken).statusCode());
        assertEquals(404, getBytes("/api/display/photos/" + id + "/thumb?dtoken=" + displayToken).statusCode());
    }

    @Test
    void listsFilesAndSavesCaptionAndFavorite() throws Exception {
        JsonObject list = json(get("/api/photos", adminToken));
        assertEquals(2, list.getAsJsonArray("photos").size());

        JsonObject update = new JsonObject();
        update.addProperty("caption", "风从海上来");
        update.addProperty("favorite", true);
        HttpResponse<String> response = post("/api/photos/a.png/update", adminToken, update);
        assertEquals(200, response.statusCode());
        JsonObject photo = json(response).getAsJsonObject("photo");
        assertEquals("风从海上来", photo.get("caption").getAsString());
        assertTrue(photo.get("favorite").getAsBoolean());
    }

    @Test
    void trashRestoreAndPermanentDelete() throws Exception {
        Files.writeString(tempDir.resolve("photos").resolve("a.png.json"),
                "{\"serverName\":\"Secret Server\",\"x\":1.5,\"y\":2.5,\"z\":3.5}");
        HttpResponse<String> delete = post("/api/photos/delete", adminToken, ids("a.png"));
        assertEquals(200, delete.statusCode());

        JsonObject afterDelete = json(get("/api/photos", adminToken));
        assertTrue(findPhoto(afterDelete, "a.png").get("trashed").getAsBoolean());
        JsonObject display = json(get("/api/display/photos", displayToken));
        assertEquals(1, display.getAsJsonArray("photos").size());

        assertEquals(200, post("/api/photos/restore", adminToken, ids("a.png")).statusCode());
        assertFalse(findPhoto(json(get("/api/photos", adminToken)), "a.png").get("trashed").getAsBoolean());

        assertEquals(200, post("/api/photos/permanent-delete", adminToken, ids("a.png")).statusCode());
        assertFalse(Files.exists(tempDir.resolve("photos").resolve("a.png")));
        assertFalse(Files.exists(tempDir.resolve("photos").resolve("a.png.json")));
    }

    @Test
    void servesOriginalAndThumbnailWithToken() throws Exception {
        String id = URLEncoder.encode("a.png", StandardCharsets.UTF_8);
        HttpResponse<byte[]> original = getBytes("/api/photos/" + id + "/file?token=" + adminToken);
        HttpResponse<byte[]> thumb = getBytes("/api/photos/" + id + "/thumb?s=160&token=" + adminToken);

        assertEquals(200, original.statusCode());
        assertEquals("image/png", original.headers().firstValue("Content-Type").orElse(""));
        assertTrue(original.body().length > 100);
        assertEquals(200, thumb.statusCode());
        assertEquals("image/jpeg", thumb.headers().firstValue("Content-Type").orElse(""));
        assertTrue(thumb.body().length > 100);
        assertEquals(401, getBytes("/api/photos/" + id + "/file").statusCode());
    }

    @Test
    void rejectsTraversalAndRemovedRemoteEndpoints() throws Exception {
        HttpResponse<String> traversal = get("/api/photos/..%2Fsecret.png/file?token=" + adminToken, null);
        assertEquals(404, traversal.statusCode());
        assertEquals(404, post("/api/site/upload", adminToken, new JsonObject()).statusCode());
        assertEquals(404, post("/api/site/login", adminToken, new JsonObject()).statusCode());
        assertEquals(404, get("/api/site/status", adminToken).statusCode());
    }

    @Test
    void metadataIsVisibleToTheManagerButNeverToTheDisplay() throws Exception {
        Files.writeString(tempDir.resolve("photos").resolve("a.png.json"),
                "{\"schemaVersion\":1,\"playerName\":\"Alice\",\"serverName\":\"Secret Server\","
                        + "\"dimension\":\"minecraft:overworld\",\"x\":1.5,\"y\":2.5,\"z\":3.5,"
                        + "\"weather\":\"rain\",\"fov\":70.0,\"width\":640,\"height\":360,"
                        + "\"shaderPack\":\"Test Shader\"}");

        JsonObject management = json(get("/api/photos", adminToken));
        JsonObject managedPhoto = findPhoto(management, "a.png");
        JsonObject metadata = managedPhoto.getAsJsonObject("metadata");
        assertEquals("Alice", metadata.get("playerName").getAsString());
        assertEquals("Secret Server", metadata.get("serverName").getAsString());
        assertEquals(1.5, metadata.get("x").getAsDouble());

        JsonObject display = json(get("/api/display/photos", displayToken));
        JsonObject displayPhoto = findPhoto(display, "a.png");
        assertFalse(displayPhoto.has("metadata"));
        assertFalse(displayPhoto.has("serverName"));
        assertFalse(displayPhoto.has("x"));
    }

    @Test
    void copyEndpointRequiresAdminTokenAndExistingPhoto() throws Exception {
        assertEquals(401, post("/api/photos/a.png/copy", displayToken, new JsonObject()).statusCode());
        assertEquals(404, post("/api/photos/missing.png/copy", adminToken, new JsonObject()).statusCode());
    }

    @Test
    void closeRequestCanBeConsumedOnce() throws Exception {
        assertFalse(server.consumeCloseRequest());
        assertEquals(200, post("/api/ui/close", adminToken, new JsonObject()).statusCode());
        assertTrue(server.consumeCloseRequest());
        assertFalse(server.consumeCloseRequest());
    }

    private static String queryValue(String url, String name) {
        String query = URI.create(url).getRawQuery();
        for (String part : query.split("&")) {
            String[] pair = part.split("=", 2);
            if (pair.length == 2 && pair[0].equals(name)) {
                return java.net.URLDecoder.decode(pair[1], StandardCharsets.UTF_8);
            }
        }
        throw new IllegalStateException("missing " + name);
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        String url = base + path;
        if (token != null && !path.contains("token=")) {
            String name = path.startsWith("/api/display/") ? "dtoken" : "token";
            url += (path.contains("?") ? "&" : "?") + name + "=" + token;
        }
        return http.send(HttpRequest.newBuilder(URI.create(url)).GET().build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<byte[]> getBytes(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
    }

    private HttpResponse<String> post(String path, String token, JsonObject body) throws Exception {
        String url = base + path + "?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        return http.send(HttpRequest.newBuilder(URI.create(url))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                        .build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> getWithHeader(String path, String header, String token) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(base + path))
                        .header(header, token)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static JsonObject json(HttpResponse<String> response) {
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private static JsonObject ids(String... values) {
        JsonObject object = new JsonObject();
        object.add("ids", array(values));
        return object;
    }

    private static JsonArray array(String... values) {
        JsonArray array = new JsonArray();
        for (String value : values) {
            array.add(value);
        }
        return array;
    }

    private static JsonObject findPhoto(JsonObject list, String id) {
        for (var element : list.getAsJsonArray("photos")) {
            JsonObject photo = element.getAsJsonObject();
            if (photo.get("id").getAsString().equals(id)) {
                return photo;
            }
        }
        throw new AssertionError("photo not found: " + id);
    }
}
