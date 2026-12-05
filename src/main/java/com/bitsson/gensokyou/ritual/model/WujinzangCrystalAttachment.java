package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.block.entity.CrystalBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.ritual.RitualBehaviors;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The real host stays above its pedestal; both picking and rendering use the authored crystal center. */
public final class WujinzangCrystalAttachment {
    public static Vec3 offset(BlockGetter world, BlockPos position) {
        if (!(world.getBlockEntity(position) instanceof CrystalBlockEntity crystal) || !crystal.hasOwner()) return Vec3.ZERO;
        BlockPos owner = crystal.ownerPos();
        if (world instanceof Level level && (!level.hasChunkAt(owner)
                || !level.dimension().location().toString().equals(crystal.ownerDim()))) return Vec3.ZERO;
        if (!(world.getBlockEntity(owner) instanceof RitualCoreBlockEntity core)) return Vec3.ZERO;
        var layout = ModelRitualLayout.at(core.getBlockState());
        int index = crystal.segment();
        if (layout == null || !layout.pattern().equals(RitualBehaviors.WUJINZANG)
                || index < 0 || index >= layout.slots().size()) return Vec3.ZERO;
        var slot = layout.logicalSlotAt(index);
        if (!owner.offset(slot.cell()).above().equals(position)) return Vec3.ZERO;
        return offset(slot);
    }

    public static Vec3 offset(ModelRitualLayout.Slot slot) {
        return new Vec3(slot.x() / 16 - slot.cell().getX(),
                slot.y() / 16 - .75 - slot.cell().getY() - 1,
                slot.z() / 16 - slot.cell().getZ());
    }

    private WujinzangCrystalAttachment() {}
}
