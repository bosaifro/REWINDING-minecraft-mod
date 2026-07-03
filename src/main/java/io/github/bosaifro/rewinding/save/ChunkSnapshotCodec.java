// Encodes and decodes saved chunk snapshots.

package io.github.bosaifro.rewinding.save;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ChunkSnapshotCodec {
    private ChunkSnapshotCodec() {}

    public static final Codec<PalettedContainer<BlockState>> BLOCK_STATES_CODEC =
            PalettedContainer.codecRW(
                    BlockState.CODEC,
                    Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY),
                    Blocks.AIR.defaultBlockState());

    public static CompoundTag write(ServerLevel level, LevelChunk chunk) {
        CompoundTag root = new CompoundTag();
        root.putInt("v", 1);
        root.putInt("xPos", chunk.getPos().x());
        root.putInt("zPos", chunk.getPos().z());
        root.putInt("minSectionY", chunk.getMinSectionY());

        ListTag sections = new ListTag();
        LevelChunkSection[] secs = chunk.getSections();
        for (int i = 0; i < secs.length; i++) {
            CompoundTag sectionTag = new CompoundTag();
            sectionTag.putInt("y", chunk.getMinSectionY() + i);
            if (!secs[i].hasOnlyAir()) {
                sectionTag.put("block_states",
                        BLOCK_STATES_CODEC.encodeStart(NbtOps.INSTANCE, secs[i].getStates()).getOrThrow());
            }
            sections.add(sectionTag);
        }
        root.put("sections", sections);

        ListTag blockEntities = new ListTag();
        for (BlockPos pos : chunk.getBlockEntitiesPos()) {
            CompoundTag tag = chunk.getBlockEntityNbtForSaving(pos, level.registryAccess());
            if (tag != null) {
                tag.remove("keepPacked");
                blockEntities.add(tag);
            }
        }
        root.put("block_entities", blockEntities);
        return root;
    }

    public record DecodedChunk(int xPos, int zPos, Map<Integer, PalettedContainer<BlockState>> sectionsByY,
                                List<CompoundTag> blockEntities) {}

    public static DecodedChunk read(CompoundTag root) throws IOException {
        int version = root.getIntOr("v", 0);
        if (version != 1) {
            throw new IOException("unsupported chunk snapshot version " + version + " (expected 1)");
        }
        int xPos = root.getIntOr("xPos", 0);
        int zPos = root.getIntOr("zPos", 0);

        Map<Integer, PalettedContainer<BlockState>> sectionsByY = new HashMap<>();
        try {
            for (CompoundTag sectionTag : root.getListOrEmpty("sections").compoundStream().toList()) {
                int y = sectionTag.getIntOr("y", 0);
                sectionTag.getCompound("block_states").ifPresent(stateTag -> {
                    PalettedContainer<BlockState> container =
                            BLOCK_STATES_CODEC.parse(NbtOps.INSTANCE, stateTag).getOrThrow();
                    sectionsByY.put(y, container);
                });
            }
        } catch (RuntimeException e) {
            throw new IOException("corrupt chunk snapshot blob", e);
        }

        List<CompoundTag> blockEntities = root.getListOrEmpty("block_entities").compoundStream().toList();
        return new DecodedChunk(xPos, zPos, sectionsByY, blockEntities);
    }
}
