// Runs progressive rewind jobs on the server tick.

package io.github.bosaifro.rewinding.rewind;

import io.github.bosaifro.rewinding.Rewinding;
import io.github.bosaifro.rewinding.RewindingConstants;
import io.github.bosaifro.rewinding.RewindingState;
import io.github.bosaifro.rewinding.network.RewindingPayloads;
import io.github.bosaifro.rewinding.save.PlayerStateCodec;
import io.github.bosaifro.rewinding.save.SnapshotManifest;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class RewindScheduler {

    private static final int REPLAY_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS;

    private RewindJob activeJob;

    public boolean hasActiveJob() {
        return activeJob != null;
    }

    public int activeJobApplied() {
        return activeJob == null ? 0 : activeJob.applied;
    }

    public int activeJobTotal() {
        return activeJob == null ? 0 : activeJob.totalEvents();
    }

    public boolean start(ResourceKey<Level> dimension, long[] pos, int[] before, int[] after, long[] tick,
                          int count, UUID initiatorUuid) {
        if (activeJob != null) return false;
        activeJob = new RewindJob(pos, before, after, tick, count, dimension, initiatorUuid);
        return true;
    }

    public record BlockEntityRestore(BlockPos pos, CompoundTag tag, int expectedStateId) {}

    public boolean startRestore(ResourceKey<Level> dimension, long[] pos, int[] before, int[] after, long[] tick,
                                 int count, UUID initiatorUuid, List<BlockEntityRestore> blockEntityRestores,
                                 SnapshotManifest.PlayerState playerStateRestore) {
        if (activeJob != null) return false;
        RewindJob job = new RewindJob(pos, before, after, tick, count, dimension, initiatorUuid);
        job.blockEntityRestores = blockEntityRestores;
        job.playerStateRestore = playerStateRestore;
        activeJob = job;
        return true;
    }

    public void dropActiveJob() {
        activeJob = null;
    }

    public void tick(MinecraftServer server) {
        if (activeJob == null) return;
        RewindJob job = activeJob;

        RewindingState state = RewindingState.get(server);
        if (state == null) {
            activeJob = null;
            return;
        }
        ServerLevel level = server.getLevel(job.dimension);
        if (level == null) {
            activeJob = null;
            return;
        }

        job.elapsedTicks++;
        int[] effectsBudget = {RewindingConstants.MAX_EFFECTS_PER_TICK};

        state.log().beginReplay();
        try {
            retryDeferred(level, job, effectsBudget);

            if (job.cursor < job.count) {
                int remainingTicks = Math.max(1, RewindingConstants.TARGET_DURATION_TICKS - job.elapsedTicks);
                int batch = (int) Math.clamp(
                        (long) Math.ceil((double) job.remainingMainEvents() / (double) remainingTicks),
                        1, RewindingConstants.MAX_EVENTS_PER_TICK);

                for (int i = 0; i < batch && job.cursor < job.count; i++) {
                    int idx = job.cursor;
                    job.cursor++;
                    if (job.deferredByPos.containsKey(job.pos[idx])) {

                        deferEvent(job, idx);
                        continue;
                    }
                    boolean withEffects = effectsBudget[0] > 0;
                    boolean resolved = applyEvent(level, job, idx, withEffects, false);
                    if (resolved && withEffects) effectsBudget[0]--;
                    if (!resolved) deferEvent(job, idx);
                }
            }
        } finally {
            state.log().endReplay();
        }

        if (job.isDone()) {
            state.log().beginReplay();
            try {
                finish(server, level, job);
                activeJob = null;
            } finally {
                state.log().endReplay();
            }
        } else if (job.elapsedTicks % RewindingConstants.PROGRESS_REPORT_INTERVAL_TICKS == 0) {
            ServerPlayer initiator = findPlayer(server, job.initiatorUuid);
            if (initiator != null) {
                ServerPlayNetworking.send(initiator, RewindingPayloads.ActionResult.overlayOf(true,
                        "rewinding.msg.rewind_progress", job.applied, job.totalEvents()));
            }
        }
    }

    private void retryDeferred(ServerLevel level, RewindJob job, int[] effectsBudget) {
        if (job.deferredByPos.isEmpty()) return;
        Iterator<Map.Entry<Long, ArrayDeque<Integer>>> it = job.deferredByPos.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, ArrayDeque<Integer>> entry = it.next();
            long posKey = entry.getKey();
            ArrayDeque<Integer> queue = entry.getValue();
            int since = job.deferredSinceTick.getOrDefault(posKey, job.elapsedTicks);
            boolean forceLift = (job.elapsedTicks - since) >= RewindingConstants.SUFFOCATE_RETRY_TICKS;

            boolean progressed = false;
            while (!queue.isEmpty()) {
                boolean withEffects = effectsBudget[0] > 0;
                boolean resolved = applyEvent(level, job, queue.peekFirst(), withEffects, forceLift);
                if (!resolved) break;
                if (withEffects) effectsBudget[0]--;
                queue.pollFirst();
                progressed = true;
            }
            if (queue.isEmpty()) {
                it.remove();
                job.deferredSinceTick.remove(posKey);
            } else if (progressed) {
                job.deferredSinceTick.put(posKey, job.elapsedTicks);
            }
        }
    }

    private void deferEvent(RewindJob job, int idx) {
        long p = job.pos[idx];
        job.deferredByPos.computeIfAbsent(p, k -> new ArrayDeque<>()).addLast(idx);
        job.deferredSinceTick.putIfAbsent(p, job.elapsedTicks);
    }

    private boolean applyEvent(ServerLevel level, RewindJob job, int idx, boolean withEffects, boolean forceLift) {
        long packed = job.pos[idx];
        BlockPos pos = BlockPos.of(packed);
        if (!level.isLoaded(pos)) {
            job.skippedUnloaded++;
            return true;
        }

        BlockState current = level.getBlockState(pos);
        if (Block.getId(current) != job.after[idx]) {
            job.skippedConflict++;
            return true;
        }

        BlockState target = Block.stateById(job.before[idx]);
        if (!target.isAir()) {
            List<LivingEntity> blockers = level.getEntitiesOfClass(LivingEntity.class, new AABB(pos));
            if (!blockers.isEmpty()) {
                if (!forceLift) return false;
                for (LivingEntity e : blockers) liftEntity(level, e, pos);
                job.lifted += blockers.size();
            }
        }

        level.setBlock(pos, target, REPLAY_FLAGS);
        job.touched.add(packed);
        if (withEffects) {
            if (target.isAir()) {
                level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(current));
            } else {
                SoundType st = target.getSoundType();
                level.playSound(null, pos, st.getPlaceSound(), SoundSource.BLOCKS,
                        (st.getVolume() + 1.0F) / 2.0F, st.getPitch() * 0.8F);
            }
        }
        job.applied++;
        return true;
    }

    private void liftEntity(ServerLevel level, LivingEntity entity, BlockPos blocked) {
        for (int dy = 1; dy <= RewindingConstants.LIFT_SEARCH_UP; dy++) {
            BlockPos foot = blocked.offset(0, dy, 0);
            BlockPos head = blocked.offset(0, dy + 1, 0);
            if (level.getBlockState(foot).isAir() && level.getBlockState(head).isAir()) {
                entity.teleportTo(foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5);
                return;
            }
        }
    }

    private void finish(MinecraftServer server, ServerLevel level, RewindJob job) {
        for (long packed : job.touched) {
            BlockPos p = BlockPos.of(packed);
            level.updateNeighborsAt(p, level.getBlockState(p).getBlock());
        }

        if (job.blockEntityRestores != null) {
            for (BlockEntityRestore restore : job.blockEntityRestores) {

                if (!level.isLoaded(restore.pos())) continue;
                BlockState current = level.getBlockState(restore.pos());

                if (Block.getId(current) != restore.expectedStateId()) continue;
                BlockEntity be = BlockEntity.loadStatic(restore.pos(), current, restore.tag(), level.registryAccess());
                if (be != null) level.setBlockEntity(be);
            }
        }

        if (job.playerStateRestore != null) {

            ServerPlayer owner = findOwner(server, job.playerStateRestore.uuid);
            ServerLevel vitalsLevel = resolveLevel(server, job.playerStateRestore.dimension);
            if (owner != null && vitalsLevel != null) {
                PlayerStateCodec.apply(vitalsLevel, owner, job.playerStateRestore);
            } else {
                Rewinding.LOGGER.info("[rewinding] skipping player-state restore for {}: {}",
                        job.playerStateRestore.name, owner == null ? "player offline" : "dimension missing");
            }
        }

        ServerPlayer initiator = findPlayer(server, job.initiatorUuid);
        if (initiator != null) {
            ServerPlayNetworking.send(initiator, RewindingPayloads.ActionResult.of(true,
                    "rewinding.msg.rewind_done", job.applied, job.skippedConflict, job.skippedUnloaded, job.lifted));
        } else {
            Rewinding.LOGGER.info("[rewinding] rewind finished: applied={} skippedConflict={} skippedUnloaded={} lifted={} (initiator offline)",
                    job.applied, job.skippedConflict, job.skippedUnloaded, job.lifted);
        }
    }

    private static ServerPlayer findOwner(MinecraftServer server, String uuidString) {
        if (uuidString == null) return null;
        try {
            return findPlayer(server, UUID.fromString(uuidString));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static ServerLevel resolveLevel(MinecraftServer server, String dimensionId) {
        if (dimensionId == null) return null;
        try {
            return server.getLevel(net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION,
                    net.minecraft.resources.Identifier.parse(dimensionId)));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static ServerPlayer findPlayer(MinecraftServer server, UUID uuid) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getUUID().equals(uuid)) return p;
        }
        return null;
    }
}
