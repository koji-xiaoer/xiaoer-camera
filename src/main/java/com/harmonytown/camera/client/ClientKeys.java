package com.harmonytown.camera.client;

import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

public final class ClientKeys {
    private static final String CATEGORY = "key.categories.harmonycamera";

    public static final KeyMapping VIEWFINDER = new KeyMapping(
            "key.harmonycamera.viewfinder", GLFW.GLFW_KEY_P, CATEGORY);
    public static final KeyMapping MANAGEMENT = new KeyMapping(
            "key.harmonycamera.management", GLFW.GLFW_KEY_M, CATEGORY);

    private ClientKeys() {
    }

    public static void register(RegisterKeyMappingsEvent event) {
        event.register(VIEWFINDER);
        event.register(MANAGEMENT);
    }
}
