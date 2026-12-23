package com.harmonytown.camera.web;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.harmonytown.camera.photo.PhotoLibrary;
import com.harmonytown.camera.photo.PhotoRecord;
import com.harmonytown.camera.photo.ThumbnailService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.awt.Desktop;
import java.awt.AWTError;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.imageio.ImageIO;

/**
 * Loopback-only HTTP server for the photo manager and the read-only display
 * page. This class deliberately does not depend on Minecraft so it can be
 * driven by standalone tests.
 */
public final class PhotoWebServer implements AutoCloseable {
    private static final Gson GSON = new GsonBuilder().serializeNulls().create();
    private static final int MAX_JSON_BODY = 1_000_000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> STATIC_FILES = Set.of(
            "index.html", "display.html", "app.js", "display.js", "styles.css"
    );
    private static final Map<String, String> MIME = Map.of(
            ".html", "text/html; charset=utf-8",
            ".css", "text/css; charset=utf-8",
            ".js", "text/javascript; charset=utf-8",
            ".png", "image/png",
            ".jpg", "image/jpeg",
            ".jpeg", "image/jpeg"
    );

    private final PhotoLibrary library;
    private final ThumbnailService thumbnails;
    private final String adminToken = token();
    private final String displayToken = token();
    private final AtomicBoolean closeRequested = new AtomicBoolean(false);
    private HttpServer server;
    private ExecutorService executor;
    private int port;
    private Thread shutdownHook;

    public PhotoWebServer(Path photoRoot) throws IOException {
        this.library = new PhotoLibrary(photoRoot);
        this.thumbnails = new ThumbnailService(library);
    }

    public synchronized void start() throws IOException {
        if (server != null) {
            return;
        }
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        executor = Executors.newFixedThreadPool(4, runnable -> {
            Thread thread = new Thread(runnable, "harmonycamera-web");
            thread.setDaemon(true);
            return thread;
        });
        server.setExecutor(executor);
        server.start();
        port = server.getAddress().getPort();
        shutdownHook = new Thread(this::stop, "harmonycamera-web-stop");
        Runtime.getRuntime().addShutdownHook(shutdownHook);
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        if (shutdownHook != null) {
            try {
                Runtime.getRuntime().removeShutdownHook(shutdownHook);
            } catch (IllegalStateException ignored) {
                // JVM is already shutting down.
            }
            shutdownHook = null;
        }
    }

    @Override
    public void close() {
        stop();
    }

    public int port() {
        return port;
    }

    public PhotoLibrary library() {
        return library;
    }

    public String managementUrl(boolean embed) {
        return "http://127.0.0.1:" + port + "/index.html?token=" + adminToken
                + (embed ? "&embed=1" : "");
    }

    public String displayUrl() {
        return "http://127.0.0.1:" + port + "/display.html?dtoken=" + displayToken;
    }

