// Captures player state for pre-death snapshot manifests.

package io.github.bosaifro.rewinding.player;

import io.github.bosaifro.rewinding.Rewinding;
import io.github.bosaifro.rewinding.RewindingState;
import io.github.bosaifro.rewinding.save.PlayerStateCodec;
import io.github.bosaifro.rewinding.save.SnapshotManifest;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerVitalsTracker {
    private static final int CAPTURE_INTERVAL_TICKS = 100;
    private static final Map<UUID, SnapshotManifest.PlayerState> LATEST = new ConcurrentHashMap<>();

    private static int tickCounter;

    private PlayerVitalsTracker() {}

    public static void registerDeathHook() {
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer player) {
                onDeath(player);
            }
            return true;
        });
    }

    public static void tick(MinecraftServer server) {
        RewindingState state = RewindingState.get(server);
        if (state == null || !state.config().preDeathCaptureEnabled) return;

        tickCounter++;
        if (tickCounter < CAPTURE_INTERVAL_TICKS) return;
        tickCounter = 0;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            LATEST.put(player.getUUID(), PlayerStateCodec.capture(player));
        }
    }

    public static void forget(ServerPlayer player) {
        LATEST.remove(player.getUUID());
    }

    public static void clearAll() {
        LATEST.clear();
        tickCounter = 0;
    }

    private static void onDeath(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        RewindingState state = RewindingState.get(server);
        if (state == null || !state.config().preDeathCaptureEnabled) return;
        if (state.scheduler().hasActiveJob()) {

            Rewinding.LOGGER.info("[rewinding] skipping pre-death capture for {}: a rewind is in progress",
                    player.getGameProfile().name());
            return;
        }

        SnapshotManifest.PlayerState frozen = LATEST.get(player.getUUID());
        if (frozen == null) frozen = PlayerStateCodec.capture(player);

        try {
            state.snapshots().saveRegion(player.level(), player.getGameProfile().name(), "pre_death",
                    player, state.config().regionRadiusChunks, frozen);
        } catch (IOException e) {
            Rewinding.LOGGER.error("[rewinding] pre-death snapshot failed for {}", player.getGameProfile().name(), e);
        }
    }
}
