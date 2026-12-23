package com.harmonytown.camera.client;

import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public final class ClientEvents {
    private boolean overlayDrawnThisFrame;

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == null && minecraft.player != null) {
            if (ClientKeys.VIEWFINDER.consumeClick()) {
                CameraController.toggle();
            }
            if (ClientKeys.MANAGEMENT.consumeClick()) {
                CameraController.exit();
                ClientRuntime.openManagementScreen();
            }
        }
        CameraController.tick();
    }

    @SubscribeEvent
    public void onRenderGuiOverlay(RenderGuiOverlayEvent.Pre event) {
        if (!CameraController.isActive()) {
            return;
        }
        // Keep the action-bar overlay so the "photo saved" feedback remains
        // visible while the viewfinder is still open.
        if (event.getOverlay().id().equals(VanillaGuiOverlay.RECORD_OVERLAY.id())) {
            return;
        }
        event.setCanceled(true);
        if (overlayDrawnThisFrame) {
            return;
        }
        overlayDrawnThisFrame = true;
        CameraController.drawOverlay(event.getGuiGraphics());
    }

    @SubscribeEvent
    public void onRenderLevelStage(RenderLevelStageEvent event) {
        overlayDrawnThisFrame = false;
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            ScreenshotCapture.onRenderStage(event);
        }
    }

    @SubscribeEvent
    public void onRenderHand(RenderHandEvent event) {
        if (CameraController.isActive()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onFov(ViewportEvent.ComputeFov event) {
        CameraController.onFov(event);
    }

    @SubscribeEvent
    public void onScroll(InputEvent.MouseScrollingEvent event) {
        CameraController.onScroll(event);
    }

    @SubscribeEvent
    public void onMouseButton(InputEvent.MouseButton.Pre event) {
        CameraController.onMouse(event);
    }

    @SubscribeEvent
    public void onScreenOpening(ScreenEvent.Opening event) {
        CameraController.onScreenOpening(event);
    }
}
