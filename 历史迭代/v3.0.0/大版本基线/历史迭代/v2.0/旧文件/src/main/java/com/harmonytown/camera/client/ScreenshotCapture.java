package com.harmonytown.camera.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public final class ScreenshotCapture {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DateTimeFormatter NAME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final Set<String> RESERVED_NAMES = Collections.synchronizedSet(new HashSet<>());
    private static boolean pending;

    private ScreenshotCapture() {
    }

    public static void request() {
        pending = true;
    }

    public static void cancelPending() {
        pending = false;
    }

    public static void onRenderStage(RenderLevelStageEvent event) {
        if (!pending || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        pending = false;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        String name = null;
        boolean scheduled = false;
        try {
            Path directory = ClientRuntime.photoDirectory();
            Files.createDirectories(directory);
            name = uniqueName(directory);
            Path target = directory.resolve(name);
            NativeImage image = Screenshot.takeScreenshot(minecraft.getMainRenderTarget());
            if (image == null) {
                notifyMessage(minecraft, Component.translatable("message.harmonycamera.save_error", "no image"));
                return;
            }
            final String fileName = name;
            Util.ioPool().execute(() -> {
                String failure = null;
                try {
                    image.writeToFile(target.toFile());
                } catch (Exception e) {
                    failure = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    LOGGER.warn("Could not save Harmony Camera photo", e);
                } finally {
                    image.close();
                    RESERVED_NAMES.remove(fileName);
                }
                final String error = failure;
                minecraft.execute(() -> {
                    if (minecraft.player == null) {
                        return;
                    }
                    Component message = error == null
                            ? Component.translatable("message.harmonycamera.saved", fileName)
                            : Component.translatable("message.harmonycamera.save_error", error);
                    minecraft.player.displayClientMessage(message, true);
                });
            });
            scheduled = true;
        } catch (Exception e) {
            LOGGER.warn("Could not capture Harmony Camera photo", e);
            notifyMessage(minecraft, Component.translatable("message.harmonycamera.save_error",
                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        } finally {
            if (!scheduled && name != null) {
                RESERVED_NAMES.remove(name);
            }
        }
    }

    private static void notifyMessage(Minecraft minecraft, Component message) {
        minecraft.execute(() -> {
            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(message, true);
            }
        });
    }

    private static String uniqueName(Path directory) {
        String base = LocalDateTime.now().format(NAME_FORMAT);
        String name = base + ".png";
        int index = 2;
        while (Files.exists(directory.resolve(name)) || !RESERVED_NAMES.add(name)) {
            name = base + "_" + index++ + ".png";
        }
        return name;
    }
}
