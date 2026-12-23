package com.harmonytown.camera.web;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

final class MockSiteServer implements AutoCloseable {
    private final HttpServer server;
    private final String session = "mock-session";
    final AtomicInteger multipartUploads = new AtomicInteger();
    final AtomicInteger chunkUploads = new AtomicInteger();
    final List<String> postTexts = new CopyOnWriteArrayList<>();
    final List<String> postImages = new CopyOnWriteArrayList<>();
    volatile boolean failMultipart;
    volatile boolean expireSession;
    volatile boolean failPost;
    /** Fail all uploads (multipart and chunk) once this many multipart images succeeded. */
    volatile int failUploadsAfter = -1;

    MockSiteServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    URI uri() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        try {
            switch (path) {
                case "/api/player_login" -> login(exchange);
                case "/api/player_logout" -> respond(exchange, 200, "{\"status\":\"SUCCESS\"}");
                case "/api/session_check" -> sessionCheck(exchange);
                case "/api/isles/upload_media" -> uploadMedia(exchange);
                case "/api/isles/upload_media_chunk" -> uploadChunk(exchange);
                case "/api/isles/post" -> post(exchange);
                default -> respond(exchange, 404, "{\"status\":\"ERROR\",\"msg\":\"not found\"}");
            }
        } catch (Exception e) {
            respond(exchange, 500, "{\"status\":\"ERROR\",\"msg\":\"" + e.getClass().getSimpleName() + "\"}");
        }
    }

    private void login(HttpExchange exchange) throws IOException {
        JsonObject body = JsonParser.parseString(readBody(exchange)).getAsJsonObject();
        String username = body.has("username") ? body.get("username").getAsString() : "";
        String password = body.has("password") ? body.get("password").getAsString() : "";
        if ("tester".equals(username) && "secret".equals(password)) {
            exchange.getResponseHeaders().add("Set-Cookie", "session=" + session + "; Path=/; HttpOnly");
            respond(exchange, 200, "{\"status\":\"SUCCESS\",\"username\":\"tester\"}");
        } else {
            respond(exchange, 200, "{\"status\":\"ERROR\",\"msg\":\"账号或密码错误\"}");
        }
    }

    private void sessionCheck(HttpExchange exchange) throws IOException {
        if (!expireSession && hasSession(exchange)) {
            respond(exchange, 200, "{\"status\":\"OK\",\"player\":\"tester\"}");
        } else {
            respond(exchange, 200, "{\"status\":\"EXPIRED\"}");
        }
    }

    private void uploadMedia(HttpExchange exchange) throws IOException {
        byte[] body = exchange.getRequestBody().readAllBytes();
        if (failUploadsAfter >= 0 && multipartUploads.get() >= failUploadsAfter) {
            respond(exchange, 500, "{\"status\":\"ERROR\",\"msg\":\"upload failed\"}");
            return;
        }
        if (failMultipart) {
            respond(exchange, 500, "{\"status\":\"ERROR\",\"msg\":\"multipart failed\"}");
            return;
        }
        if (!hasSession(exchange)) {
            respond(exchange, 401, "{\"status\":\"LOGIN_REQUIRED\",\"msg\":\"login required\"}");
            return;
        }
        if (body.length == 0) {
            respond(exchange, 400, "{\"status\":\"ERROR\",\"msg\":\"empty upload\"}");
            return;
        }
        int n = multipartUploads.incrementAndGet();
        respond(exchange, 200, "{\"status\":\"SUCCESS\",\"filename\":\"site-" + n + ".jpg\"}");
    }

    private void uploadChunk(HttpExchange exchange) throws IOException {
        JsonObject body = JsonParser.parseString(readBody(exchange)).getAsJsonObject();
        if (!hasSession(exchange)) {
            respond(exchange, 401, "{\"status\":\"LOGIN_REQUIRED\",\"msg\":\"login required\"}");
            return;
        }
        if (failUploadsAfter >= 0 && multipartUploads.get() >= failUploadsAfter) {
            respond(exchange, 500, "{\"status\":\"ERROR\",\"msg\":\"upload failed\"}");
            return;
        }
        int n = chunkUploads.incrementAndGet();
        int index = body.get("index").getAsInt();
        int total = body.get("total").getAsInt();
        if (index + 1 >= total) {
            respond(exchange, 200, "{\"status\":\"SUCCESS\",\"filename\":\"chunk-" + n + ".jpg\"}");
        } else {
            respond(exchange, 200, "{\"status\":\"PARTIAL\"}");
        }
    }

    private void post(HttpExchange exchange) throws IOException {
        JsonObject body = JsonParser.parseString(readBody(exchange)).getAsJsonObject();
        if (!hasSession(exchange)) {
            respond(exchange, 401, "{\"status\":\"LOGIN_REQUIRED\",\"msg\":\"login required\"}");
            return;
        }
        if (failPost) {
            respond(exchange, 500, "{\"status\":\"ERROR\",\"msg\":\"post failed\"}");
            return;
        }
        postTexts.add(body.get("text").getAsString());
        body.getAsJsonArray("images").forEach(element -> postImages.add(element.getAsString()));
        respond(exchange, 200, "{\"status\":\"SUCCESS\"}");
    }

    private boolean hasSession(HttpExchange exchange) {
        String cookie = exchange.getRequestHeaders().getFirst("Cookie");
        return cookie != null && cookie.contains("session=" + session);
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
