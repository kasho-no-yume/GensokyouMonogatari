package com.bitsson.gensokyou.worldgen.scarlet;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;

import static com.bitsson.gensokyou.worldgen.scarlet.ScarletMansion.*;

/** Runs at top-layer modification time. Each generating chunk owns exactly one ninth of a tile. */
public final class ScarletMansionFeature extends Feature<NoneFeatureConfiguration> {
    public static final ScarletMansionFeature INSTANCE = new ScarletMansionFeature();

    private ScarletMansionFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var level = context.level();
        var chunk = new ChunkPos(context.origin());
        int x = chunk.getMinBlockX(), z = chunk.getMinBlockZ();
        if (!GensokyoLayout.inScarletCourt(x, z, 0) || !HakureiShrineLandmark.isGensokyo(level.getLevel())) return false;
        int tile = PLAN.tile(), i = (x - MIN.getX()) / tile, j = (z - MIN.getZ()) / tile;
        var id = Gensokyou.id("scarlet/m_" + i + "_" + j);
        var template = level.getLevel().getStructureManager().get(id).orElse(null);
        if (template == null || !template.getSize().equals(new BlockPos(tile, PLAN.size()[1], tile))) {
            Gensokyou.LOGGER.error("Missing or invalid Scarlet Mansion tile {}", id);
            return false;
        }
        var clip = new BoundingBox(x, MIN.getY(), z, x+15, MIN.getY()+PLAN.size()[1]-1, z+15);
        // Rectangular cuts keep nearly a million repeated air entries out of the template cache.
        for (int[] cut : PLAN.excavations()) {
            var b = bounds(cut);
            if (!clip.intersects(b)) continue;
            for (var p : BlockPos.betweenClosed(Math.max(x, b.minX()), b.minY(), Math.max(z, b.minZ()),
                    Math.min(x+15, b.maxX()), b.maxY(), Math.min(z+15, b.maxZ()))) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        var settings = new StructurePlaceSettings().setBoundingBox(clip).setKnownShape(true).setIgnoreEntities(true)
                .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
        BlockPos pivot = MIN.offset(i*tile, 0, j*tile);
        if (!template.placeInWorld(level, pivot, pivot, settings, context.random(), Block.UPDATE_CLIENTS)) return false;
        for (var chest : PLAN.chests()) {
            var pos = ORIGIN.offset(chest.x(), chest.y(), chest.z());
            if (!clip.isInside(pos)) continue;
            var state = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.byName(chest.facing()));
            level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            RandomizableContainer.setBlockEntityLootTable(level, context.random(), pos,
                    ResourceKey.create(Registries.LOOT_TABLE, Gensokyou.id("chests/scarlet/" + chest.loot())));
        }
        return true;
    }
}
