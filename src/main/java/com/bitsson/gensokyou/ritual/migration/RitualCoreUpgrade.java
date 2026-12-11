package com.bitsson.gensokyou.ritual.migration;

import com.bitsson.gensokyou.registry.ModDataComponents;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.ritual.RitualBehaviors;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;

/** Pure layout conversion; the original ledger reservation owns the inventory until expansion commits. */
public final class RitualCoreUpgrade {
    private RitualCoreUpgrade() {}

    @Nullable public static ModelRitualLayout targetLayout(MigrationToken token, @Nullable ResourceLocation target) {
        if (target == null) return null;
        var layout = ModelRitualLayout.byId(target.toString());
        return layout != null && layout.pattern().equals(token.pattern()) && layout.level() > token.level() ? layout : null;
    }

    /** Names, item components and migrated settings do not change the ritual's identity. */
    @Nullable public static ModelRitualLayout carriedLayout(ItemStack stack) {
        if (stack.getItem() instanceof ModelRitualCoreItem) return ModelRitualCoreItem.layout(stack);
        if (!stack.is(ModItems.PACKED_RITUAL_ITEM.get())) return null;
        var token = stack.get(ModDataComponents.RITUAL_MIGRATION.get());
        if (token == null) return null;
        var target = stack.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get());
        return target == null ? ModelRitualLayout.all().stream()
                .filter(l -> l.pattern().equals(token.pattern()) && l.level() == token.level()).findFirst().orElse(null)
                : targetLayout(token, target);
    }

    public static boolean available(ServerLevel level, ItemStack stack) {
        if (carriedLayout(stack) == null) return false;
        var token = stack.get(ModDataComponents.RITUAL_MIGRATION.get());
        if (token == null) return true;
        var record = MigrationLedger.get(level).record(token.id());
        if (record == null || record.stage() != MigrationLedger.Stage.SEALED || !record.token().equals(token)) return false;
        try {
            configuration(record, stack.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get()));
            return true;
        } catch (IllegalArgumentException invalidLayout) { return false; }
    }

    /** Retain each real crystal's mode, exact component stacks and long counts in logical slot order. */
    public static CompoundTag configuration(MigrationLedger.Record record, @Nullable ResourceLocation target) {
        CompoundTag original = record.data();
        if (target == null) return original;
        var destination = targetLayout(record.token(), target);
        if (destination == null) throw new IllegalArgumentException("template_changed");
        var source = ModelRitualLayout.fromStructure(original.getCompound("Structure"));
        destination = destination.facing(source.facing());
        if (!source.pattern().equals(destination.pattern()) || source.level() != record.token().level())
            throw new IllegalArgumentException("template_changed");
        boolean vault = source.pattern().equals(RitualBehaviors.WUJINZANG);
        if (vault && source.pedestalPositions(BlockPos.ZERO).size() > destination.pedestalPositions(BlockPos.ZERO).size())
            throw new IllegalArgumentException("capacity");
        CompoundTag oldCells = original.getCompound("Cells"), cells = new CompoundTag();
        String origin = Long.toString(BlockPos.ZERO.asLong());
        if (!oldCells.contains(origin)) throw new IllegalArgumentException("template_changed");
        CompoundTag core = oldCells.getCompound(origin).copy();
        core.put("State", NbtUtils.writeBlockState(destination.targets(BlockPos.ZERO).get(BlockPos.ZERO)));
        cells.put(origin, core);
        Set<String> retained = new HashSet<>(); retained.add(origin);
        var oldSeats = source.pedestalPositions(BlockPos.ZERO);
        var newSeats = destination.pedestalPositions(BlockPos.ZERO);
        for (int n = 0; vault && n < oldSeats.size(); n++) {
            String oldKey = Long.toString(oldSeats.get(n).above().asLong());
            var crystal = oldCells.getCompound(oldKey);
            if (!crystal.getCompound("Config").contains("CrystalContents")) throw new IllegalArgumentException("capacity");
            cells.put(Long.toString(newSeats.get(n).above().asLong()), crystal.copy());
            retained.add(oldKey);
        }
        for (String key : oldCells.getAllKeys()) {
            if (!retained.contains(key) && !oldCells.getCompound(key).getCompound("Config").isEmpty())
                throw new IllegalArgumentException("template_changed");
        }
        CompoundTag result = new CompoundTag();
        result.put("Structure", destination.structure());
        result.put("Cells", cells);
        return result;
    }

    /** Rotate saved relative cells and block facing together; inventories remain attached to their logical seats. */
    public static CompoundTag orientedConfiguration(MigrationLedger.Record record, @Nullable ResourceLocation target,
                                                   net.minecraft.core.Direction facing) {
        var original = configuration(record, target);
        var source = ModelRitualLayout.fromStructure(original.getCompound("Structure"));
        if (source.facing() == facing) return original;
        int turns = com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.turns(facing)
                - com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.turns(source.facing());
        var rotation = switch (Math.floorMod(turns, 4)) {
            case 1 -> net.minecraft.world.level.block.Rotation.CLOCKWISE_90;
            case 2 -> net.minecraft.world.level.block.Rotation.CLOCKWISE_180;
            case 3 -> net.minecraft.world.level.block.Rotation.COUNTERCLOCKWISE_90;
            default -> net.minecraft.world.level.block.Rotation.NONE;
        };
        var cells = new CompoundTag();
        var oldCells = original.getCompound("Cells");
        for (String key : oldCells.getAllKeys()) {
            var offset = com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.rotate(BlockPos.of(Long.parseLong(key)), turns);
            var cell = oldCells.getCompound(key).copy();
            var state = MigrationStructure.readState(cell.getCompound("State")).rotate(rotation);
            if (state.hasProperty(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING))
                state = state.setValue(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING, facing);
            cell.put("State", NbtUtils.writeBlockState(state));
            cells.put(Long.toString(offset.asLong()), cell);
        }
        var result = original.copy();
        result.put("Cells", cells);
        result.put("Structure", source.facing(facing).structure());
        return result;
    }
}
