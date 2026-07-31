// Defines the saved manifest format for Rewinding snapshots.

package io.github.bosaifro.rewinding.save;

import java.nio.file.Path;
import java.util.List;

public final class SnapshotManifest {
    public int formatVersion = 1;
    public String id;
    public String name;
    public String trigger;
    public String scope;
    public String dimension;
    public long tick;
    public long wallTimeEpochMs;
    public RegionBounds regionBounds;
    public List<ChunkEntry> chunks;
    public String imageRef;
    public PlayerState playerState;

    public transient Path filePath;

    public static final class PlayerState {
        public String uuid;
        public String name;
        public double x, y, z;
        public String dimension;
        public float health;
        public int food;
        public String inventorySnbt;
        public String equipmentSnbt;
        public String effectsSnbt;
        public Integer experienceLevel;
        public Integer totalExperience;
        public Float experienceProgress;
        public String gameMode;
        public Integer selectedSlot;
    }

    public static final class ChunkEntry {
        public int x;
        public int z;
        public String hash;

        public ChunkEntry(int x, int z, String hash) {
            this.x = x;
            this.z = z;
            this.hash = hash;
        }
    }

    public static final class RegionBounds {
        public int x1, y1, z1, x2, y2, z2;
    }
}
