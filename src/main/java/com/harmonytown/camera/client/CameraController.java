package com.harmonytown.camera.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.lwjgl.glfw.GLFW;

public final class CameraController {
    private static final float MIN_FOV = 5.0f;
    private static final float MAX_FOV = 90.0f;
    private static final float ZOOM_STEP = 5.0f;

    private static boolean active;
    private static float fov = 70.0f;
    private static float lastFov = 70.0f;
    private static CameraType previousCameraType = CameraType.FIRST_PERSON;

    private CameraController() {
    }

    public static boolean isActive() {
        return active;
    }

    public static void toggle() {
        if (active) {
            exit();
        } else {
            enter();
        }
    }

    public static void enter() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        previousCameraType = minecraft.options.getCameraType();
        minecraft.options.setCameraType(CameraType.FIRST_PERSON);
        fov = lastFov > 0.0f ? lastFov : minecraft.options.fov().get().floatValue();
        if (fov < MIN_FOV) fov = MIN_FOV;
        if (fov > MAX_FOV) fov = MAX_FOV;
        active = true;
        ScreenshotCapture.cancelPending();
    }

    public static void exit() {
        if (!active) {
            return;
        }
        active = false;
        ScreenshotCapture.cancelPending();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.getCameraType() != previousCameraType) {
            minecraft.options.setCameraType(previousCameraType);
        }
    }

    public static void tick() {
        if (!active) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !minecraft.player.isAlive() || minecraft.screen != null) {
            exit();
            return;
        }
        if (minecraft.options.getCameraType() != CameraType.FIRST_PERSON) {
            minecraft.options.setCameraType(CameraType.FIRST_PERSON);
        }
    }

    public static void onFov(ViewportEvent.ComputeFov event) {
        if (!active) {
            lastFov = (float) event.getFOV();
            return;
        }
        event.setFOV(fov);
    }

    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (!active || event.getScrollDelta() == 0.0) {
            return;
        }
        fov = event.getScrollDelta() < 0.0
                ? Math.min(fov + ZOOM_STEP, MAX_FOV)
                : Math.max(fov - ZOOM_STEP, MIN_FOV);
        event.setCanceled(true);
    }

    public static void onMouse(InputEvent.MouseButton.Pre event) {
        if (!active) {
            return;
        }
        event.setCanceled(true);
        if (event.getAction() == GLFW.GLFW_PRESS && event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null && minecraft.screen == null) {
                ScreenshotCapture.request();
            }
        }
    }

    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (!active) {
            return;
        }
        boolean pauseScreen = event.getNewScreen() instanceof PauseScreen;
        exit();
        if (pauseScreen) {
            event.setCanceled(true);
        }
    }

    public static float getFovPercentage() {
        return Math.max(0.0f, Math.min(1.0f, 1.0f - (fov - MIN_FOV) / (MAX_FOV - MIN_FOV)));
    }

    public static void drawOverlay(GuiGraphics graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int bar = Math.max(18, Math.round(height * 0.055f));
        int margin = Math.max(18, Math.round(height * 0.045f));
        int len = Math.max(26, Math.round(width * 0.024f));

        graphics.fill(0, 0, width, bar, 0xE6000000);
        graphics.fill(0, height - bar, width, height, 0xE6000000);

        int top = bar + margin;
        int bottom = height - bar - margin;
        drawBracket(graphics, margin, top, len, 1, 1);
        drawBracket(graphics, width - margin, top, len, -1, 1);
        drawBracket(graphics, margin, bottom, len, 1, -1);
        drawBracket(graphics, width - margin, bottom, len, -1, -1);

        int cx = width / 2;
        int cy = height / 2;
        int focus = 13;
        int focusLen = 6;
        graphics.fill(cx - focus, cy - focus, cx - focus + focusLen, cy - focus + 2, 0xCCFFFFFF);
        graphics.fill(cx - focus, cy - focus, cx - focus + 2, cy - focus + focusLen, 0xCCFFFFFF);
        graphics.fill(cx + focus - focusLen, cy - focus, cx + focus, cy - focus + 2, 0xCCFFFFFF);
        graphics.fill(cx + focus - 2, cy - focus, cx + focus, cy - focus + focusLen, 0xCCFFFFFF);
        graphics.fill(cx - focus, cy + focus - 2, cx - focus + focusLen, cy + focus, 0xCCFFFFFF);
        graphics.fill(cx - focus, cy + focus - focusLen, cx - focus + 2, cy + focus, 0xCCFFFFFF);
        graphics.fill(cx + focus - focusLen, cy + focus - 2, cx + focus, cy + focus, 0xCCFFFFFF);
        graphics.fill(cx + focus - 2, cy + focus - focusLen, cx + focus, cy + focus, 0xCCFFFFFF);

        int zoomWidth = Math.max(110, Math.round(width * 0.11f));
        int zoomX = (width - zoomWidth) / 2;
        int zoomY = bar + Math.max(18, Math.round(height * 0.025f));
        graphics.fill(zoomX, zoomY, zoomX + zoomWidth, zoomY + 4, 0x99000000);
        int fill = Math.round(zoomWidth * getFovPercentage());
        if (fill > 0) {
            graphics.fill(zoomX, zoomY, zoomX + fill, zoomY + 4, 0xFF69C9BD);
        }

        Component hint = Component.translatable("hud.harmonycamera.hint");
        int textWidth = minecraft.font.width(hint);
        graphics.drawString(minecraft.font, hint, (width - textWidth) / 2,
                height - bar + Math.max(4, (bar - 8) / 2), 0xFFFFFFFF, true);
    }

    private static void drawBracket(GuiGraphics graphics, int x, int y, int len, int dx, int dy) {
        int endX = x + dx * len;
        int endY = y + dy * len;
        graphics.fill(Math.min(x, endX), Math.min(y, y + 2 * dy), Math.max(x, endX), Math.max(y, y + 2 * dy), 0xCCFFFFFF);
        graphics.fill(Math.min(x, x + 2 * dx), Math.min(y, endY), Math.max(x, x + 2 * dx), Math.max(y, endY), 0xCCFFFFFF);
    }
}
