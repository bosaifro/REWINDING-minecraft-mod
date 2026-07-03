// Handles client-side Rewinding payloads and outgoing sends.

package io.github.bosaifro.rewinding.client.network;

import io.github.bosaifro.rewinding.Rewinding;
import io.github.bosaifro.rewinding.client.ClientRewindingState;
import io.github.bosaifro.rewinding.client.gui.QuickPanelScreen;
import io.github.bosaifro.rewinding.client.gui.ThumbnailCache;
import io.github.bosaifro.rewinding.client.gui.WorldStatesScreen;
import io.github.bosaifro.rewinding.network.RewindingPayloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class ClientNetworkHandlers {
    private ClientNetworkHandlers() {}

    public static void trySend(CustomPacketPayload payload) {
        if (ClientPlayNetworking.canSend(payload.type())) {
            ClientPlayNetworking.send(payload);
        } else {
            Rewinding.LOGGER.debug("[rewinding] dropped {} — server does not accept it", payload.type().id());
        }
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(RewindingPayloads.ManifestList.TYPE,
                (payload, ctx) -> {
                    ClientRewindingState.manifests = payload.entries();

                    if (Minecraft.getInstance().gui.screen() instanceof WorldStatesScreen screen) {
                        screen.refreshEntries();
                    }
                });

        ClientPlayNetworking.registerGlobalReceiver(RewindingPayloads.ThumbnailData.TYPE,
                (payload, ctx) -> ThumbnailCache.accept(payload.hash(), payload.pngBytes()));

        ClientPlayNetworking.registerGlobalReceiver(RewindingPayloads.ConfigState.TYPE,
                (payload, ctx) -> {
                    ClientRewindingState.config = payload;

                    if (Minecraft.getInstance().gui.screen() instanceof QuickPanelScreen screen) {
                        screen.refreshFromServer();
                    }
                });

        ClientPlayNetworking.registerGlobalReceiver(RewindingPayloads.ActionResult.TYPE,
                (payload, ctx) -> {
                    Component message = Component.translatable(payload.key(), payload.args().toArray(Object[]::new));
                    if (!payload.success()) {
                        message = message.copy().withStyle(ChatFormatting.RED);
                        Rewinding.LOGGER.warn("[rewinding] {}", message.getString());
                    }

                    var player = ctx.client().player;
                    if (player != null) {
                        if (payload.overlay()) player.sendOverlayMessage(message);
                        else player.sendSystemMessage(message);
                    }
                });
    }
}
