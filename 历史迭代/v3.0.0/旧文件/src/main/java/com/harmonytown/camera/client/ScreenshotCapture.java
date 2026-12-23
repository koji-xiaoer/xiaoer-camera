package com.harmonytown.camera.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.harmonytown.camera.photo.PhotoMetadata;
import com.harmonytown.camera.photo.PhotoMetadataIO;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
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
        NativeImage capturedImage = null;
        boolean scheduled = false;
        try {
            Path directory = ClientRuntime.photoDirectory();
            Files.createDirectories(directory);
            name = uniqueName(directory);
            Path target = directory.resolve(name);
            capturedImage = Screenshot.takeScreenshot(minecraft.getMainRenderTarget());
            if (capturedImage == null) {
                notifyMessage(minecraft, Component.translatable("message.harmonycamera.save_error", "no image"));
                return;
            }
            final NativeImage image = capturedImage;
            final String fileName = name;
            PhotoMetadata collectedMetadata = null;
            String collectionFailure = null;
            try {
                collectedMetadata = collectMetadata(minecraft, image);
            } catch (Exception e) {
                collectionFailure = errorMessage(e);
                LOGGER.warn("Could not collect Better Photo & Screenshot Manager metadata", e);
            }
            final PhotoMetadata metadata = collectedMetadata;
            final String preWriteMetadataFailure = collectionFailure;
            Util.ioPool().execute(() -> {
                String imageFailure = null;
                String metadataFailure = preWriteMetadataFailure;
                try {
                    try {
                        image.writeToFile(target.toFile());
                    } catch (Exception e) {
                        imageFailure = errorMessage(e);
                        LOGGER.warn("Could not save Better Photo & Screenshot Manager photo", e);
                    } finally {
                        image.close();
                    }
                    if (imageFailure == null && metadata != null) {
                        try {
                            PhotoMetadataIO.write(target, metadata);
                        } catch (Exception e) {
                            metadataFailure = errorMessage(e);
                            LOGGER.warn("Could not save Better Photo & Screenshot Manager metadata", e);
                        }
                    }
                    if (imageFailure == null && metadata == null && metadataFailure == null) {
                        metadataFailure = "metadata unavailable";
                    }
                } finally {
                    RESERVED_NAMES.remove(fileName);
                }
                final String imageError = imageFailure;
                final String metadataError = metadataFailure;
                minecraft.execute(() -> {
                    if (minecraft.player == null) {
                        return;
                    }
                    Component message;
                    if (imageError != null) {
                        message = Component.translatable("message.harmonycamera.save_error", imageError);
                    } else if (metadataError != null) {
                        message = Component.translatable("message.harmonycamera.saved_metadata_error", metadataError);
                    } else {
                        message = Component.translatable("message.harmonycamera.saved", fileName);
                    }
                    minecraft.player.displayClientMessage(message, true);
                });
            });
            scheduled = true;
        } catch (Exception e) {
            LOGGER.warn("Could not capture Better Photo & Screenshot Manager photo", e);
            notifyMessage(minecraft, Component.translatable("message.harmonycamera.save_error",
                    errorMessage(e)));
        } finally {
            if (!scheduled) {
                if (capturedImage != null) {
                    capturedImage.close();
                }
                if (name != null) {
                    RESERVED_NAMES.remove(name);
                }
            }
        }
    }

    private static String errorMessage(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static PhotoMetadata collectMetadata(Minecraft minecraft, NativeImage image) {
        PhotoMetadata metadata = new PhotoMetadata();
        metadata.capturedAt = OffsetDateTime.now().toString();
        if (minecraft.player != null) {
            metadata.playerName = minecraft.player.getGameProfile().getName();
            metadata.x = minecraft.player.getX();
            metadata.y = minecraft.player.getY();
            metadata.z = minecraft.player.getZ();
        }
        if (minecraft.level != null) {
            metadata.dimension = minecraft.level.dimension().location().toString();
            metadata.dayTime = minecraft.level.getDayTime();
            metadata.day = metadata.dayTime / 24000L;
            metadata.weather = minecraft.level.isThundering() ? "thunder"
                    : minecraft.level.isRaining() ? "rain" : "clear";
        }
        metadata.fov = CameraController.currentFov();
        metadata.width = image.getWidth();
        metadata.height = image.getHeight();
        metadata.cameraMode = minecraft.options.getCameraType().name().toLowerCase(Locale.ROOT);
        metadata.serverName = currentServerName(minecraft);
        metadata.shaderPack = currentShaderPack();
        return metadata;
    }

    private static String currentServerName(Minecraft minecraft) {
        ServerData server = minecraft.getCurrentServer();
        if (server != null) {
            return server.name == null ? "" : server.name;
        }
        if (minecraft.getSingleplayerServer() != null) {
            String name = minecraft.getSingleplayerServer().getWorldData().getLevelName();
            return name == null ? "" : name;
        }
        return "";
    }

    private static String currentShaderPack() {
        try {
            Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
            Method inUse = iris.getMethod("isPackInUseQuick");
            if (!Boolean.TRUE.equals(inUse.invoke(null))) {
                return null;
            }
            Method current = iris.getMethod("getCurrentPackName");
            Object name = current.invoke(null);
            return name == null ? null : name.toString();
        } catch (Throwable ignored) {
            // No Oculus/Iris (or an incompatible version): shader is unknown.
            return null;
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
