// Defines the network payloads shared by Rewinding screens and handlers.

package io.github.bosaifro.rewinding.network;

import io.github.bosaifro.rewinding.Rewinding;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

public final class RewindingPayloads {
    private RewindingPayloads() {}

    public record RequestManifestList() implements CustomPacketPayload {
        public static final Type<RequestManifestList> TYPE = new Type<>(Rewinding.id("c2s_request_manifest_list"));
        public static final StreamCodec<ByteBuf, RequestManifestList> CODEC = StreamCodec.unit(new RequestManifestList());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record RecordNow() implements CustomPacketPayload {
        public static final Type<RecordNow> TYPE = new Type<>(Rewinding.id("c2s_record_now"));
        public static final StreamCodec<ByteBuf, RecordNow> CODEC = StreamCodec.unit(new RecordNow());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record RestoreManifest(String id) implements CustomPacketPayload {
        public static final Type<RestoreManifest> TYPE = new Type<>(Rewinding.id("c2s_restore_manifest"));
        public static final StreamCodec<ByteBuf, RestoreManifest> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, RestoreManifest::id, RestoreManifest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record DeleteManifest(String id) implements CustomPacketPayload {
        public static final Type<DeleteManifest> TYPE = new Type<>(Rewinding.id("c2s_delete_manifest"));
        public static final StreamCodec<ByteBuf, DeleteManifest> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, DeleteManifest::id, DeleteManifest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record RequestThumbnail(String hash) implements CustomPacketPayload {
        public static final Type<RequestThumbnail> TYPE = new Type<>(Rewinding.id("c2s_request_thumbnail"));
        public static final StreamCodec<ByteBuf, RequestThumbnail> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, RequestThumbnail::hash, RequestThumbnail::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record InstantUndo() implements CustomPacketPayload {
        public static final Type<InstantUndo> TYPE = new Type<>(Rewinding.id("c2s_instant_undo"));
        public static final StreamCodec<ByteBuf, InstantUndo> CODEC = StreamCodec.unit(new InstantUndo());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SetConfig(boolean recordingEnabled, boolean autoSaveEnabled, int autoSaveIntervalTicks,
                             boolean regionScope, int regionRadiusChunks, boolean preDeathCaptureEnabled,
                             int instantUndoWindowTicks) implements CustomPacketPayload {
        public static final Type<SetConfig> TYPE = new Type<>(Rewinding.id("c2s_set_config"));
        public static final StreamCodec<ByteBuf, SetConfig> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, SetConfig::recordingEnabled,
                ByteBufCodecs.BOOL, SetConfig::autoSaveEnabled,
                ByteBufCodecs.VAR_INT, SetConfig::autoSaveIntervalTicks,
                ByteBufCodecs.BOOL, SetConfig::regionScope,
                ByteBufCodecs.VAR_INT, SetConfig::regionRadiusChunks,
                ByteBufCodecs.BOOL, SetConfig::preDeathCaptureEnabled,
                ByteBufCodecs.VAR_INT, SetConfig::instantUndoWindowTicks,
                SetConfig::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ManifestSummary(String id, String name, String trigger, String scope,
                                   long wallTimeEpochMs, String imageHash) {
        public static final StreamCodec<ByteBuf, ManifestSummary> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ManifestSummary::id,
                ByteBufCodecs.STRING_UTF8, ManifestSummary::name,
                ByteBufCodecs.STRING_UTF8, ManifestSummary::trigger,
                ByteBufCodecs.STRING_UTF8, ManifestSummary::scope,
                ByteBufCodecs.LONG, ManifestSummary::wallTimeEpochMs,
                ByteBufCodecs.STRING_UTF8, ManifestSummary::imageHash,
                ManifestSummary::new);
    }

    public record ManifestList(List<ManifestSummary> entries) implements CustomPacketPayload {
        public static final Type<ManifestList> TYPE = new Type<>(Rewinding.id("s2c_manifest_list"));
        public static final StreamCodec<ByteBuf, ManifestList> CODEC = StreamCodec.composite(
                ByteBufCodecs.collection(ArrayList::new, ManifestSummary.CODEC), ManifestList::entries,
                ManifestList::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ThumbnailData(String hash, byte[] pngBytes) implements CustomPacketPayload {
        public static final Type<ThumbnailData> TYPE = new Type<>(Rewinding.id("s2c_thumbnail_data"));
        public static final StreamCodec<ByteBuf, ThumbnailData> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ThumbnailData::hash,
                ByteBufCodecs.BYTE_ARRAY, ThumbnailData::pngBytes,
                ThumbnailData::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ConfigState(boolean recordingEnabled, boolean autoSaveEnabled, int autoSaveIntervalTicks,
                               boolean regionScope, int regionRadiusChunks, boolean preDeathCaptureEnabled,
                               int instantUndoWindowTicks) implements CustomPacketPayload {
        public static final Type<ConfigState> TYPE = new Type<>(Rewinding.id("s2c_config_state"));
        public static final StreamCodec<ByteBuf, ConfigState> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, ConfigState::recordingEnabled,
                ByteBufCodecs.BOOL, ConfigState::autoSaveEnabled,
                ByteBufCodecs.VAR_INT, ConfigState::autoSaveIntervalTicks,
                ByteBufCodecs.BOOL, ConfigState::regionScope,
                ByteBufCodecs.VAR_INT, ConfigState::regionRadiusChunks,
                ByteBufCodecs.BOOL, ConfigState::preDeathCaptureEnabled,
                ByteBufCodecs.VAR_INT, ConfigState::instantUndoWindowTicks,
                ConfigState::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ActionResult(boolean success, boolean overlay, String key, List<String> args) implements CustomPacketPayload {
        public static final Type<ActionResult> TYPE = new Type<>(Rewinding.id("s2c_action_result"));
        public static final StreamCodec<ByteBuf, ActionResult> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, ActionResult::success,
                ByteBufCodecs.BOOL, ActionResult::overlay,
                ByteBufCodecs.STRING_UTF8, ActionResult::key,
                ByteBufCodecs.collection(ArrayList::new, ByteBufCodecs.STRING_UTF8), ActionResult::args,
                ActionResult::new);

        public static ActionResult of(boolean success, String key, Object... args) {
            return new ActionResult(success, false, key, java.util.Arrays.stream(args).map(String::valueOf).toList());
        }

        public static ActionResult overlayOf(boolean success, String key, Object... args) {
            return new ActionResult(success, true, key, java.util.Arrays.stream(args).map(String::valueOf).toList());
        }

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void registerTypes() {
        var c2s = net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay();
        c2s.register(RequestManifestList.TYPE, RequestManifestList.CODEC);
        c2s.register(RecordNow.TYPE, RecordNow.CODEC);
        c2s.register(RestoreManifest.TYPE, RestoreManifest.CODEC);
        c2s.register(DeleteManifest.TYPE, DeleteManifest.CODEC);
        c2s.register(RequestThumbnail.TYPE, RequestThumbnail.CODEC);
        c2s.register(InstantUndo.TYPE, InstantUndo.CODEC);
        c2s.register(SetConfig.TYPE, SetConfig.CODEC);

        var s2c = net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay();
        s2c.register(ManifestList.TYPE, ManifestList.CODEC);
        s2c.register(ThumbnailData.TYPE, ThumbnailData.CODEC);
        s2c.register(ConfigState.TYPE, ConfigState.CODEC);
        s2c.register(ActionResult.TYPE, ActionResult.CODEC);
    }
}
