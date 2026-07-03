// Encodes and restores player state for snapshot manifests.

package io.github.bosaifro.rewinding.save;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;

import java.util.Set;

public final class PlayerStateCodec {
    private PlayerStateCodec() {}

    public static SnapshotManifest.PlayerState capture(ServerPlayer player) {
        SnapshotManifest.PlayerState state = new SnapshotManifest.PlayerState();
        state.uuid = player.getUUID().toString();
        state.name = player.getGameProfile().name();
        state.x = player.getX();
        state.y = player.getY();
        state.z = player.getZ();
        state.dimension = player.level().dimension().identifier().toString();
        state.health = player.getHealth();
        state.food = player.getFoodData().getFoodLevel();

        TagValueOutput invOut = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, player.level().registryAccess());
        player.getInventory().save(invOut.list("Items", ItemStackWithSlot.CODEC));
        state.inventorySnbt = invOut.buildResult().toString();

        TagValueOutput fxOut = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, player.level().registryAccess());
        var fxList = fxOut.list("Effects", MobEffectInstance.CODEC);
        for (MobEffectInstance effect : player.getActiveEffects()) {
            fxList.add(effect);
        }
        state.effectsSnbt = fxOut.buildResult().toString();

        return state;
    }

    public static void apply(ServerLevel level, ServerPlayer player, SnapshotManifest.PlayerState state) {
        player.teleportTo(level, state.x, state.y, state.z, Set.<Relative>of(), player.getYRot(), player.getXRot(), false);
        player.setHealth(state.health);
        player.getFoodData().setFoodLevel(state.food);

        try {
            if (state.inventorySnbt != null) {
                CompoundTag invTag = TagParser.parseCompoundFully(state.inventorySnbt);
                ValueInput invIn = TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), invTag);
                player.getInventory().load(invIn.listOrEmpty("Items", ItemStackWithSlot.CODEC));
            }

            if (state.effectsSnbt != null) {
                CompoundTag fxTag = TagParser.parseCompoundFully(state.effectsSnbt);
                ValueInput fxIn = TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), fxTag);
                player.removeAllEffects();
                for (MobEffectInstance effect : fxIn.listOrEmpty("Effects", MobEffectInstance.CODEC)) {
                    player.addEffect(effect);
                }
            }
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            io.github.bosaifro.rewinding.Rewinding.LOGGER.error("[rewinding] failed to restore player state NBT", e);
        }
    }
}
