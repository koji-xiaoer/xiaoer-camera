package com.harmonytown.camera.web;

import java.net.URI;
import java.nio.file.Path;

/** Starts the local photo server without Minecraft for browser/UI testing. */
public final class WebDevMain {
    private WebDevMain() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length > 0 ? args[0] : "/tmp/harmonycamera-dev/photos");
        Path cookieFile = Path.of(args.length > 1 ? args[1] : "/tmp/harmonycamera-dev/site-session.json");
        URI site = URI.create(args.length > 2 ? args[2] : "http://127.0.0.1:1");
        PhotoWebServer server = new PhotoWebServer(root, cookieFile, site);
        server.start();
        System.out.println("MANAGEMENT_URL=" + server.managementUrl(false));
        System.out.println("DISPLAY_URL=" + server.displayUrl());
        System.out.flush();
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
        Thread.currentThread().join();
    }
}
