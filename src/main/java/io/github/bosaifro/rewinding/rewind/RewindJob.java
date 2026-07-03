// Represents one active progressive rewind operation.

package io.github.bosaifro.rewinding.rewind;

import io.github.bosaifro.rewinding.save.SnapshotManifest;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class RewindJob {
    final long[] pos;
    final int[] before;
    final int[] after;
    final long[] tick;
    final int count;
    final ResourceKey<Level> dimension;
    final UUID initiatorUuid;

    int cursor;
    int elapsedTicks;

    final LongSet touched = new LongOpenHashSet();

    final Map<Long, ArrayDeque<Integer>> deferredByPos = new HashMap<>();

    final Map<Long, Integer> deferredSinceTick = new HashMap<>();

    int applied;
    int skippedUnloaded;
    int skippedConflict;
    int lifted;

    List<RewindScheduler.BlockEntityRestore> blockEntityRestores;
    SnapshotManifest.PlayerState playerStateRestore;

    RewindJob(long[] pos, int[] before, int[] after, long[] tick, int count,
              ResourceKey<Level> dimension, UUID initiatorUuid) {
        this.pos = pos;
        this.before = before;
        this.after = after;
        this.tick = tick;
        this.count = count;
        this.dimension = dimension;
        this.initiatorUuid = initiatorUuid;
    }

    boolean isDone() {
        return cursor >= count && deferredByPos.isEmpty();
    }

    int remainingMainEvents() {
        return count - cursor;
    }

    int totalEvents() {
        return count;
    }
}
