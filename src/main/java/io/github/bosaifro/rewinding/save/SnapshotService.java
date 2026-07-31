// Creates, restores, and deletes Rewinding snapshot manifests.

package io.github.bosaifro.rewinding.save;

import io.github.bosaifro.rewinding.RewindingConstants;
import io.github.bosaifro.rewinding.rewind.RewindScheduler;
import io.github.bosaifro.rewinding.util.AtomicFiles;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class SnapshotService {
    private static final com.google.gson.Gson GSON = new com.google.gson.GsonBuilder().setPrettyPrinting().create();

    private final Path root;
    private final ObjectStore objectStore;
    private final ManifestIndex manifestIndex;

    public SnapshotService(Path root) throws IOException {
        this.root = root;
        this.objectStore = new ObjectStore(root.resolve("objects"));
        this.manifestIndex = ManifestIndex.scan(root.resolve("manifests"));
    }

    public ManifestIndex manifestIndex() {
        return manifestIndex;
    }

    public ObjectStore objectStore() {
        return objectStore;
    }

    public record Result(int chunkCount, int newBlobCount, int reusedBlobCount, SnapshotManifest manifest) {}

    public Result saveFull(MinecraftServer server, ServerLevel level, String name, String trigger) throws IOException {
        return save(level, name, trigger, "full", null, collectChunksAroundAllPlayers(server, level), null);
    }

    public Result saveRegion(ServerLevel level, String name, String trigger, ServerPlayer actor, int radiusChunks) throws IOException {
        return saveRegion(level, name, trigger, actor, radiusChunks, null);
    }

    public Result saveRegion(ServerLevel level, String name, String trigger, ServerPlayer actor, int radiusChunks,
                              SnapshotManifest.PlayerState playerState) throws IOException {
        List<LevelChunk> targets = collectChunksAroundCenter(level, actor.chunkPosition(), radiusChunks);
        SnapshotManifest.RegionBounds bounds = new SnapshotManifest.RegionBounds();
        bounds.x1 = (actor.chunkPosition().x() - radiusChunks) << 4;
        bounds.z1 = (actor.chunkPosition().z() - radiusChunks) << 4;
        bounds.x2 = ((actor.chunkPosition().x() + radiusChunks) << 4) + 15;
        bounds.z2 = ((actor.chunkPosition().z() + radiusChunks) << 4) + 15;
        bounds.y1 = level.getMinY();
        bounds.y2 = level.getMaxY();
        return save(level, name, trigger, "region", bounds, targets, playerState);
    }

    public Result save(ServerLevel level, String name, String trigger, String scope,
                        SnapshotManifest.RegionBounds regionBounds, List<LevelChunk> targets,
                        SnapshotManifest.PlayerState playerState) throws IOException {

        String safeName = sanitizeName(name == null || name.isEmpty() ? trigger : name);

        List<SnapshotManifest.ChunkEntry> entries = new ArrayList<>(targets.size());
        int newBlobs = 0;
        int reusedBlobs = 0;
        for (LevelChunk chunk : targets) {
            CompoundTag tag = ChunkSnapshotCodec.write(level, chunk);
            ObjectStore.PutResult result = objectStore.put(tag);
            if (result.wasNew()) newBlobs++;
            else reusedBlobs++;
            ChunkPos pos = chunk.getPos();
            entries.add(new SnapshotManifest.ChunkEntry(pos.x(), pos.z(), result.hash()));
        }

        SnapshotManifest manifest = new SnapshotManifest();
        manifest.id = UUID.randomUUID().toString();
        manifest.name = safeName;
        manifest.trigger = trigger;
        manifest.scope = scope;
        manifest.dimension = level.dimension().identifier().toString();
        manifest.tick = level.getGameTime();
        manifest.wallTimeEpochMs = Instant.now().toEpochMilli();
        manifest.regionBounds = regionBounds;
        manifest.chunks = entries;
        manifest.imageRef = targets.isEmpty() ? null : renderThumbnail(level, targets);
        manifest.playerState = playerState;

        writeManifestAtomically(manifest, safeName);
        manifestIndex.add(manifest);

        return new Result(targets.size(), newBlobs, reusedBlobs, manifest);
    }

    private String renderThumbnail(ServerLevel level, List<LevelChunk> targets) throws IOException {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (LevelChunk chunk : targets) {
            minX = Math.min(minX, chunk.getPos().x());
            maxX = Math.max(maxX, chunk.getPos().x());
            minZ = Math.min(minZ, chunk.getPos().z());
            maxZ = Math.max(maxZ, chunk.getPos().z());
        }

        BufferedImage image = new BufferedImage(maxX - minX + 1, maxZ - minZ + 1, BufferedImage.TYPE_INT_ARGB);
        for (LevelChunk chunk : targets) {
            int surfaceY = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, 8, 8);
            BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + 8, surfaceY, chunk.getPos().getMinBlockZ() + 8);
            BlockState state = level.getBlockState(pos);
            int argb = state.getMapColor(level, pos).calculateARGBColor(MapColor.Brightness.NORMAL);
            image.setRGB(chunk.getPos().x() - minX, chunk.getPos().z() - minZ, argb);
        }

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);

        CompoundTag blob = new CompoundTag();
        blob.putByteArray("png", bytes.toByteArray());
        return objectStore.put(blob).hash();
    }

    public byte[] getThumbnailBytes(String hash) throws IOException {
        if (!objectStore.contains(hash)) return null;
        CompoundTag blob = objectStore.get(hash);
        return blob.getByteArray("png").orElse(null);
    }

    public boolean restore(MinecraftServer server, ServerPlayer actor, String manifestId, RewindScheduler scheduler) throws IOException {
        SnapshotManifest target = manifestIndex.find(manifestId);
        if (target == null) return false;

        ResourceKey<Level> dimensionKey = ResourceKey.create(Registries.DIMENSION, Identifier.parse(target.dimension));
        ServerLevel level = server.getLevel(dimensionKey);
        if (level == null) return false;

        List<ChunkSnapshotCodec.DecodedChunk> decodedChunks = new ArrayList<>(target.chunks.size());
        for (SnapshotManifest.ChunkEntry entry : target.chunks) {
            decodedChunks.add(ChunkSnapshotCodec.read(objectStore.get(entry.hash)));
        }

        List<LevelChunk> liveChunks = new ArrayList<>(target.chunks.size());
        for (SnapshotManifest.ChunkEntry entry : target.chunks) {
            liveChunks.add(level.getChunk(entry.x, entry.z));
        }

        SnapshotManifest.PlayerState beforePlayerState = null;
        if (target.playerState != null && target.playerState.uuid != null) {
            ServerPlayer owner = findOnlinePlayer(server, target.playerState.uuid);
            if (owner != null) {
                beforePlayerState = PlayerStateCodec.capture(owner);
            }
        }
        save(level, null, "auto_before_restore", target.scope, target.regionBounds, liveChunks, beforePlayerState);

        LongArrayList posList = new LongArrayList();
        IntArrayList beforeList = new IntArrayList();
        IntArrayList afterList = new IntArrayList();
        List<RewindScheduler.BlockEntityRestore> blockEntityRestores = new ArrayList<>();

        for (int i = 0; i < target.chunks.size(); i++) {
            SnapshotManifest.ChunkEntry entry = target.chunks.get(i);
            LevelChunk live = liveChunks.get(i);
            ChunkSnapshotCodec.DecodedChunk decoded = decodedChunks.get(i);
            diffChunk(entry, live, decoded, posList, beforeList, afterList);

            for (CompoundTag beTag : decoded.blockEntities()) {
                BlockPos pos = new BlockPos(beTag.getIntOr("x", 0), beTag.getIntOr("y", 0), beTag.getIntOr("z", 0));
                BlockState expected = decodedStateAt(decoded, pos);
                if (expected.isAir()) continue;
                blockEntityRestores.add(new RewindScheduler.BlockEntityRestore(pos, beTag, Block.getId(expected)));
            }
        }

        long[] tickArr = new long[posList.size()];
        Arrays.fill(tickArr, level.getGameTime());

        return scheduler.startRestore(dimensionKey, posList.toLongArray(), beforeList.toIntArray(),
                afterList.toIntArray(), tickArr, posList.size(), actor.getUUID(), blockEntityRestores, target.playerState);
    }

    private static ServerPlayer findOnlinePlayer(MinecraftServer server, String uuid) {
        try {
            return server.getPlayerList().getPlayer(UUID.fromString(uuid));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static BlockState decodedStateAt(ChunkSnapshotCodec.DecodedChunk decoded, BlockPos pos) {
        PalettedContainer<BlockState> states = decoded.sectionsByY().get(pos.getY() >> 4);
        if (states == null) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        return states.get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    private static void diffChunk(SnapshotManifest.ChunkEntry entry, LevelChunk live, ChunkSnapshotCodec.DecodedChunk decoded,
                                   LongArrayList posList, IntArrayList beforeList, IntArrayList afterList) {
        LevelChunkSection[] liveSections = live.getSections();
        int minSectionY = live.getMinSectionY();

        for (int idx = 0; idx < liveSections.length; idx++) {
            int y = minSectionY + idx;
            PalettedContainer<BlockState> decodedStates = decoded.sectionsByY().get(y);
            LevelChunkSection liveSection = liveSections[idx];
            boolean decodedIsAllAir = decodedStates == null;
            if (decodedIsAllAir && liveSection.hasOnlyAir()) continue;

            PalettedContainer<BlockState> liveStates = liveSection.getStates();
            for (int ly = 0; ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState liveState = liveStates.get(lx, ly, lz);
                        BlockState decodedState = decodedIsAllAir
                                ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
                                : decodedStates.get(lx, ly, lz);
                        int liveId = Block.getId(liveState);
                        int decodedId = Block.getId(decodedState);
                        if (liveId == decodedId) continue;

                        int worldX = (entry.x << 4) + lx;
                        int worldY = (y << 4) + ly;
                        int worldZ = (entry.z << 4) + lz;
                        posList.add(BlockPos.asLong(worldX, worldY, worldZ));
                        beforeList.add(decodedId);
                        afterList.add(liveId);
                    }
                }
            }
        }
    }

    public boolean delete(String manifestId) throws IOException {
        SnapshotManifest target = manifestIndex.find(manifestId);
        if (target == null) return false;

        if (target.filePath != null) {
            Files.deleteIfExists(target.filePath);
        }
        manifestIndex.remove(manifestId);
        return true;
    }

    private static List<LevelChunk> collectChunksAroundAllPlayers(MinecraftServer server, ServerLevel level) {
        LongSet seen = new LongOpenHashSet();
        List<LevelChunk> targets = new ArrayList<>();
        int r = RewindingConstants.SAVE_RADIUS_CHUNKS;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.level() != level) continue;
            targets.addAll(collectChunksAroundCenterDedup(level, player.chunkPosition(), r, seen));
        }
        return targets;
    }

    private static List<LevelChunk> collectChunksAroundCenter(ServerLevel level, ChunkPos center, int radius) {
        return collectChunksAroundCenterDedup(level, center, radius, new LongOpenHashSet());
    }

    private static List<LevelChunk> collectChunksAroundCenterDedup(ServerLevel level, ChunkPos center, int radius, LongSet seen) {
        List<LevelChunk> targets = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(center.x() + dx, center.z() + dz);
                if (chunk != null && seen.add(chunk.getPos().pack())) {
                    targets.add(chunk);
                }
            }
        }
        return targets;
    }

    private void writeManifestAtomically(SnapshotManifest manifest, String safeName) throws IOException {
        Path manifestsDir = root.resolve("manifests");
        Files.createDirectories(manifestsDir);

        String fileBase = manifest.wallTimeEpochMs + "-" + manifest.id.substring(0, 8) + "-" + safeName;
        Path dest = manifestsDir.resolve(fileBase + ".json");
        Path tmp = manifestsDir.resolve(fileBase + ".json.tmp");
        Files.writeString(tmp, GSON.toJson(manifest), StandardCharsets.UTF_8);
        AtomicFiles.move(tmp, dest);
        manifest.filePath = dest;
    }

    static String sanitizeName(String raw) {
        if (raw == null || raw.isEmpty()) return "manual";
        String cleaned = raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "-");
        if (cleaned.length() > 32) cleaned = cleaned.substring(0, 32);
        return cleaned.isEmpty() ? "manual" : cleaned;
    }
}
