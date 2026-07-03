// Handles server-side Rewinding requests from clients.

package io.github.bosaifro.rewinding.network;

import io.github.bosaifro.rewinding.Rewinding;
import io.github.bosaifro.rewinding.RewindingState;
import io.github.bosaifro.rewinding.config.RewindingConfig;
import io.github.bosaifro.rewinding.core.BlockChangeCursor;
import io.github.bosaifro.rewinding.core.BlockChangeRingBuffer;
import io.github.bosaifro.rewinding.rewind.RewindScheduler;
import io.github.bosaifro.rewinding.save.SnapshotManifest;
import io.github.bosaifro.rewinding.save.SnapshotService;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class ServerNetworkHandlers {
    private ServerNetworkHandlers() {}

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(RewindingPayloads.RequestManifestList.TYPE,
                (payload, ctx) -> sendManifestListAndConfig(ctx.server(), ctx.player()));

        ServerPlayNetworking.registerGlobalReceiver(RewindingPayloads.RecordNow.TYPE,
                (payload, ctx) -> recordNow(ctx.server(), ctx.player()));

        ServerPlayNetworking.registerGlobalReceiver(RewindingPayloads.RestoreManifest.TYPE,
                (payload, ctx) -> restoreManifest(ctx.server(), ctx.player(), payload.id()));

        ServerPlayNetworking.registerGlobalReceiver(RewindingPayloads.DeleteManifest.TYPE,
                (payload, ctx) -> deleteManifest(ctx.server(), ctx.player(), payload.id()));

        ServerPlayNetworking.registerGlobalReceiver(RewindingPayloads.RequestThumbnail.TYPE,
                (payload, ctx) -> sendThumbnail(ctx.server(), ctx.player(), payload.hash()));

        ServerPlayNetworking.registerGlobalReceiver(RewindingPayloads.InstantUndo.TYPE,
                (payload, ctx) -> instantUndo(ctx.server(), ctx.player()));

        ServerPlayNetworking.registerGlobalReceiver(RewindingPayloads.SetConfig.TYPE,
                (payload, ctx) -> setConfig(ctx.server(), ctx.player(), payload));
    }

    private static boolean canManage(MinecraftServer server, ServerPlayer player) {
        return server.isSingleplayerOwner(player.nameAndId())
                || server.getPlayerList().isOp(player.nameAndId());
    }

    private static boolean rejectUnlessManager(MinecraftServer server, ServerPlayer player) {
        if (canManage(server, player)) return false;
        reply(player, false, "rewinding.msg.no_permission");
        return true;
    }

    private static boolean rejectIfRewindActive(RewindScheduler scheduler, ServerPlayer player) {
        if (!scheduler.hasActiveJob()) return false;
        reply(player, false, "rewinding.msg.rewind_in_progress",
                scheduler.activeJobApplied(), scheduler.activeJobTotal());
        return true;
    }

    private static void reply(ServerPlayer player, boolean success, String key, Object... args) {
        ServerPlayNetworking.send(player, RewindingPayloads.ActionResult.of(success, key, args));
    }

    private static void sendManifestListAndConfig(MinecraftServer server, ServerPlayer player) {
        RewindingState state = RewindingState.get(server);
        if (state == null) return;

        List<RewindingPayloads.ManifestSummary> summaries = new ArrayList<>();
        for (SnapshotManifest m : state.snapshots().manifestIndex().all()) {
            summaries.add(new RewindingPayloads.ManifestSummary(
                    m.id, m.name, m.trigger, m.scope, m.wallTimeEpochMs, m.imageRef == null ? "" : m.imageRef));
        }
        ServerPlayNetworking.send(player, new RewindingPayloads.ManifestList(summaries));
        ServerPlayNetworking.send(player, state.config().toState());
    }

    private static void recordNow(MinecraftServer server, ServerPlayer player) {
        RewindingState state = RewindingState.get(server);
        if (state == null) return;
        if (rejectUnlessManager(server, player)) return;

        if (rejectIfRewindActive(state.scheduler(), player)) return;
        ServerLevel level = player.level();
        RewindingConfig config = state.config();
        try {
            SnapshotService.Result result = config.regionScope
                    ? state.snapshots().saveRegion(level, null, "manual", player, config.regionRadiusChunks)
                    : state.snapshots().saveFull(server, level, null, "manual");
            reply(player, true, "rewinding.msg.saved",
                    result.chunkCount(), result.newBlobCount(), result.reusedBlobCount());
            sendManifestListAndConfig(server, player);
        } catch (IOException e) {
            Rewinding.LOGGER.error("[rewinding] record-now failed", e);
            reply(player, false, "rewinding.msg.save_failed");
        }
    }

    private static void sendThumbnail(MinecraftServer server, ServerPlayer player, String hash) {
        RewindingState state = RewindingState.get(server);
        if (state == null) return;
        try {
            byte[] bytes = state.snapshots().getThumbnailBytes(hash);
            if (bytes != null) {
                ServerPlayNetworking.send(player, new RewindingPayloads.ThumbnailData(hash, bytes));
            }
        } catch (IOException e) {
            Rewinding.LOGGER.warn("[rewinding] could not read thumbnail {}: {}", hash, e.getMessage());
        }
    }

    private static void restoreManifest(MinecraftServer server, ServerPlayer player, String id) {
        RewindingState state = RewindingState.get(server);
        if (state == null) return;
        if (rejectUnlessManager(server, player)) return;
        RewindScheduler scheduler = state.scheduler();
        if (rejectIfRewindActive(scheduler, player)) return;
        try {
            boolean started = state.snapshots().restore(server, player, id, scheduler);
            if (started) reply(player, true, "rewinding.msg.restoring");
            else reply(player, false, "rewinding.msg.restore_not_found");
        } catch (Exception e) {

            Rewinding.LOGGER.error("[rewinding] restore({}) failed", id, e);
            reply(player, false, "rewinding.msg.restore_failed");
        }
    }

    private static void deleteManifest(MinecraftServer server, ServerPlayer player, String id) {
        RewindingState state = RewindingState.get(server);
        if (state == null) return;
        if (rejectUnlessManager(server, player)) return;
        try {
            boolean removed = state.snapshots().delete(id);
            if (removed) reply(player, true, "rewinding.msg.deleted");
            else reply(player, false, "rewinding.msg.delete_not_found");
            if (removed) sendManifestListAndConfig(server, player);
        } catch (IOException e) {
            Rewinding.LOGGER.error("[rewinding] delete({}) failed", id, e);
            reply(player, false, "rewinding.msg.delete_failed");
        }
    }

    private static void setConfig(MinecraftServer server, ServerPlayer player, RewindingPayloads.SetConfig payload) {
        RewindingState state = RewindingState.get(server);
        if (state == null) return;
        if (rejectUnlessManager(server, player)) return;
        RewindingConfig config = state.config();
        config.recordingEnabled = payload.recordingEnabled();
        config.autoSaveEnabled = payload.autoSaveEnabled();
        config.autoSaveIntervalTicks = payload.autoSaveIntervalTicks();
        config.regionScope = payload.regionScope();
        config.regionRadiusChunks = payload.regionRadiusChunks();
        config.preDeathCaptureEnabled = payload.preDeathCaptureEnabled();
        config.instantUndoWindowTicks = payload.instantUndoWindowTicks();
        config.clamp();

        state.log().setRecordingEnabled(config.recordingEnabled);
        boolean persisted = true;
        try {
            config.save();
        } catch (IOException e) {
            Rewinding.LOGGER.error("[rewinding] failed to persist config", e);
            persisted = false;
        }

        ServerPlayNetworking.send(player, config.toState());
        if (persisted) {
            ServerPlayNetworking.send(player, RewindingPayloads.ActionResult.overlayOf(true, "rewinding.msg.config_applied"));
        } else {
            reply(player, false, "rewinding.msg.config_save_failed");
        }
    }

    private static void instantUndo(MinecraftServer server, ServerPlayer player) {
        RewindingState state = RewindingState.get(server);
        if (state == null) return;
        if (rejectUnlessManager(server, player)) return;
        RewindScheduler scheduler = state.scheduler();
        if (rejectIfRewindActive(scheduler, player)) return;

        ResourceKey<Level> dimension = player.level().dimension();
        BlockChangeRingBuffer buffer = state.log().bufferFor(dimension);
        if (buffer == null || buffer.size() == 0) {
            reply(player, false, "rewinding.msg.no_events");
            return;
        }

        long minTick = player.level().getGameTime() - state.config().instantUndoWindowTicks;
        LongArrayList posList = new LongArrayList();
        IntArrayList beforeList = new IntArrayList();
        IntArrayList afterList = new IntArrayList();
        LongArrayList tickList = new LongArrayList();
        BlockChangeCursor cursor = new BlockChangeCursor();
        while (buffer.popNewestIf(minTick, cursor)) {
            posList.add(cursor.packedPos);
            beforeList.add(cursor.before);
            afterList.add(cursor.after);
            tickList.add(cursor.tick);
        }

        if (posList.isEmpty()) {
            reply(player, false, "rewinding.msg.no_recent_events", state.config().instantUndoWindowTicks);
            return;
        }

        boolean started = scheduler.start(dimension, posList.toLongArray(), beforeList.toIntArray(),
                afterList.toIntArray(), tickList.toLongArray(), posList.size(), player.getUUID());
        if (started) reply(player, true, "rewinding.msg.rewind_started", posList.size());
        else reply(player, false, "rewinding.msg.rewind_start_failed");
    }
}
