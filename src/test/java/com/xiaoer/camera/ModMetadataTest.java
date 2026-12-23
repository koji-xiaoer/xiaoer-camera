package com.xiaoer.camera;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModMetadataTest {
    private static byte[] bytes(String resource) throws Exception {
        try (InputStream in = Objects.requireNonNull(
                ModMetadataTest.class.getClassLoader().getResourceAsStream(resource), resource)) {
            return in.readAllBytes();
        }
    }

    @Test
    void processedMetadataUsesRenamedIdAndGenericDescription() throws Exception {
        String toml = new String(bytes("META-INF/mods.toml"), StandardCharsets.UTF_8);

        assertTrue(toml.contains("modId=\"xiaoercamera\""));
        assertTrue(toml.contains("displayName=\"更好的拍照截图管理\""));
        assertTrue(toml.contains("authors=\"koji-xiaoer\""));
        assertTrue(toml.contains("clientSideOnly=true"));
        assertTrue(toml.contains("logoFile=\"logo.png\""));
        assertFalse(toml.contains("HarmonyTown"));
    }

    @Test
    void iconIsBundledAsPng() throws Exception {
        byte[] image = bytes("logo.png");

        assertTrue(image.length > 1000);
        assertArrayEquals(new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A},
                Arrays.copyOf(image, 8));
    }
}
