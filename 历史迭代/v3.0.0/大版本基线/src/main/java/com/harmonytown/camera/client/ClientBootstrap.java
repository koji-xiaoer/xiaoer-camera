package com.harmonytown.camera.client;

import com.harmonytown.camera.HarmonyCamera;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

public final class ClientBootstrap {
    private static final Logger LOGGER = LogUtils.getLogger();

    private ClientBootstrap() {
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(ClientKeys::register);
        MinecraftForge.EVENT_BUS.register(new ClientEvents());
        LOGGER.info("{} client initialized", HarmonyCamera.MOD_ID);
    }
}
