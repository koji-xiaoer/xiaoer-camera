package com.xiaoer.camera;

import com.xiaoer.camera.client.ClientBootstrap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(XiaoerCamera.MOD_ID)
public final class XiaoerCamera {
    public static final String MOD_ID = "xiaoercamera";

    public XiaoerCamera(FMLJavaModLoadingContext context) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientBootstrap.init(context.getModEventBus());
        }
    }
}
