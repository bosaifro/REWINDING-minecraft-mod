// Holds client-side Rewinding cache data and preferences.

package io.github.bosaifro.rewinding.client;

import com.google.gson.Gson;
import io.github.bosaifro.rewinding.Rewinding;
import io.github.bosaifro.rewinding.config.RewindingConfig;
import io.github.bosaifro.rewinding.network.RewindingPayloads;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class ClientRewindingState {
    private static final Gson GSON = new Gson();

    public static RewindingPayloads.ConfigState config = new RewindingConfig().toState();
    public static List<RewindingPayloads.ManifestSummary> manifests = List.of();

    public static void resetOnDisconnect() {
        config = new RewindingConfig().toState();
        manifests = List.of();
    }

    public static int chordKeyA = -1;
    public static int chordKeyB = -1;

    public static String chordAction;

    public enum ShortcutAction {
        RECORD_NOW, INSTANT_UNDO, OPEN_BROWSER, OPEN_PANEL
    }

    public static ShortcutAction shortcutActionOrNull() {
        if (chordAction == null) return null;
        try {
            return ShortcutAction.valueOf(chordAction);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static final class Prefs {
        int chordKeyA = -1;
        int chordKeyB = -1;
        String chordAction;
    }

    public static void load() {
        Path path = prefsPath();
        if (!Files.exists(path)) return;
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            Prefs prefs = GSON.fromJson(reader, Prefs.class);
            if (prefs != null) {
                chordKeyA = prefs.chordKeyA >= 0 ? prefs.chordKeyA : -1;
                chordKeyB = prefs.chordKeyB >= 0 ? prefs.chordKeyB : -1;
                chordAction = prefs.chordAction;
                if (chordAction != null && shortcutActionOrNull() == null) {
                    Rewinding.LOGGER.warn("[rewinding] ignoring unknown shortcut action '{}' in client prefs", chordAction);
                    chordAction = null;
                }
            }
        } catch (IOException | com.google.gson.JsonSyntaxException e) {
            Rewinding.LOGGER.warn("[rewinding] ignoring unreadable client prefs: {}", e.getMessage());
        }
    }

    public static void save() {
        Prefs prefs = new Prefs();
        prefs.chordKeyA = chordKeyA;
        prefs.chordKeyB = chordKeyB;
        prefs.chordAction = chordAction;
        try {
            Path path = prefsPath();
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                GSON.toJson(prefs, writer);
            }
        } catch (IOException e) {
            Rewinding.LOGGER.warn("[rewinding] failed to persist client prefs: {}", e.getMessage());
        }
    }

    private static Path prefsPath() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("rewinding-client.json");
    }

    private ClientRewindingState() {}
}
