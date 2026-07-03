// Defines the saved world states browser screen.

package io.github.bosaifro.rewinding.client.gui;

import io.github.bosaifro.rewinding.client.ClientRewindingState;
import io.github.bosaifro.rewinding.client.network.ClientNetworkHandlers;
import io.github.bosaifro.rewinding.network.RewindingPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public class WorldStatesScreen extends Screen {
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private SaveEntryList list;
    private Button restoreButton;
    private Button deleteButton;
    private Button previewButton;
    private String previewHash;
    private boolean deleteArmed;
    private boolean requestedList;

    public WorldStatesScreen() {
        super(Component.translatable("rewinding.gui.browser.title"));
    }

    @Override
    protected void init() {
        list = new SaveEntryList(minecraft, width, height - 60, 30);
        addRenderableWidget(list);

        int y = height - 26;
        restoreButton = addRenderableWidget(Button.builder(Component.translatable("rewinding.gui.browser.restore"), b -> restoreSelected())
                .bounds(width / 2 - 155, y, 100, 20).build());
        deleteButton = addRenderableWidget(Button.builder(Component.translatable("rewinding.gui.browser.delete"), b -> deleteSelected())
                .bounds(width / 2 - 50, y, 100, 20).build());
        previewButton = addRenderableWidget(Button.builder(Component.translatable("rewinding.gui.browser.preview"), b -> previewSelected())
                .bounds(width / 2 + 55, y, 100, 20).build());
        refreshEntries();

        if (!requestedList) {

            requestedList = true;
            ClientNetworkHandlers.trySend(new RewindingPayloads.RequestManifestList());
        }
    }

    public void refreshEntries() {
        String selectedId = list.getSelected() == null ? null : list.getSelected().summary().id();
        list.clear();
        SaveEntryList.Entry reselect = null;
        for (RewindingPayloads.ManifestSummary summary : ClientRewindingState.manifests) {
            SaveEntryList.Entry entry = list.addSummary(summary);
            if (summary.id().equals(selectedId)) reselect = entry;
        }
        list.setSelected(reselect);
        onSelectionChanged();
    }

    private void onSelectionChanged() {
        if (restoreButton == null) return;
        SaveEntryList.Entry selected = list.getSelected();
        restoreButton.active = selected != null;
        deleteButton.active = selected != null;
        previewButton.active = selected != null && !selected.summary().imageHash().isEmpty();
        if (deleteArmed) {
            deleteArmed = false;
            deleteButton.setMessage(Component.translatable("rewinding.gui.browser.delete"));
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(gfx, mouseX, mouseY, partialTick);
        gfx.centeredText(font, title, width / 2, 10, 0xFFFFFFFF);

        if (previewHash != null) {

            gfx.fill(0, 0, width, height, 0xD0000000);
            ThumbnailCache.Loaded tex = ThumbnailCache.get(previewHash);
            if (tex != null) {
                int size = Math.min(width, height) - 40;
                int x = (width - size) / 2;
                int y = (height - size) / 2;
                gfx.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, tex.id(), x, y, 0f, 0f,
                        tex.width(), tex.height(), size, size, tex.width(), tex.height());
            } else {
                gfx.centeredText(font, Component.translatable("rewinding.gui.browser.preview_loading"),
                        width / 2, height / 2, 0xFFA0A0A0);
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (previewHash != null) {
            previewHash = null;
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (previewHash != null) {
            previewHash = null;
            return true;
        }
        return super.keyPressed(event);
    }

    private void restoreSelected() {
        SaveEntryList.Entry selected = list.getSelected();
        if (selected == null) return;
        String id = selected.summary().id();
        Minecraft.getInstance().setScreenAndShow(null);
        ClientNetworkHandlers.trySend(new RewindingPayloads.RestoreManifest(id));
    }

    private void deleteSelected() {
        SaveEntryList.Entry selected = list.getSelected();
        if (selected == null) return;
        if (!deleteArmed) {
            deleteArmed = true;
            deleteButton.setMessage(Component.translatable("rewinding.gui.browser.delete_confirm"));
            return;
        }
        deleteArmed = false;
        deleteButton.setMessage(Component.translatable("rewinding.gui.browser.delete"));
        ClientNetworkHandlers.trySend(new RewindingPayloads.DeleteManifest(selected.summary().id()));
    }

    private void previewSelected() {
        SaveEntryList.Entry selected = list.getSelected();
        if (selected == null || selected.summary().imageHash().isEmpty()) return;
        previewHash = selected.summary().imageHash();

        if (ThumbnailCache.get(previewHash) == null && !ThumbnailCache.alreadyRequested(previewHash)) {
            ClientNetworkHandlers.trySend(new RewindingPayloads.RequestThumbnail(previewHash));
        }
    }

    public class SaveEntryList extends ObjectSelectionList<SaveEntryList.Entry> {
        SaveEntryList(Minecraft minecraft, int width, int height, int y0) {
            super(minecraft, width, height, y0, 26);
        }

        Entry addSummary(RewindingPayloads.ManifestSummary summary) {
            Entry entry = new Entry(summary);
            addEntry(entry);
            return entry;
        }

        void clear() {
            clearEntries();
        }

        @Override
        public void setSelected(Entry entry) {
            super.setSelected(entry);
            WorldStatesScreen.this.onSelectionChanged();
        }

        public class Entry extends ObjectSelectionList.Entry<Entry> {
            private final RewindingPayloads.ManifestSummary summary;

            Entry(RewindingPayloads.ManifestSummary summary) {
                this.summary = summary;
            }

            RewindingPayloads.ManifestSummary summary() {
                return summary;
            }

            @Override
            public void extractContent(GuiGraphicsExtractor gfx, int mouseX, int mouseY, boolean hovered, float partialTick) {
                int x = getContentX();
                int y = getContentY();

                if (!summary.imageHash().isEmpty()) {
                    ThumbnailCache.Loaded tex = ThumbnailCache.get(summary.imageHash());
                    if (tex == null && !ThumbnailCache.alreadyRequested(summary.imageHash())) {
                        ClientNetworkHandlers.trySend(new RewindingPayloads.RequestThumbnail(summary.imageHash()));
                    }
                    if (tex != null) {
                        gfx.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, tex.id(), x, y, 0f, 0f,
                                tex.width(), tex.height(), 24, 24, tex.width(), tex.height());
                    }
                }

                String time = TIME_FORMAT.format(Instant.ofEpochMilli(summary.wallTimeEpochMs()));
                gfx.text(font, summary.name() + "  (" + time + ")", x + 28, y + 2, 0xFFFFFFFF);
                gfx.text(font, "[" + summary.trigger() + "] [" + summary.scope() + "]", x + 28, y + 13, 0xFFA0A0A0);
            }

            @Override
            public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
                SaveEntryList.this.setSelected(this);
                return true;
            }

            @Override
            public Component getNarration() {
                return Component.literal(summary.name());
            }
        }
    }
}
