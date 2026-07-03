// Holds per-server Rewinding state and lifecycle setup.

package io.github.bosaifro.rewinding;

import io.github.bosaifro.rewinding.config.RewindingConfig;
import io.github.bosaifro.rewinding.core.BlockChangeLog;
import io.github.bosaifro.rewinding.rewind.RewindScheduler;
import io.github.bosaifro.rewinding.save.SnapshotService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class RewindingState {
    private static final Map<MinecraftServer, RewindingState> STATES = new ConcurrentHashMap<>();

    private final BlockChangeLog log = new BlockChangeLog();
    private final RewindScheduler scheduler = new RewindScheduler();
    private final SnapshotService snapshots;
    private final RewindingConfig config;

    public int autoSaveTickCounter;

    private RewindingState(SnapshotService snapshots, RewindingConfig config) {
        this.snapshots = snapshots;
        this.config = config;
    }

    public static RewindingState get(MinecraftServer server) {
        return STATES.get(server);
    }

    public static RewindingState create(MinecraftServer server) {
        java.nio.file.Path root = server.getWorldPath(LevelResource.ROOT).resolve("rewinding");
        SnapshotService snapshots;
        RewindingConfig config;
        try {
            snapshots = new SnapshotService(root);
            config = RewindingConfig.load(root.resolve("config.json"));
        } catch (java.io.IOException e) {
            throw new RuntimeException("Failed to initialize the Rewinding CAS store", e);
        }
        RewindingState state = new RewindingState(snapshots, config);
        state.log.setRecordingEnabled(config.recordingEnabled);
        STATES.put(server, state);
        return state;
    }

    public static void remove(MinecraftServer server) {
        RewindingState state = STATES.remove(server);
        if (state != null) {
            state.scheduler.dropActiveJob();
            state.log.clear();
        }
        io.github.bosaifro.rewinding.player.PlayerVitalsTracker.clearAll();
    }

    public BlockChangeLog log() {
        return log;
    }

    public RewindScheduler scheduler() {
        return scheduler;
    }

    public SnapshotService snapshots() {
        return snapshots;
    }

    public RewindingConfig config() {
        return config;
    }
}