    public boolean consumeCloseRequest() {
        return closeRequested.getAndSet(false);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();

            if (isStatic(path)) {
                serveStatic(exchange, path);
                return;
            }
            if (path.startsWith("/api/")) {
                if (!path.startsWith("/api/display/")) {
                    requireToken(exchange, false);
                } else {
                    requireToken(exchange, true);
                }
                dispatchApi(exchange, path, method);
                return;
            }
            respondError(exchange, 404, "Not found");
        } catch (HttpError e) {
            respondError(exchange, e.status, e.getMessage());
        } catch (IllegalArgumentException e) {
            respondError(exchange, 400, e.getMessage());
        } catch (Exception e) {
            respondError(exchange, 500, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
    }

    private boolean isStatic(String path) {
        if (path.equals("/") || path.equals("/favicon.ico")) {
            return true;
        }
        String name = path.startsWith("/") ? path.substring(1) : path;
        return STATIC_FILES.contains(name);
    }

    private void serveStatic(HttpExchange exchange, String path) throws IOException {
        if (path.equals("/favicon.ico")) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }
        String name = path.equals("/") ? "index.html" : path.substring(1);
        InputStream in = PhotoWebServer.class.getResourceAsStream("/web/" + name);
        if (in == null) {
            respondError(exchange, 404, "Missing web asset");
            return;
        }
        byte[] bytes;
        try (in) {
            bytes = in.readAllBytes();
        }
        exchange.getResponseHeaders().set("Content-Type", MIME.getOrDefault(extension(name), "application/octet-stream"));
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private void dispatchApi(HttpExchange exchange, String path, String method) throws Exception {
        if (path.equals("/api/photos") && method.equals("GET")) {
            library.refresh();
            JsonObject out = new JsonObject();
            out.addProperty("status", "SUCCESS");
            out.add("photos", GSON.toJsonTree(library.list()));
            respondJson(exchange, 200, out);
            return;
        }
        if (path.equals("/api/display/photos") && method.equals("GET")) {
            library.refresh();
            JsonArray visible = new JsonArray();
            for (PhotoRecord record : library.list()) {
                if (!record.trashed) {
                    // The display token is intended for screens; never expose
                    // local metadata (position, server, player, shader) there.
                    JsonObject safe = new JsonObject();
                    safe.addProperty("id", record.id);
                    safe.addProperty("createdAt", record.createdAt);
                    safe.addProperty("caption", record.caption == null ? "" : record.caption);
                    visible.add(safe);
                }
            }
            JsonObject out = new JsonObject();
            out.addProperty("status", "SUCCESS");
            out.add("photos", visible);
            respondJson(exchange, 200, out);
            return;
        }
        if (path.equals("/api/photos/delete") && method.equals("POST")) {
            List<String> ids = stringList(readJson(exchange).get("ids"));
            List<String> changed = library.deleteToTrash(ids);
            JsonObject out = new JsonObject();
            out.addProperty("status", "SUCCESS");
            out.addProperty("changed", changed.size());
            respondJson(exchange, 200, out);
            return;
        }
        if (path.equals("/api/photos/restore") && method.equals("POST")) {
            List<String> ids = stringList(readJson(exchange).get("ids"));
            List<String> changed = library.restore(ids);
            JsonObject out = new JsonObject();
            out.addProperty("status", "SUCCESS");
            out.addProperty("changed", changed.size());
            respondJson(exchange, 200, out);
            return;
        }
        if (path.equals("/api/photos/permanent-delete") && method.equals("POST")) {
            List<String> ids = stringList(readJson(exchange).get("ids"));
            int changed = library.permanentDelete(ids);
            JsonObject out = new JsonObject();
            out.addProperty("status", "SUCCESS");
            out.addProperty("deleted", changed);
            respondJson(exchange, 200, out);
            return;
        }
        if (path.equals("/api/photos/empty-trash") && method.equals("POST")) {
            int deleted = library.emptyTrash();
            JsonObject out = new JsonObject();
            out.addProperty("status", "SUCCESS");
            out.addProperty("deleted", deleted);
            respondJson(exchange, 200, out);
            return;
        }
        if (path.equals("/api/display-url") && method.equals("GET")) {
            JsonObject out = new JsonObject();
            out.addProperty("status", "SUCCESS");
            out.addProperty("url", displayUrl());
            respondJson(exchange, 200, out);
            return;
        }
        if (path.equals("/api/open-folder") && method.equals("POST")) {
            openFolder();
            respondStatus(exchange, "已打开照片文件夹");
            return;
        }
        if (path.equals("/api/ui/close") && method.equals("POST")) {
            closeRequested.set(true);
            respondStatus(exchange, "已请求关闭管理页");
            return;
        }

        String photoPrefix = path.startsWith("/api/display/photos/") ? "/api/display/photos/" : "/api/photos/";
        if (path.startsWith(photoPrefix)) {
            handlePhotoResource(exchange, path.substring(photoPrefix.length()), method,
                    photoPrefix.startsWith("/api/display/"));
            return;
        }
        throw new HttpError(404, "Not found");
    }

    private void handlePhotoResource(HttpExchange exchange, String rest, String method, boolean display)
            throws Exception {
        if (rest.endsWith("/file") && method.equals("GET")) {
            String id = rest.substring(0, rest.length() - 5);
            PhotoRecord record = visibleRecord(id, display);
            if (record == null) {
                throw new HttpError(404, "照片不存在");
            }
            Path file = library.fileOf(record.id);
            serveFile(exchange, Files.readAllBytes(file), mimeFor(record.id));
            return;
        }
        if (rest.endsWith("/thumb") && method.equals("GET")) {
            String id = rest.substring(0, rest.length() - 6);
            PhotoRecord record = visibleRecord(id, display);
            if (record == null) {
                throw new HttpError(404, "照片不存在");
            }
            int size = parseSize(queryParameter(exchange.getRequestURI(), "s", "480"));
            byte[] bytes = thumbnails.thumbnail(record.id, size);
            serveFile(exchange, bytes, "image/jpeg");
            return;
        }
        if (!display && rest.endsWith("/copy") && method.equals("POST")) {
            String id = rest.substring(0, rest.length() - 5);
            PhotoRecord record = library.find(id);
            if (record == null) {
                throw new HttpError(404, "照片不存在");
            }
            copyToSystemClipboard(library.fileOf(record.id));
            respondStatus(exchange, "照片已复制到剪贴板");
            return;
        }
        if (!display && rest.endsWith("/update") && method.equals("POST")) {
            String id = rest.substring(0, rest.length() - 7);
            PhotoRecord record = library.find(id);
            if (record == null) {
                throw new HttpError(404, "照片不存在");
            }
            JsonObject body = readJson(exchange);
            final String caption = body.has("caption") ? string(body, "caption") : null;
            final Boolean favorite = body.has("favorite") ? body.get("favorite").getAsBoolean() : null;
            if (caption != null && caption.length() > 200) {
                throw new HttpError(400, "寄语不能超过 200 个字符");
            }
            PhotoRecord updated = library.update(id, r -> {
                if (caption != null) {
                    r.caption = caption;
                }
                if (favorite != null) {
                    r.favorite = favorite;
                }
            });
            JsonObject out = new JsonObject();
            out.addProperty("status", "SUCCESS");
            out.add("photo", GSON.toJsonTree(updated));
            respondJson(exchange, 200, out);
            return;
        }
        throw new HttpError(404, "Not found");
    }

    private void copyToSystemClipboard(Path file) throws IOException {
        if (GraphicsEnvironment.isHeadless()) {
            throw new IOException("当前环境不支持系统剪贴板");
        }
        BufferedImage image = ImageIO.read(file.toFile());
        if (image == null) {
            throw new IOException("图片无法读取");
        }
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new ImageTransferable(image), null);
        } catch (RuntimeException | AWTError | LinkageError e) {
            throw new IOException(e.getMessage() == null ? "系统剪贴板不可用" : e.getMessage(), e);
        }
    }

    private PhotoRecord visibleRecord(String id, boolean display) {
        PhotoRecord record = library.find(id);
        if (record == null) {
            return null;
        }
        if (display && record.trashed) {
            return null;
        }
        return record;
    }

    private void openFolder() throws IOException {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            throw new IOException("当前环境无法打开文件夹");
        }
        Desktop.getDesktop().open(library.root().toFile());
    }

    private static final class ImageTransferable implements Transferable {
        private static final DataFlavor[] FLAVORS = {DataFlavor.imageFlavor};
        private final Image image;

        private ImageTransferable(Image image) {
            this.image = image;
        }

        @Override
        public DataFlavor[] getTransferDataFlavors() {
            return FLAVORS.clone();
        }

        @Override
        public boolean isDataFlavorSupported(DataFlavor flavor) {
            return DataFlavor.imageFlavor.equals(flavor);
        }

        @Override
        public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(flavor)) {
                throw new UnsupportedFlavorException(flavor);
            }
            return image;
        }
    }

    private void requireToken(HttpExchange exchange, boolean display) throws HttpError {
        String token = display ? queryParameter(exchange.getRequestURI(), "dtoken", null) : queryParameter(exchange.getRequestURI(), "token", null);
        if (token == null && !display) {
            token = exchange.getRequestHeaders().getFirst("X-HC-Token");
        }
        if (token == null && display) {
            token = exchange.getRequestHeaders().getFirst("X-HC-Display-Token");
        }
        String expected = display ? displayToken : adminToken;
        if (token == null || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
            throw new HttpError(401, "会话令牌无效，请从游戏内重新打开管理页");
        }
    }

    private JsonObject readJson(HttpExchange exchange) throws IOException {
        int length = 0;
        String header = exchange.getRequestHeaders().getFirst("Content-Length");
        if (header != null) {
            try {
                length = Integer.parseInt(header);
            } catch (NumberFormatException ignored) {
            }
        }
        if (length > MAX_JSON_BODY) {
            throw new IOException("请求体过大");
        }
        byte[] bytes = exchange.getRequestBody().readNBytes(MAX_JSON_BODY + 1);
        if (bytes.length > MAX_JSON_BODY) {
            throw new IOException("请求体过大");
        }
        if (bytes.length == 0) {
            return new JsonObject();
        }
        try {
            JsonElement element = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            if (!element.isJsonObject()) {
                throw new IOException("请求数据格式错误");
            }
            return element.getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IOException("请求数据格式错误", e);
        }
    }

    private static List<String> stringList(JsonElement element) {
        List<String> out = new ArrayList<>();
        if (element == null || !element.isJsonArray()) {
            return out;
        }
        JsonArray array = element.getAsJsonArray();
        for (JsonElement item : array) {
            if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
                out.add(item.getAsString());
            }
        }
        return out;
    }

    private static String string(JsonObject object, String name) {
        if (object == null || !object.has(name) || object.get(name).isJsonNull()) {
            return "";
        }
        try {
            return object.get(name).getAsString();
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static void respondStatus(HttpExchange exchange, String message) throws IOException {
        JsonObject out = new JsonObject();
        out.addProperty("status", "SUCCESS");
        out.addProperty("msg", message);
        respondJson(exchange, 200, out);
    }

    private static void respondJson(HttpExchange exchange, int status, JsonElement body) throws IOException {
        byte[] bytes = GSON.toJson(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static void respondError(HttpExchange exchange, int status, String message) throws IOException {
        JsonObject out = new JsonObject();
        out.addProperty("status", "ERROR");
        out.addProperty("msg", message == null ? "请求失败" : message);
        respondJson(exchange, status, out);
    }

    private static void serveFile(HttpExchange exchange, byte[] bytes, String contentType) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static String queryParameter(URI uri, String name, String fallback) {
        String query = uri.getRawQuery();
        if (query == null || query.isEmpty()) {
            return fallback;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            String value = eq < 0 ? "" : pair.substring(eq + 1);
            if (URLDecoder.decode(key, StandardCharsets.UTF_8).equals(name)) {
                return URLDecoder.decode(value, StandardCharsets.UTF_8);
            }
        }
        return fallback;
    }

    private static int parseSize(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 480;
        }
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot).toLowerCase(Locale.ROOT);
    }

    private static String mimeFor(String name) {
        return MIME.getOrDefault(extension(name), "application/octet-stream");
    }

    private static String token() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static final class HttpError extends Exception {
        private final int status;

        private HttpError(int status, String message) {
            super(message);
            this.status = status;
        }
    }
}
