package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.block.entity.ModelRitualPartBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.ritual.migration.RitualMigration;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Remove the v1 deck sampler's obsolete, inventory-free surface proxies after loading. */
public final class YumewatariDeckRepair {
    private YumewatariDeckRepair() {}

    public static boolean obsolete(ModelRitualPartBlockEntity part) {
        if (!part.getBlockState().is(ModBlocks.YUMEWATARI_CIRCLE_PART.get())) return false;
        var layout = part.layout();
        var offset = part.offset();
        return layout != null && layout.version() == 1 && offset != null && offset.getY() == 1
                && layout.anchorBlockId().toString().equals("gensokyou:yumewatari_circle")
                && !layout.cells().containsKey(offset) && layout.clearance().contains(offset);
    }

    public static void removeObsoletePart(ServerLevel world, BlockPos pos) {
        if (!(world.getBlockEntity(pos) instanceof ModelRitualPartBlockEntity part) || !obsolete(part)) return;
        var anchor = pos.subtract(part.offset());
        // Do not force-load an owner or interrupt a migration transaction. A scheduled
        // block tick retries only this known obsolete proxy, not the whole assembly.
        if (!world.hasChunkAt(anchor) || RitualMigration.writing(world)) {
            world.scheduleTick(pos, part.getBlockState().getBlock(), 20);
            return;
        }
        if (ModelRitualLayout.at(world.getBlockState(anchor)) != part.layout()
                || !(world.getBlockEntity(anchor) instanceof RitualCoreBlockEntity core)) return;
        if (core.migrationBlocked()) {
            world.scheduleTick(pos, part.getBlockState().getBlock(), 20);
            return;
        }
        world.removeBlock(pos, false);
    }
}
