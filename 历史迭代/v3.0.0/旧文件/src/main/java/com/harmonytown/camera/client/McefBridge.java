package com.harmonytown.camera.client;

import com.cinemamod.mcef.MCEF;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;

public final class McefBridge {
    private static final Logger LOGGER = LogUtils.getLogger();

    private McefBridge() {
    }

    public static boolean open(String url) {
        if (!MCEF.isInitialized()) {
            return false;
        }
        try {
            McefManagementScreen screen = new McefManagementScreen(
                    Component.translatable("screen.harmonycamera.manager"), url);
            Minecraft.getInstance().setScreen(screen);
            if (!screen.hasBrowser()) {
                Minecraft.getInstance().setScreen(null);
                return false;
            }
            return true;
        } catch (Throwable t) {
            LOGGER.warn("Could not open the Better Photo & Screenshot Manager MCEF screen", t);
            try {
                Minecraft.getInstance().setScreen(null);
            } catch (Throwable ignored) {
            }
            return false;
        }
    }
}
