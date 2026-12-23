package com.harmonytown.camera.client;

import com.cinemamod.mcef.MCEF;
import com.cinemamod.mcef.MCEFBrowser;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * Full-window MCEF browser for the local photo manager. Only loaded when the
 * optional MCEF mod is present.
 */
public final class McefManagementScreen extends Screen {
    private final String url;
    private MCEFBrowser browser;

    public McefManagementScreen(Component title, String url) {
        super(title);
        this.url = url;
    }

    @Override
    protected void init() {
        super.init();
        if (browser == null) {
            int pixelWidth = Math.max(1, minecraft.getWindow().getWidth());
            int pixelHeight = Math.max(1, minecraft.getWindow().getHeight());
            browser = MCEF.createBrowser(url, false, pixelWidth, pixelHeight);
            if (browser != null) {
                browser.setFocus(true);
            }
        }
        resizeBrowser();
    }

    public boolean hasBrowser() {
        return browser != null;
    }

    @Override
    public void tick() {
        super.tick();
        if (browser != null && ClientRuntime.consumeCloseRequest()) {
            onClose();
        }
    }

    @Override
    public void removed() {
        if (browser != null) {
            browser.close();
            browser = null;
        }
        super.removed();
    }

    private void resizeBrowser() {
        if (browser != null) {
            browser.resize(Math.max(1, minecraft.getWindow().getWidth()),
                    Math.max(1, minecraft.getWindow().getHeight()));
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xFF080C0B);
        if (browser == null || browser.getRenderer().getTextureID() <= 0) {
            Component message = Component.translatable("screen.harmonycamera.loading");
            graphics.drawString(minecraft.font, message,
                    (width - minecraft.font.width(message)) / 2, height / 2, 0xFFF2F7F5, true);
            return;
        }

        RenderSystem.disableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, browser.getRenderer().getTextureID());
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        Matrix4f matrix = graphics.pose().last().pose();
        buffer.vertex(matrix, 0.0F, height, 0.0F).uv(0.0F, 1.0F).color(255, 255, 255, 255).endVertex();
        buffer.vertex(matrix, width, height, 0.0F).uv(1.0F, 1.0F).color(255, 255, 255, 255).endVertex();
        buffer.vertex(matrix, width, 0.0F, 0.0F).uv(1.0F, 0.0F).color(255, 255, 255, 255).endVertex();
        buffer.vertex(matrix, 0.0F, 0.0F, 0.0F).uv(0.0F, 0.0F).color(255, 255, 255, 255).endVertex();
        tesselator.end();
        RenderSystem.setShaderTexture(0, 0);
        RenderSystem.enableDepthTest();
    }

    private int pixelX(double guiX) {
        return Math.max(0, Math.min(minecraft.getWindow().getWidth() - 1,
                (int) Math.round(guiX * minecraft.getWindow().getGuiScale())));
    }

    private int pixelY(double guiY) {
        return Math.max(0, Math.min(minecraft.getWindow().getHeight() - 1,
                (int) Math.round(guiY * minecraft.getWindow().getGuiScale())));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (browser != null) {
            browser.sendMousePress(pixelX(mouseX), pixelY(mouseY), button);
            browser.setFocus(true);
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (browser != null) {
            browser.sendMouseRelease(pixelX(mouseX), pixelY(mouseY), button);
            browser.setFocus(true);
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        if (browser != null) {
            browser.sendMouseMove(pixelX(mouseX), pixelY(mouseY));
        }
        super.mouseMoved(mouseX, mouseY);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (browser != null) {
            browser.sendMouseMove(pixelX(mouseX), pixelY(mouseY));
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (browser != null) {
            browser.sendMouseWheel(pixelX(mouseX), pixelY(mouseY), delta, 0);
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (browser != null) {
            browser.sendKeyPress(keyCode, scanCode, modifiers);
            browser.setFocus(true);
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                // Let the page close its dialogs/viewers first and request the
                // screen close after flushing pending caption edits.
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (browser != null) {
            browser.sendKeyRelease(keyCode, scanCode, modifiers);
            browser.setFocus(true);
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (codePoint == '\u0000') {
            return false;
        }
        if (browser != null) {
            browser.sendKeyTyped(codePoint, modifiers);
            browser.setFocus(true);
        }
        return super.charTyped(codePoint, modifiers);
    }
}
