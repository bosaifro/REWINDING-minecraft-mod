// Initializes client-side keybindings, screens, and handlers for Rewinding.

package io.github.bosaifro.rewinding.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.bosaifro.rewinding.Rewinding;
import io.github.bosaifro.rewinding.client.gui.QuickPanelScreen;
import io.github.bosaifro.rewinding.client.gui.WorldStatesScreen;
import io.github.bosaifro.rewinding.client.network.ClientNetworkHandlers;
import io.github.bosaifro.rewinding.network.RewindingPayloads;
import io.github.bosaifro.rewinding.client.gui.ThumbnailCache;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public class RewindingClient implements ClientModInitializer {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Rewinding.id("main"));

	private static KeyMapping openPanelKey;
	private static KeyMapping openBrowserKey;

	private boolean chordWasDown;

	@Override
	public void onInitializeClient() {
		ClientNetworkHandlers.register();
		ClientRewindingState.load();

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
			ClientRewindingState.resetOnDisconnect();
			ThumbnailCache.reset();
		}));

		openPanelKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.rewinding.quick_panel", InputConstants.KEY_B, CATEGORY));
		openBrowserKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.rewinding.open_browser", InputConstants.UNKNOWN.getValue(), CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(this::onEndTick);
	}

	private void onEndTick(Minecraft client) {
		while (openPanelKey.consumeClick()) {
			if (client.gui.screen() == null) client.setScreenAndShow(new QuickPanelScreen());
		}
		while (openBrowserKey.consumeClick()) {
			if (client.gui.screen() == null) client.setScreenAndShow(new WorldStatesScreen());
		}

		pollChord(client);
	}

	private void pollChord(Minecraft client) {
		if (ClientRewindingState.chordKeyA == -1 || ClientRewindingState.chordKeyB == -1) return;
		boolean rawDown = InputConstants.isKeyDown(client.getWindow(), ClientRewindingState.chordKeyA)
				&& InputConstants.isKeyDown(client.getWindow(), ClientRewindingState.chordKeyB);

		if (rawDown && !chordWasDown && client.player != null && client.gui.screen() == null) {
			runShortcutAction(client);
		}
		chordWasDown = rawDown;
	}

	private void runShortcutAction(Minecraft client) {
		var action = ClientRewindingState.shortcutActionOrNull();
		if (action == null) return;
		switch (action) {
			case RECORD_NOW -> ClientNetworkHandlers.trySend(new RewindingPayloads.RecordNow());
			case INSTANT_UNDO -> ClientNetworkHandlers.trySend(new RewindingPayloads.InstantUndo());
			case OPEN_BROWSER -> client.setScreenAndShow(new WorldStatesScreen());
			case OPEN_PANEL -> client.setScreenAndShow(new QuickPanelScreen());
		}
	}
}
