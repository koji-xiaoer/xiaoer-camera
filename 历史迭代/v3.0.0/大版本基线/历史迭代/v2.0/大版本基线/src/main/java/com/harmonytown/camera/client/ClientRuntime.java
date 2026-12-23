package com.harmonytown.camera.client;

import com.harmonytown.camera.HarmonyCamera;
import com.harmonytown.camera.web.PhotoWebServer;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;

public final class ClientRuntime {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DEFAULT_SITE = "https://harmonytown-nb.3q.hair";
    private static PhotoWebServer server;

    private ClientRuntime() {
    }

    public static Path photoDirectory() {
        return Minecraft.getInstance().gameDirectory.toPath()
                .resolve("photos")
                .resolve("harmony-camera");
    }

    public static synchronized PhotoWebServer ensureServer() throws IOException {
        if (server != null) {
            return server;
        }
        Path gameDirectory = Minecraft.getInstance().gameDirectory.toPath();
        Path photos = gameDirectory.resolve("photos").resolve("harmony-camera");
        Path cookieFile = gameDirectory.resolve("config").resolve("harmonycamera").resolve("site-session.json");
        String siteBase = System.getProperty("harmonycamera.siteBaseUrl", DEFAULT_SITE);
        PhotoWebServer started = new PhotoWebServer(photos, cookieFile, URI.create(siteBase));
        started.start();
        server = started;
        LOGGER.info("Local photo manager listening on 127.0.0.1:{}", started.port());
        return server;
    }

    public static boolean consumeCloseRequest() {
        return server != null && server.consumeCloseRequest();
    }

    public static void openManagementScreen() {
        PhotoWebServer web;
        try {
            web = ensureServer();
        } catch (Exception e) {
            LOGGER.error("Could not start local photo manager", e);
            notifyPlayer(Component.translatable("message.harmonycamera.web_error",
                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), false);
            return;
        }

        web.consumeCloseRequest();
        if (ModList.get().isLoaded("mcef")) {
            try {
                if (McefBridge.open(web.managementUrl(true))) {
                    return;
                }
            } catch (Throwable t) {
                LOGGER.warn("Could not open the in-game photo manager; falling back to the system browser", t);
            }
        }

        try {
            Util.getPlatform().openUri(URI.create(web.managementUrl(false)));
            notifyPlayer(Component.translatable("message.harmonycamera.manager_fallback"), false);
        } catch (Exception e) {
            LOGGER.error("Could not open the system browser for the photo manager", e);
            notifyPlayer(Component.translatable("message.harmonycamera.web_error",
                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), false);
        }
    }

    private static void notifyPlayer(Component message, boolean actionBar) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(message, actionBar);
        }
    }
}
