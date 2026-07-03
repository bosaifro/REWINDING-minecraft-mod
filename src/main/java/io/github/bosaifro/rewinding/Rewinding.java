// Provides the main mod initializer and server lifecycle wiring for Rewinding.

package io.github.bosaifro.rewinding;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

import io.github.bosaifro.rewinding.network.RewindingPayloads;
import io.github.bosaifro.rewinding.network.ServerNetworkHandlers;
import io.github.bosaifro.rewinding.player.PlayerVitalsTracker;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

public class Rewinding implements ModInitializer {
	public static final String MOD_ID = "rewinding";

	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		RewindingPayloads.registerTypes();
		ServerNetworkHandlers.register();
		PlayerVitalsTracker.registerDeathHook();

		ServerLifecycleEvents.SERVER_STARTED.register(RewindingState::create);
		ServerLifecycleEvents.SERVER_STOPPING.register(RewindingState::remove);
		ServerPlayConnectionEvents.DISCONNECT.register(
				(handler, server) -> PlayerVitalsTracker.forget(handler.getPlayer()));

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			RewindingState st = RewindingState.get(server);
			if (st == null) return;
			st.scheduler().tick(server);
			PlayerVitalsTracker.tick(server);

			if (st.config().autoSaveEnabled && !st.scheduler().hasActiveJob()) {
				st.autoSaveTickCounter++;
				if (st.autoSaveTickCounter >= st.config().autoSaveIntervalTicks) {
					st.autoSaveTickCounter = 0;
					Set<ServerLevel> levels = new HashSet<>();
					server.getPlayerList().getPlayers().forEach(p -> levels.add(p.level()));
					for (ServerLevel level : levels) {
						try {
							st.snapshots().saveFull(server, level, null, "auto");
						} catch (IOException e) {
							LOGGER.error("[rewinding] auto-save failed for {}", level.dimension().identifier(), e);
						}
					}
				}
			}
		});

		LOGGER.info("Rewinding initialized — the world's history is now being watched.");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
