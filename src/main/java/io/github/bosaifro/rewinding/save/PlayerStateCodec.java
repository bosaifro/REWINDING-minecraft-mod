// Encodes and restores player state for snapshot manifests.

package io.github.bosaifro.rewinding.save;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;

import java.util.Set;

public final class PlayerStateCodec {
    private static final EquipmentSlot[] RESTORED_EQUIPMENT_SLOTS = {
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET,
            EquipmentSlot.OFFHAND
    };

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
        state.experienceLevel = player.experienceLevel;
        state.totalExperience = player.totalExperience;
        state.experienceProgress = player.experienceProgress;
        state.gameMode = player.gameMode().getName();
        state.selectedSlot = player.getInventory().getSelectedSlot();

        TagValueOutput invOut = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, player.level().registryAccess());
        player.getInventory().save(invOut.list("Items", ItemStackWithSlot.CODEC));
        state.inventorySnbt = invOut.buildResult().toString();

        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, player.level().registryAccess());
        CompoundTag equipment = new CompoundTag();
        for (EquipmentSlot slot : RESTORED_EQUIPMENT_SLOTS) {
            ItemStack stack = player.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                equipment.store(slot.getName(), ItemStack.CODEC, ops, stack);
            }
        }
        state.equipmentSnbt = equipment.toString();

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

            if (state.equipmentSnbt != null) {
                CompoundTag equipment = TagParser.parseCompoundFully(state.equipmentSnbt);
                RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, level.registryAccess());
                for (EquipmentSlot slot : RESTORED_EQUIPMENT_SLOTS) {
                    ItemStack stack = equipment.read(slot.getName(), ItemStack.CODEC, ops).orElse(ItemStack.EMPTY);
                    player.setItemSlot(slot, stack);
                }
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

        if (state.experienceLevel != null) player.experienceLevel = state.experienceLevel;
        if (state.totalExperience != null) player.totalExperience = state.totalExperience;
        if (state.experienceProgress != null) {
            player.experienceProgress = Math.clamp(state.experienceProgress, 0.0F, 1.0F);
        }
        if (state.experienceLevel != null || state.totalExperience != null || state.experienceProgress != null) {
            player.connection.send(new ClientboundSetExperiencePacket(
                    player.experienceProgress, player.totalExperience, player.experienceLevel));
        }
        if (state.gameMode != null) {
            player.setGameMode(GameType.byName(state.gameMode, GameType.DEFAULT_MODE));
        }
        if (state.selectedSlot != null) {
            int selectedSlot = Math.clamp(
                    state.selectedSlot, 0, Inventory.getSelectionSize() - 1);
            player.getInventory().setSelectedSlot(selectedSlot);
            player.connection.send(new ClientboundSetHeldSlotPacket(selectedSlot));
        }
        player.inventoryMenu.broadcastChanges();
    }
}
