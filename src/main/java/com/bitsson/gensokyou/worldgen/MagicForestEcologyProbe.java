package com.bitsson.gensokyou.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Optional;

/** Actual-chunk transects run alongside the established dual-seed material/proportion assertions. */
public final class MagicForestEcologyProbe {
    private MagicForestEcologyProbe() {}

    public static void verify(ServerLevel level) throws IOException {
        var layout = new GensokyoLayout(level.getSeed());
        var placement = new PlacementContext(level, level.getChunkSource().getGenerator(), Optional.empty());
        var clearance = new LandmarkClearanceFilter();
        var random = RandomSource.create(level.getSeed());
        var region = GensokyoLayout.Region.MAGIC_FOREST;
        List<MagicForestMicrozones.Patch> patches = new ArrayList<>();
        for (int cx = Math.floorDiv(region.anchorX() - 640, 160); cx <= Math.floorDiv(region.anchorX() + 640, 160); cx++) {
            for (int cz = Math.floorDiv(region.anchorZ() - 640, 160); cz <= Math.floorDiv(region.anchorZ() + 640, 160); cz++) {
                var patch = MagicForestMicrozones.patch(level.getSeed(), cx, cz);
                boolean forest = true;
                for (int dx : new int[]{-72, 0, 72}) {
                    for (int dz : new int[]{-64, 0, 64}) {
                        if (layout.regionAt(patch.x() + dx, patch.z() + dz) != region) forest = false;
                    }
                }
                if (forest) patches.add(patch);
            }
        }
        patches.sort(Comparator.comparingLong(p -> (long) (p.x() - region.anchorX()) * (p.x() - region.anchorX())
                + (long) (p.z() - region.anchorZ()) * (p.z() - region.anchorZ())));
        var samples = new EnumMap<MagicForestMicrozones.Kind, Integer>(MagicForestMicrozones.Kind.class);
        var crowns = new EnumMap<MagicForestMicrozones.Kind, Integer>(MagicForestMicrozones.Kind.class);
        List<String> rows = new ArrayList<>();
        rows.add("seed,kind,center_x,center_z,offset_x,strength,ground_y,base_y,canopy_columns");
        int hollowColumns = 0, waterColumns = 0, fallenLogs = 0, researchBlocks = 0, gaugeMarks = 0, surveyPosts = 0;
        for (var patch : patches) {
            if (samples.getOrDefault(patch.kind(), 0) >= 3) continue;
            // Include one eligible trace patch of each relevant kind, rather than hoping nine random cores contain both.
            if (patch.kind() != MagicForestMicrozones.Kind.THICKET && samples.getOrDefault(patch.kind(), 0) == 0
                    && !patch.researchTrace()) continue;
            // Reject any patch whose sample would cross a landmark reserve, using the shared policy.
            boolean reserved = false;
            for (int dx : new int[]{-64, 0, 64}) {
                for (int dz : new int[]{-56, 0, 56}) {
                    if (!clearance.shouldPlace(placement, random, new BlockPos(patch.x() + dx, 90, patch.z() + dz))) reserved = true;
                }
            }
            if (reserved) continue;
            int canopy = canopyColumns(level, patch.x(), patch.z());
            crowns.merge(patch.kind(), canopy, Integer::sum);
            samples.merge(patch.kind(), 1, Integer::sum);
            for (int dx = -patch.radiusX() - 8; dx <= patch.radiusX() + 8; dx += 4) {
                int x = patch.x() + dx, z = patch.z();
                level.getChunk(x >> 4, z >> 4);
                var sample = MagicForestMicrozones.sample(level.getSeed(), x, z);
                int y = MagicForestEcologyFeature.groundY(level, x, z);
                int baseY = level.getChunkSource().getGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                        level, level.getChunkSource().randomState()) - 1;
                if (patch.kind() == MagicForestMicrozones.Kind.MUSHROOM_HOLLOW && sample.strength() > 0.9
                        && y <= baseY - 2) hollowColumns++;
                rows.add(level.getSeed() + "," + patch.kind() + "," + patch.x() + "," + patch.z() + "," + dx
                        + "," + sample.strength() + "," + y + "," + baseY + "," + canopy);
            }
            // Inspect the local natural feature and research props, without requiring a prop at every patch.
            for (int dx = -7; dx <= 7; dx++) {
                for (int dz = -7; dz <= 7; dz++) {
                    int x = patch.x() + dx, z = patch.z() + dz;
                    int y = MagicForestEcologyFeature.groundY(level, x, z);
                    if (!level.getFluidState(new BlockPos(x, y + 1, z)).isEmpty()) waterColumns++;
                    for (int h = 0; h <= 6; h++) {
                        var state = level.getBlockState(new BlockPos(x, y + h, z));
                        if (state.is(BlockTags.LOGS) && state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS)
                                && state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS)
                                != net.minecraft.core.Direction.Axis.Y) fallenLogs++;
                        if (state.is(Blocks.STRIPPED_DARK_OAK_LOG) || state.is(Blocks.STONE_BUTTON)
                                || state.is(Blocks.CHAIN)) researchBlocks++;
                        if (state.is(Blocks.STONE_BUTTON)) gaugeMarks++;
                        if (state.is(Blocks.CHAIN)) surveyPosts++;
                    }
                }
            }
            if (samples.values().stream().mapToInt(Integer::intValue).sum() == 9) break;
        }
        Path directory = level.getServer().getWorldPath(LevelResource.ROOT).resolve("gensokyo-layout-exports");
        Files.createDirectories(directory);
        Path report = directory.resolve("forest-transects-" + level.getSeed() + ".csv");
        Files.write(report, rows);
        for (var kind : new MagicForestMicrozones.Kind[]{MagicForestMicrozones.Kind.GLADE,
                MagicForestMicrozones.Kind.MUSHROOM_HOLLOW, MagicForestMicrozones.Kind.THICKET}) {
            if (samples.getOrDefault(kind, 0) < 3) throw new AssertionError("Missing forest transect samples: " + samples);
        }
        if (crowns.get(MagicForestMicrozones.Kind.THICKET) <= crowns.get(MagicForestMicrozones.Kind.GLADE) + 12
                || hollowColumns < 6 || fallenLogs < 9 || waterColumns == 0 || gaugeMarks == 0 || surveyPosts == 0) {
            throw new AssertionError("Forest silhouettes/details failed: crowns=" + crowns + " hollowColumns=" + hollowColumns
                    + " fallenLogs=" + fallenLogs + " water=" + waterColumns + " research=" + researchBlocks
                    + " gaugeMarks=" + gaugeMarks + " surveyPosts=" + surveyPosts + " csv=" + report);
        }
        System.out.println("GENSOKYO_FOREST_ECOLOGY_PROBE PASS seed=" + level.getSeed() + " samples=" + samples
                + " canopyColumns=" + crowns + " hollowColumns=" + hollowColumns + " fallenLogs=" + fallenLogs
                + " water=" + waterColumns + " research=" + researchBlocks + " gaugeMarks=" + gaugeMarks
                + " surveyPosts=" + surveyPosts + " csv=" + report);
    }

    private static int canopyColumns(ServerLevel level, int x, int z) {
        int columns = 0;
        for (int dx = -12; dx <= 12; dx += 4) {
            for (int dz = -12; dz <= 12; dz += 4) {
                int px = x + dx, pz = z + dz;
                level.getChunk(px >> 4, pz >> 4);
                int y = MagicForestEcologyFeature.groundY(level, px, pz);
                for (int h = 12; h <= 48; h++) {
                    if (level.getBlockState(new BlockPos(px, y + h, pz)).is(BlockTags.LEAVES)) {
                        columns++;
                        break;
                    }
                }
            }
        }
        return columns;
    }
}
