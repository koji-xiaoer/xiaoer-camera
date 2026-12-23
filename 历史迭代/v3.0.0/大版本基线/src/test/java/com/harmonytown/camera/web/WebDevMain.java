package com.harmonytown.camera.web;

import java.nio.file.Path;

/** Starts the local photo server without Minecraft for browser/UI testing. */
public final class WebDevMain {
    private WebDevMain() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length > 0 ? args[0] : "/tmp/harmonycamera-dev/photos");
        PhotoWebServer server = new PhotoWebServer(root);
        server.start();
        System.out.println("MANAGEMENT_URL=" + server.managementUrl(false));
        System.out.println("DISPLAY_URL=" + server.displayUrl());
        System.out.flush();
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
        Thread.currentThread().join();
    }
}
