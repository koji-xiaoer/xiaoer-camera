package com.harmonytown.camera;

import com.harmonytown.camera.client.ClientBootstrap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(HarmonyCamera.MOD_ID)
public final class HarmonyCamera {
    public static final String MOD_ID = "harmonycamera";

    public HarmonyCamera(FMLJavaModLoadingContext context) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientBootstrap.init(context.getModEventBus());
        }
    }
}
