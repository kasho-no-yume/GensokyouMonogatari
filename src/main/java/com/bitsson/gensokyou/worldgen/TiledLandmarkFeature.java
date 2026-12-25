package com.bitsson.gensokyou.worldgen;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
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

import java.util.List;

/** Runs at top-layer modification time. Each generating chunk owns exactly one ninth of a tile. */
public final class TiledLandmarkFeature extends Feature<NoneFeatureConfiguration> {
    public record Chest(int x, int y, int z, String facing, String loot) {}
    private final String folder;
    private final BlockPos origin, min, size;
    private final int tile;
    private final List<BoundingBox> cuts;
    private final List<Chest> chests;

    public TiledLandmarkFeature(String folder, BlockPos origin, BlockPos min, int[] size, int tile,
                                List<int[]> excavations, List<Chest> chests) {
        super(NoneFeatureConfiguration.CODEC);
        this.folder = folder;
        this.origin = origin;
        this.min = min;
        this.size = new BlockPos(size[0], size[1], size[2]);
        this.tile = tile;
        this.cuts = excavations.stream().map(c -> BoundingBox.fromCorners(origin.offset(c[0], c[1], c[2]),
                origin.offset(c[3], c[4], c[5]))).toList();
        this.chests = chests;
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var level = context.level();
        var chunk = new ChunkPos(context.origin());
        int x = chunk.getMinBlockX(), z = chunk.getMinBlockZ();
        int dx = x - min.getX(), dz = z - min.getZ();
        if (dx < 0 || dz < 0 || dx >= size.getX() || dz >= size.getZ()
                || !HakureiShrineLandmark.isGensokyo(level.getLevel())) return false;
        int i = dx / tile, j = dz / tile;
        var id = Gensokyou.id(folder + "/m_" + i + "_" + j);
        var template = level.getLevel().getStructureManager().get(id).orElse(null);
        if (template == null || !template.getSize().equals(new BlockPos(tile, size.getY(), tile))) {
            Gensokyou.LOGGER.error("Missing or invalid landmark tile {}", id);
            return false;
        }
        var clip = new BoundingBox(x, min.getY(), z, x+15, min.getY()+size.getY()-1, z+15);
        // Rectangular cuts keep nearly a million repeated air entries out of the template cache.
        for (var b : cuts) {
            if (!clip.intersects(b)) continue;
            for (var p : BlockPos.betweenClosed(Math.max(x, b.minX()), b.minY(), Math.max(z, b.minZ()),
                    Math.min(x+15, b.maxX()), b.maxY(), Math.min(z+15, b.maxZ()))) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        var settings = new StructurePlaceSettings().setBoundingBox(clip).setKnownShape(true).setIgnoreEntities(true)
                .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
        BlockPos pivot = min.offset(i*tile, 0, j*tile);
        if (!template.placeInWorld(level, pivot, pivot, settings, context.random(), Block.UPDATE_CLIENTS)) return false;
        for (var chest : chests) {
            var pos = origin.offset(chest.x(), chest.y(), chest.z());
            if (!clip.isInside(pos)) continue;
            var state = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.byName(chest.facing()));
            level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            RandomizableContainer.setBlockEntityLootTable(level, context.random(), pos,
                    ResourceKey.create(Registries.LOOT_TABLE, Gensokyou.id("chests/" + folder + "/" + chest.loot())));
        }
        return true;
    }
}
