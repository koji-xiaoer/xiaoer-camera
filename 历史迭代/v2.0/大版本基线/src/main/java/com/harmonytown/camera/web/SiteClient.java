package com.harmonytown.camera.web;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Small client for the HarmonyTown site API. It only stores the site's session
 * cookies, never the account password.
 */
public final class SiteClient {
    private static final Gson GSON = new GsonBuilder().create();
    private static final String ALBUM = "游戏摄影";
    private static final String USER_AGENT = "HarmonyCamera/1.0";

    private final URI baseUri;
    private final Path cookieFile;
    private final CookieManager cookies;
    private final HttpClient http;
    private final Object lock = new Object();

    private boolean cacheValid;
    private boolean cachedLoggedIn;
    private String cachedUsername = "";
    private String cachedMessage = "";
    private long cacheTime;

    public SiteClient(URI baseUri, Path cookieFile) throws IOException {
        String base = baseUri.toString();
        this.baseUri = URI.create(base.endsWith("/") ? base.substring(0, base.length() - 1) : base);
        this.cookieFile = cookieFile;
        this.cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        this.http = HttpClient.newBuilder()
                .cookieHandler(cookies)
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        loadCookies();
    }

    public URI baseUri() {
        return baseUri;
    }

    public SiteStatus status(boolean force) {
        synchronized (lock) {
            long now = System.currentTimeMillis();
            if (!force && cacheValid && now - cacheTime < 20_000L) {
                return new SiteStatus(cachedLoggedIn, cachedUsername, cachedMessage);
            }
            if (cookies.getCookieStore().getCookies().isEmpty()) {
                cacheValid = true;
                cacheTime = now;
                cachedLoggedIn = false;
                cachedUsername = "";
                cachedMessage = "";
                return new SiteStatus(false, "", "");
            }
            try {
                HttpResponse<String> response = sendGet("/api/session_check");
                JsonObject json = parseJson(response);
                String status = string(json, "status");
                if (response.statusCode() == 200 && "OK".equals(status)) {
                    cachedLoggedIn = true;
                    cachedUsername = string(json, "player");
                    cachedMessage = "";
                } else {
                    cachedLoggedIn = false;
                    cachedUsername = "";
                    cachedMessage = ("EXPIRED".equals(status) || "SESSION_EXPIRED".equals(status) || "LOGIN_REQUIRED".equals(status))
                            ? "站点会话已过期，请重新登录" : string(json, "msg");
                }
            } catch (Exception e) {
                cachedLoggedIn = false;
                cachedUsername = "";
                cachedMessage = "无法连接网站：" + shortMessage(e);
            }
            cacheValid = true;
            cacheTime = now;
            return new SiteStatus(cachedLoggedIn, cachedUsername, cachedMessage);
        }
    }

    public SiteStatus login(String username, String password) throws IOException, SiteException {
        synchronized (lock) {
            cookies.getCookieStore().removeAll();
            JsonObject body = new JsonObject();
            body.addProperty("username", username);
            body.addProperty("password", password);
            HttpResponse<String> response = sendJson("/api/player_login", body);
            JsonObject json = parseJson(response);
            if (response.statusCode() != 200 || !"SUCCESS".equals(string(json, "status"))) {
                throw new SiteException(response.statusCode(), string(json, "status"),
                        friendlyError(string(json, "msg"), "登录失败"));
            }
            cachedLoggedIn = true;
            cachedUsername = stringOr(json, "username", username);
            cachedMessage = "";
            cacheValid = true;
            cacheTime = System.currentTimeMillis();
            saveCookies();
            return new SiteStatus(true, cachedUsername, "");
        }
    }

    public void logout() {
        synchronized (lock) {
            try {
                if (!cookies.getCookieStore().getCookies().isEmpty()) {
                    sendJson("/api/player_logout", new JsonObject());
                }
            } catch (Exception ignored) {
                // Local logout should still succeed if the site is unreachable.
            }
            cookies.getCookieStore().removeAll();
            cacheValid = true;
            cacheTime = System.currentTimeMillis();
            cachedLoggedIn = false;
            cachedUsername = "";
            cachedMessage = "";
            try {
                Files.deleteIfExists(cookieFile);
            } catch (IOException ignored) {
            }
        }
    }

    public String uploadImage(byte[] data, String filename, String contentType) throws IOException, SiteException {
        synchronized (lock) {
            ensureSession();
            try {
                return uploadMultipart(data, filename, contentType);
            } catch (SiteException | IOException e) {
                return uploadChunked(data, filename);
            }
        }
    }

