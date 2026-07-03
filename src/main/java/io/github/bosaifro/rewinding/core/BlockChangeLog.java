// Records block changes by dimension for later rewind operations.

package io.github.bosaifro.rewinding.core;

import io.github.bosaifro.rewinding.RewindingConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

public final class BlockChangeLog {
    private final Map<ResourceKey<Level>, BlockChangeRingBuffer> buffers = new HashMap<>();
    private boolean replaying;
    private boolean recordingEnabled;

    public void record(ServerLevel level, BlockPos pos, BlockState oldState, BlockState newState) {
        if (replaying || !recordingEnabled || oldState == newState) return;
        assert level.getServer().isSameThread();
        buffers.computeIfAbsent(level.dimension(), k -> new BlockChangeRingBuffer(RewindingConstants.RING_CAPACITY))
                .append(pos.asLong(), Block.getId(oldState), Block.getId(newState), level.getGameTime());
    }

    public void beginReplay() { replaying = true; }
    public void endReplay() { replaying = false; }

    public void setRecordingEnabled(boolean enabled) { this.recordingEnabled = enabled; }
    public boolean isRecordingEnabled() { return recordingEnabled; }

    public BlockChangeRingBuffer bufferFor(ResourceKey<Level> dimension) {
        return buffers.get(dimension);
    }

    public int size(ResourceKey<Level> dimension) {
        BlockChangeRingBuffer b = buffers.get(dimension);
        return b == null ? 0 : b.size();
    }

    public long oldestTick(ResourceKey<Level> dimension) {
        BlockChangeRingBuffer b = buffers.get(dimension);
        return b == null ? -1 : b.oldestTick();
    }

    public void clear() {
        buffers.clear();
    }
}
