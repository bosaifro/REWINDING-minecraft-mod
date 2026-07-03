// Stores the world-scoped Rewinding configuration.

package io.github.bosaifro.rewinding.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import io.github.bosaifro.rewinding.Rewinding;
import io.github.bosaifro.rewinding.RewindingConstants;
import io.github.bosaifro.rewinding.network.RewindingPayloads;
import io.github.bosaifro.rewinding.util.AtomicFiles;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class RewindingConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public transient Path path;

    public boolean recordingEnabled = true;
    public boolean autoSaveEnabled = false;
    public int autoSaveIntervalTicks = 6000;
    public boolean regionScope = false;
    public int regionRadiusChunks = RewindingConstants.SAVE_RADIUS_CHUNKS;
    public boolean preDeathCaptureEnabled = true;
    public int instantUndoWindowTicks = 20;

    public static RewindingConfig load(Path path) throws IOException {
        RewindingConfig config;
        if (Files.exists(path)) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                config = GSON.fromJson(reader, RewindingConfig.class);
                if (config == null) config = new RewindingConfig();
            } catch (JsonSyntaxException e) {
                Rewinding.LOGGER.warn("[rewinding] ignoring unreadable config {}, using defaults: {}", path, e.getMessage());
                config = new RewindingConfig();
            }
        } else {
            config = new RewindingConfig();
        }
        config.path = path;
        config.clamp();
        config.save();
        return config;
    }

    public void clamp() {
        autoSaveIntervalTicks = Math.clamp(autoSaveIntervalTicks,
                RewindingConstants.MIN_AUTO_SAVE_INTERVAL_TICKS, RewindingConstants.MAX_AUTO_SAVE_INTERVAL_TICKS);
        regionRadiusChunks = Math.clamp(regionRadiusChunks, 1, RewindingConstants.MAX_REGION_RADIUS_CHUNKS);
        instantUndoWindowTicks = Math.clamp(instantUndoWindowTicks, 1, RewindingConstants.MAX_INSTANT_UNDO_WINDOW_TICKS);
    }

    public RewindingPayloads.ConfigState toState() {
        return new RewindingPayloads.ConfigState(recordingEnabled, autoSaveEnabled, autoSaveIntervalTicks,
                regionScope, regionRadiusChunks, preDeathCaptureEnabled, instantUndoWindowTicks);
    }

    public void save() throws IOException {
        Files.createDirectories(path.getParent());
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
        AtomicFiles.move(tmp, path);
    }
}