    public void publishPost(String note, List<String> images, Map<String, String> captions)
            throws IOException, SiteException {
        synchronized (lock) {
            ensureSession();
            String body = note == null ? "" : note.trim();
            if (captions != null && !captions.isEmpty()) {
                if (!body.isEmpty()) {
                    body += "\n";
                }
                body += "[CAPS:" + GSON.toJson(captions) + "]";
            }
            String text = "[ALBUM:" + ALBUM + "]\n" + body;
            JsonObject payload = new JsonObject();
            payload.addProperty("text", text);
            payload.add("images", GSON.toJsonTree(images));
            payload.addProperty("section", "");
            HttpResponse<String> response = sendJson("/api/isles/post", payload);
            JsonObject json = parseJson(response);
            if (response.statusCode() != 200 || !"SUCCESS".equals(string(json, "status"))) {
                throw new SiteException(response.statusCode(), string(json, "status"),
                        friendlyError(string(json, "msg"), "发布失败"));
            }
        }
    }

    private String uploadMultipart(byte[] data, String filename, String contentType) throws IOException, SiteException {
        String boundary = "----HarmonyCamera" + UUID.randomUUID().toString().replace("-", "");
        String safeName = filename == null || filename.isBlank() ? "photo.jpg" : filename.replace("\"", "_");
        byte[] start = ("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"image\"; filename=\"" + safeName + "\"\r\n"
                + "Content-Type: " + (contentType == null ? "application/octet-stream" : contentType) + "\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8);
        byte[] end = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[start.length + data.length + end.length];
        System.arraycopy(start, 0, body, 0, start.length);
        System.arraycopy(data, 0, body, start.length, data.length);
        System.arraycopy(end, 0, body, start.length + data.length, end.length);

        HttpRequest request = requestBuilder("/api/isles/upload_media")
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        HttpResponse<String> response = send(request);
        JsonObject json = parseJson(response);
        if (response.statusCode() != 200 || !"SUCCESS".equals(string(json, "status"))
                || string(json, "filename").isBlank()) {
            throw new SiteException(response.statusCode(), string(json, "status"),
                    friendlyError(string(json, "msg"), "图片上传失败"));
        }
        return string(json, "filename");
    }

    private String uploadChunked(byte[] data, String filename) throws IOException, SiteException {
        String ext = extension(filename);
        String encoded = Base64.getEncoder().encodeToString(data);
        int chunkSize = 350 * 1024;
        int total = Math.max(1, (encoded.length() + chunkSize - 1) / chunkSize);
        String uploadId = "hc_" + Long.toString(System.currentTimeMillis(), 36) + "_" + UUID.randomUUID().toString().substring(0, 8);
        String lastFilename = "";

        for (int index = 0; index < total; index++) {
            JsonObject chunk = new JsonObject();
            chunk.addProperty("upload_id", uploadId);
            chunk.addProperty("index", index);
            chunk.addProperty("total", total);
            chunk.addProperty("ext", ext);
            int from = index * chunkSize;
            int to = Math.min(encoded.length(), from + chunkSize);
            chunk.addProperty("data", encoded.substring(from, to));
            chunk.addProperty("is_bg", false);

            HttpResponse<String> response = sendJson("/api/isles/upload_media_chunk", chunk);
            JsonObject json = parseJson(response);
            String status = string(json, "status");
            if (response.statusCode() != 200 || (!"PARTIAL".equals(status) && !"SUCCESS".equals(status))) {
                throw new SiteException(response.statusCode(), status,
                        friendlyError(string(json, "msg"), "分片上传失败"));
            }
            if ("SUCCESS".equals(status)) {
                lastFilename = string(json, "filename");
            }
        }
        if (lastFilename.isBlank()) {
            throw new SiteException(500, "ERROR", "分片上传没有返回文件名");
        }
        return lastFilename;
    }

    private void ensureSession() throws IOException, SiteException {
        SiteStatus status = status(true);
        if (!status.loggedIn()) {
            throw new SiteException(401, "LOGIN_REQUIRED",
                    status.message() == null || status.message().isBlank() ? "请先登录网站" : status.message());
        }
    }

    private HttpRequest.Builder requestBuilder(String path) {
        return HttpRequest.newBuilder(baseUri.resolve(path))
                .timeout(Duration.ofSeconds(120))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json");
    }

    private HttpResponse<String> sendGet(String path) throws IOException {
        return send(requestBuilder(path).GET().build());
    }

    private HttpResponse<String> sendJson(String path, JsonObject payload) throws IOException {
        HttpRequest request = requestBuilder(path)
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(payload), StandardCharsets.UTF_8))
                .build();
        return send(request);
    }

    private HttpResponse<String> send(HttpRequest request) throws IOException {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("请求被中断", e);
        }
    }

    private static JsonObject parseJson(HttpResponse<String> response) throws SiteException {
        try {
            String body = response.body();
            if (body == null || body.isBlank()) {
                throw new SiteException(response.statusCode(), "ERROR", "站点返回了空内容");
            }
            return JsonParser.parseString(body).getAsJsonObject();
        } catch (JsonSyntaxException | IllegalStateException e) {
            throw new SiteException(response.statusCode(), "ERROR", "站点返回了无法识别的数据", e);
        }
    }

    private static String string(JsonObject json, String name) {
        return stringOr(json, name, "");
    }

    private static String stringOr(JsonObject json, String name, String fallback) {
        if (json == null || !json.has(name) || json.get(name).isJsonNull()) {
            return fallback;
        }
        try {
            String value = json.get(name).getAsString();
            return value == null ? fallback : value;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String extension(String filename) {
        String name = filename == null ? "" : filename.toLowerCase();
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot + 1 < name.length()) {
            return name.substring(dot + 1).replaceAll("[^a-z0-9]", "");
        }
        return "jpg";
    }

    private static String friendlyError(String msg, String fallback) {
        return msg == null || msg.isBlank() ? fallback : msg;
    }

    private static String shortMessage(Exception e) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            return e.getClass().getSimpleName();
        }
        return message.length() > 120 ? message.substring(0, 120) : message;
    }

    private void loadCookies() throws IOException {
        if (!Files.isRegularFile(cookieFile)) {
            return;
        }
        try {
            String json = Files.readString(cookieFile, StandardCharsets.UTF_8);
            CookieFile data = GSON.fromJson(json, CookieFile.class);
            if (data == null || data.cookies == null) {
                return;
            }
            for (StoredCookie stored : data.cookies) {
                if (stored == null || stored.name == null || stored.value == null) {
                    continue;
                }
                HttpCookie cookie = new HttpCookie(stored.name, stored.value);
                if (stored.domain != null && !stored.domain.isBlank()) {
                    cookie.setDomain(stored.domain);
                }
                cookie.setPath(stored.path == null || stored.path.isBlank() ? "/" : stored.path);
                cookie.setMaxAge(stored.maxAge);
                cookie.setSecure(stored.secure);
                cookie.setHttpOnly(stored.httpOnly);
                // HttpCookie defaults to version 1, which makes CookieManager quote
                // values and add RFC 2965 attributes. The site expects a v0
                // "session=..." cookie after the session file is reloaded.
                cookie.setVersion(0);
                cookies.getCookieStore().add(baseUri, cookie);
            }
        } catch (Exception e) {
            // A bad session file (for example after a crash during a write) must
            // never prevent the local photo manager from opening. Keep the bad
            // file for diagnosis and start logged out.
            cookies.getCookieStore().removeAll();
            try {
                Files.move(cookieFile, cookieFile.resolveSibling(cookieFile.getFileName() + ".corrupt"),
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception ignored) {
            }
        }
    }

    private void saveCookies() throws IOException {
        Path parent = cookieFile.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        CookieFile data = new CookieFile();
        data.cookies = new ArrayList<>();
        for (HttpCookie cookie : cookies.getCookieStore().getCookies()) {
            StoredCookie stored = new StoredCookie();
            stored.name = cookie.getName();
            stored.value = cookie.getValue();
            stored.domain = cookie.getDomain();
            stored.path = cookie.getPath();
            stored.maxAge = cookie.getMaxAge();
            stored.secure = cookie.getSecure();
            stored.httpOnly = cookie.isHttpOnly();
            data.cookies.add(stored);
        }
        Path temp = cookieFile.resolveSibling(cookieFile.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            Files.writeString(temp, GSON.toJson(data), StandardCharsets.UTF_8);
            try {
                Files.setPosixFilePermissions(temp, EnumSet.of(
                        PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
            } catch (UnsupportedOperationException | IOException ignored) {
                // Windows and some filesystems do not have POSIX permissions.
            }
            try {
                Files.move(temp, cookieFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, cookieFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public record SiteStatus(boolean loggedIn, String username, String message) {
    }

    private static final class CookieFile {
        List<StoredCookie> cookies;
    }

    private static final class StoredCookie {
        String name;
        String value;
        String domain;
        String path;
        long maxAge;
        boolean secure;
        boolean httpOnly;
    }
}
