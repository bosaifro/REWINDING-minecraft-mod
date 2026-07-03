// Defines the quick panel screen for Rewinding controls.

package io.github.bosaifro.rewinding.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.bosaifro.rewinding.client.ClientRewindingState;
import io.github.bosaifro.rewinding.client.network.ClientNetworkHandlers;
import io.github.bosaifro.rewinding.network.RewindingPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.Locale;

public class QuickPanelScreen extends Screen {
    private static final int WIDTH = 230;
    private static final int HEIGHT = 224;

    private int left, top;

    private Checkbox recordingBox;
    private Checkbox autoSaveBox;
    private EditBox autoSaveIntervalBox;
    private Checkbox regionScopeBox;
    private EditBox regionRadiusBox;
    private Checkbox preDeathBox;
    private EditBox instantUndoWindowBox;
    private int shortcutSummaryY;

    private boolean listeningForChord;
    private int pendingChordKeyA = -1;
    private int pendingChordKeyB = -1;
    private Button applyShortcutButton;
    private Button actionButton;
    private ClientRewindingState.ShortcutAction shortcutAction = ClientRewindingState.ShortcutAction.INSTANT_UNDO;
    private boolean requestedFreshConfig;
    private RewindingPayloads.ConfigState builtFrom;

    public QuickPanelScreen() {
        super(Component.translatable("rewinding.gui.panel.title"));
        ClientRewindingState.ShortcutAction bound = ClientRewindingState.shortcutActionOrNull();
        if (bound != null) shortcutAction = bound;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        gfx.fill(left, top, left + WIDTH, top + HEIGHT, 0xC0101010);
    }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;

        top = Math.max(2, (height - HEIGHT) / 2);

        if (!requestedFreshConfig) {

            requestedFreshConfig = true;
            ClientNetworkHandlers.trySend(new RewindingPayloads.RequestManifestList());
        }

        if (listeningForChord) {
            initChordCapture();
            return;
        }

        RewindingPayloads.ConfigState c = ClientRewindingState.config;
        builtFrom = c;

        int x = left + 10;
        int y = top + 20;
        int rowH = 18;

        recordingBox = addRenderableWidget(Checkbox.builder(Component.translatable("rewinding.gui.panel.recording"), font)
                .pos(x, y).selected(c.recordingEnabled()).build());
        y += rowH;
        autoSaveBox = addRenderableWidget(Checkbox.builder(Component.translatable("rewinding.gui.panel.auto_save"), font)
                .pos(x, y).selected(c.autoSaveEnabled()).build());
        y += rowH;
        autoSaveIntervalBox = addRenderableWidget(new EditBox(font, x, y, 80, 16, Component.translatable("rewinding.gui.panel.auto_save_interval")));
        autoSaveIntervalBox.setValue(Integer.toString(c.autoSaveIntervalTicks()));
        y += rowH;
        regionScopeBox = addRenderableWidget(Checkbox.builder(Component.translatable("rewinding.gui.panel.region_scope"), font)
                .pos(x, y).selected(c.regionScope()).build());
        y += rowH;
        regionRadiusBox = addRenderableWidget(new EditBox(font, x, y, 80, 16, Component.translatable("rewinding.gui.panel.region_radius")));
        regionRadiusBox.setValue(Integer.toString(c.regionRadiusChunks()));
        y += rowH;
        preDeathBox = addRenderableWidget(Checkbox.builder(Component.translatable("rewinding.gui.panel.pre_death"), font)
                .pos(x, y).selected(c.preDeathCaptureEnabled()).build());
        y += rowH;
        instantUndoWindowBox = addRenderableWidget(new EditBox(font, x, y, 80, 16, Component.translatable("rewinding.gui.panel.undo_window")));
        instantUndoWindowBox.setValue(Integer.toString(c.instantUndoWindowTicks()));
        y += rowH + 2;

        addRenderableWidget(Button.builder(Component.translatable("rewinding.gui.panel.apply"), btn -> applyConfig())
                .bounds(x, y, 100, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("rewinding.gui.panel.record_now"), btn -> recordNow())
                .bounds(x + 110, y, 100, 18).build());
        y += 20;

        addRenderableWidget(Button.builder(Component.translatable("rewinding.gui.panel.open_browser"),
                        btn -> Minecraft.getInstance().setScreenAndShow(new WorldStatesScreen()))
                .bounds(x, y, WIDTH - 20, 18).build());
        y += 20;

        actionButton = addRenderableWidget(Button.builder(actionLabel(), btn -> cycleShortcutAction())
                .bounds(x, y, 115, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("rewinding.gui.panel.set_shortcut"), btn -> beginListening())
                .bounds(x + 120, y, 90, 18).build());
        y += 20;

