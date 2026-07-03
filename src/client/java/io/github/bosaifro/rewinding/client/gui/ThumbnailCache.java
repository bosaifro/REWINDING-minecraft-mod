// Caches snapshot thumbnail textures on the client.

package io.github.bosaifro.rewinding.client.gui;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.bosaifro.rewinding.Rewinding;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class ThumbnailCache {

    public record Loaded(Identifier id, int width, int height) {}

    private static final Map<String, Loaded> TEXTURES = new ConcurrentHashMap<>();
    private static final Set<String> REQUESTED = ConcurrentHashMap.newKeySet();

    private ThumbnailCache() {}

    public static void accept(String hash, byte[] pngBytes) {
        if (TEXTURES.containsKey(hash)) return;
        try {
            NativeImage image = NativeImage.read(pngBytes);
            DynamicTexture texture = new DynamicTexture(() -> "rewinding_thumb_" + hash, image);
            Identifier id = Rewinding.id("thumb/" + hash.substring(0, Math.min(16, hash.length())));
            Minecraft.getInstance().getTextureManager().register(id, texture);
            TEXTURES.put(hash, new Loaded(id, image.getWidth(), image.getHeight()));
        } catch (IOException e) {

            Rewinding.LOGGER.warn("[rewinding] failed to decode thumbnail {}: {}", hash, e.getMessage());
        }
    }

    public static Loaded get(String hash) {
        return TEXTURES.get(hash);
    }

    public static boolean alreadyRequested(String hash) {
        return !REQUESTED.add(hash);
    }

    public static void reset() {
        for (Loaded loaded : TEXTURES.values()) {
            Minecraft.getInstance().getTextureManager().release(loaded.id());
        }
        TEXTURES.clear();
        REQUESTED.clear();
    }
}
