package com.bitsson.gensokyou.ritual.migration;

import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.*;

/** Known structure BEs only. Full originals are rollback evidence, not expansion configuration. */
public final class MigrationContents {
    private MigrationContents() {}

    public static CompoundTag snapshot(ServerLevel level, Collection<BlockPos> positions) {
        CompoundTag result = new CompoundTag();
        for (BlockPos pos : positions) {
            CompoundTag cell = new CompoundTag();
            cell.put("State", NbtUtils.writeBlockState(level.getBlockState(pos)));
            BlockEntity be = level.getBlockEntity(pos);
            if (be != null) cell.put("BE", be.saveWithFullMetadata(level.registryAccess()));
            result.put(Long.toString(pos.asLong()), cell);
        }
        return result;
    }

    public static boolean supported(BlockEntity be) {
        return be == null || be instanceof RitualCoreBlockEntity || be instanceof RitualPedestalBlockEntity || be instanceof ModelRitualPartBlockEntity
                || be instanceof CrystalBlockEntity || be instanceof FurnaceBlockEntity
                || be instanceof BlastFurnaceBlockEntity || be instanceof BrewingStandBlockEntity
                || be instanceof DecoratedPotBlockEntity || be instanceof BannerBlockEntity;
    }

    public static CompoundTag export(ServerLevel level, BlockEntity be, List<ItemStack> drops) {
        CompoundTag config = new CompoundTag();
        if (be == null) return config;
        if (!supported(be)) throw new IllegalArgumentException("unsupported_block_entity");
        CompoundTag original = be.saveWithFullMetadata(level.registryAccess());
        if (original.contains("LootTable")) throw new IllegalArgumentException("unsupported_block_entity");
        if (be instanceof RitualCoreBlockEntity core) {
            config = core.migrationConfiguration();
            if (!original.getCompound("components").isEmpty()) config.put("ItemComponents", original.getCompound("components").copy());
            add(drops, core.batteryStack());
            for (int i = 0; i < RitualCoreBlockEntity.MAX_EXTRA_SLOTS; i++) add(drops, core.extraSlot(i));
        } else if (be instanceof RitualPedestalBlockEntity pedestal) {
            add(drops, com.bitsson.gensokyou.ritual.doll.DollJobLedger.contents(pedestal));
        } else if (be instanceof ModelRitualPartBlockEntity) {
            // Ownership is regenerated from the selected versioned layout at the destination.
        } else if (be instanceof CrystalBlockEntity crystal) {
            config.put("CrystalContents", crystal.exportContents());
        } else {
            if (be instanceof Container container) {
                for (int slot = 0; slot < container.getContainerSize(); slot++) add(drops, container.getItem(slot));
            }
            for (String key : List.of("CustomName", "Lock", "patterns", "sherds")) {
                if (original.contains(key)) config.put(key, original.get(key).copy());
            }
            CompoundTag components = original.getCompound("components");
            CompoundTag keep = new CompoundTag();
            for (String key : List.of("minecraft:custom_name", "minecraft:banner_patterns", "minecraft:pot_decorations")) {
                if (components.contains(key)) keep.put(key, components.get(key).copy());
            }
            if (!keep.isEmpty()) config.put("components", keep);
        }
        return config;
    }

    public static DataComponentMap itemComponents(CompoundTag config, HolderLookup.Provider registries) {
        var components = DataComponentMap.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE),
                config.getCompound("ItemComponents")).getOrThrow();
        return DataComponentMap.builder().addAll(components).set(ModDataComponents.MODEL_RITUAL_LAYOUT.get(), null)
                .set(ModDataComponents.RITUAL_MIGRATION.get(), null).build();
    }

    public static BlockState idleState(BlockState state, BlockEntity be) {
        if (be instanceof AbstractFurnaceBlockEntity && state.hasProperty(BlockStateProperties.LIT)) {
            return state.setValue(BlockStateProperties.LIT, false);
        }
        if (be instanceof BrewingStandBlockEntity) {
            for (var property : List.of(BlockStateProperties.HAS_BOTTLE_0, BlockStateProperties.HAS_BOTTLE_1, BlockStateProperties.HAS_BOTTLE_2)) {
                state = state.setValue(property, false);
            }
        }
        return state;
    }

    public static ListTag writeDrops(List<ItemStack> drops, ServerLevel level) {
        ListTag list = new ListTag();
        drops.stream().filter(stack -> !stack.isEmpty()).forEach(stack -> list.add(stack.save(level.registryAccess())));
        return list;
    }

    private static void add(List<ItemStack> drops, ItemStack stack) {
        if (!stack.isEmpty()) drops.add(stack.copy());
    }
}