        shortcutSummaryY = y;
    }

    private void initChordCapture() {
        int x = left + 10;
        int y = top + 130;

        applyShortcutButton = addRenderableWidget(Button.builder(Component.translatable("rewinding.gui.panel.apply"), btn -> applyChord())
                .bounds(x, y, 100, 18).build());
        applyShortcutButton.active = pendingChordKeyA != -1 && pendingChordKeyB != -1;
        addRenderableWidget(Button.builder(Component.translatable("rewinding.gui.panel.shortcut_cancel"), btn -> cancelChordCapture())
                .bounds(x + 110, y, 100, 18).build());
    }

    private Component actionLabel() {
        return Component.translatable("rewinding.gui.panel.action." + shortcutAction.name().toLowerCase(Locale.ROOT));
    }

    public void refreshFromServer() {
        if (listeningForChord) return;

        if (ClientRewindingState.config.equals(builtFrom)) return;
        rebuildWidgets();
    }

    private void cycleShortcutAction() {
        var values = ClientRewindingState.ShortcutAction.values();
        shortcutAction = values[(shortcutAction.ordinal() + 1) % values.length];
        ClientRewindingState.chordAction = shortcutAction.name();
        ClientRewindingState.save();

        actionButton.setMessage(actionLabel());
    }

    private void beginListening() {
        listeningForChord = true;
        pendingChordKeyA = -1;
        pendingChordKeyB = -1;
        rebuildWidgets();
    }

    private void cancelChordCapture() {
        listeningForChord = false;
        pendingChordKeyA = -1;
        pendingChordKeyB = -1;
        applyShortcutButton = null;
        rebuildWidgets();
    }

    private void applyChord() {
        if (pendingChordKeyA == -1 || pendingChordKeyB == -1) return;
        ClientRewindingState.chordKeyA = pendingChordKeyA;
        ClientRewindingState.chordKeyB = pendingChordKeyB;
        ClientRewindingState.chordAction = shortcutAction.name();
        ClientRewindingState.save();
        listeningForChord = false;
        pendingChordKeyA = -1;
        pendingChordKeyB = -1;
        applyShortcutButton = null;
        rebuildWidgets();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (listeningForChord) {
            int key = event.key();
            if (key == InputConstants.KEY_ESCAPE) {
                cancelChordCapture();
                return true;
            }
            if (pendingChordKeyA == -1 || pendingChordKeyB != -1) {

                pendingChordKeyA = key;
                pendingChordKeyB = -1;
            } else if (key != pendingChordKeyA) {
                pendingChordKeyB = key;
            }
            if (applyShortcutButton != null) {
                applyShortcutButton.active = pendingChordKeyA != -1 && pendingChordKeyB != -1;
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return !listeningForChord;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(gfx, mouseX, mouseY, partialTick);
        if (listeningForChord) {
            renderChordCapture(gfx);
        } else {
            renderShortcutSummary(gfx);
        }
    }

    private void renderChordCapture(GuiGraphicsExtractor gfx) {
        int centerX = left + WIDTH / 2;
        gfx.centeredText(font, Component.translatable("rewinding.gui.panel.shortcut_title"), centerX, top + 20, 0xFFFFFFFF);
        gfx.centeredText(font, actionLabel(), centerX, top + 40, 0xFFA0A0A0);
        gfx.centeredText(font, Component.translatable("rewinding.gui.panel.shortcut_prompt"), centerX, top + 70, 0xFFFFFFFF);
        gfx.centeredText(font, keysLabel(), centerX, top + 95, 0xFF80FF80);
    }

    private Component keysLabel() {
        return Component.translatable("rewinding.gui.panel.shortcut_keys", keyName(pendingChordKeyA), keyName(pendingChordKeyB));
    }

    private void renderShortcutSummary(GuiGraphicsExtractor gfx) {
        Component summary = ClientRewindingState.chordKeyA == -1 || ClientRewindingState.chordKeyB == -1
                ? Component.translatable("rewinding.gui.panel.shortcut_unbound")
                : Component.translatable("rewinding.gui.panel.shortcut_bound",
                        keyName(ClientRewindingState.chordKeyA), keyName(ClientRewindingState.chordKeyB));
        gfx.centeredText(font, summary, left + WIDTH / 2, shortcutSummaryY, 0xFFA0A0A0);
    }

    private static Component keyName(int code) {
        return code == -1
                ? Component.translatable("rewinding.gui.panel.shortcut_key_unset")
                : InputConstants.Type.KEYSYM.getOrCreate(code).getDisplayName();
    }

    private void applyConfig() {
        int autoSaveInterval = parseOr(autoSaveIntervalBox.getValue(), ClientRewindingState.config.autoSaveIntervalTicks());
        int regionRadius = parseOr(regionRadiusBox.getValue(), ClientRewindingState.config.regionRadiusChunks());
        int undoWindow = parseOr(instantUndoWindowBox.getValue(), ClientRewindingState.config.instantUndoWindowTicks());

        ClientNetworkHandlers.trySend(new RewindingPayloads.SetConfig(
                recordingBox.selected(), autoSaveBox.selected(), autoSaveInterval,
                regionScopeBox.selected(), regionRadius, preDeathBox.selected(), undoWindow));
    }

    private static int parseOr(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static void recordNow() {
        ClientNetworkHandlers.trySend(new RewindingPayloads.RecordNow());
    }
}
