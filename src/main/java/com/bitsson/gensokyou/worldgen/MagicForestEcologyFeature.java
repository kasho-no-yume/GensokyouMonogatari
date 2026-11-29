package com.bitsson.gensokyou.worldgen;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.SpiritPlantBlock;
import com.bitsson.gensokyou.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GlowLichenBlock;
import net.minecraft.world.level.block.HangingRootsBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.Optional;

/** Chunk-local soil shaping after ores but before trees, then natural details and sparse research traces. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class MagicForestEcologyFeature extends Feature<NoneFeatureConfiguration> {
    private static final MagicForestEcologyFeature FLOOR = new MagicForestEcologyFeature(true);
    private static final MagicForestEcologyFeature DETAILS = new MagicForestEcologyFeature(false);
    private static final LandmarkClearanceFilter CLEARANCE = new LandmarkClearanceFilter();
    private final boolean floor;

    private MagicForestEcologyFeature(boolean floor) {
        super(NoneFeatureConfiguration.CODEC);
        this.floor = floor;
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.FEATURE, Gensokyou.id("magic_forest_floor"), () -> FLOOR);
        event.register(Registries.FEATURE, Gensokyou.id("magic_forest_details"), () -> DETAILS);
        event.register(Registries.PLACEMENT_MODIFIER_TYPE, Gensokyou.id("magic_forest_vegetation"),
                () -> MagicForestVegetationFilter.TYPE);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var placement = new PlacementContext(context.level(), context.chunkGenerator(), Optional.empty());
        return floor ? shapeFloor(context, placement) : decorate(context, placement);
    }

    private static boolean forest(WorldGenLevel level, BlockPos pos) {
        return level.getBiome(pos).unwrapKey()
                .map(key -> key.location().equals(Gensokyou.id("magic_forest"))).orElse(false);
    }

    private static boolean clear(FeaturePlaceContext<?> context, PlacementContext placement, BlockPos pos) {
        return forest(context.level(), pos) && CLEARANCE.shouldPlace(placement, context.random(), pos);
    }

    private static boolean soil(BlockState state) {
        return state.is(ModBlocks.FOREST_HUMUS.get()) || state.is(ModBlocks.GENSOKYO_DIRT.get())
                || state.is(ModBlocks.GENSOKYO_GRASS_BLOCK.get()) || state.is(ModBlocks.SPIRIT_SOIL.get());
    }

    private static BlockState natural(String path) {
        return BuiltInRegistries.BLOCK.get(Gensokyou.id(path)).defaultBlockState();
    }

    /** Ignore trunks and ground plants when finding the walking surface after the tree pass. */
    static int groundY(WorldGenLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        var pos = new BlockPos.MutableBlockPos();
        while (y > level.getMinBuildHeight()) {
            BlockState state = level.getBlockState(pos.set(x, y, z));
            if (!state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES)
                    && !state.canBeReplaced() && !undergrowth(state)) break;
            y--;
        }
        return y;
    }

    private static boolean shapeFloor(FeaturePlaceContext<?> context, PlacementContext placement) {
        var level = context.level();
        int minX = (context.origin().getX() >> 4) << 4;
        int minZ = (context.origin().getZ() >> 4) << 4;
        boolean changed = false;
        for (int x = minX; x < minX + 16; x++) {
            for (int z = minZ; z < minZ + 16; z++) {
                var sample = MagicForestMicrozones.sample(level.getSeed(), x, z);
                if (sample.kind() == MagicForestMicrozones.Kind.WOODLAND) continue;
                int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
                BlockPos top = new BlockPos(x, y, z);
                if (y <= GensokyoLayout.SEA_LEVEL || !soil(level.getBlockState(top))
                        || !level.getFluidState(top.above()).isEmpty() || !clear(context, placement, top.above())) continue;
                int depth = sample.depression();
                // Never excavate an exposed cave, structure, or mineral. Ore placement has already run.
                boolean solid = true;
                for (int d = 1; d <= depth + 1; d++) {
                    BlockState below = level.getBlockState(top.below(d));
                    if (!soil(below) && !below.is(ModBlocks.GENSOKYO_STONE.get())) solid = false;
                }
                if (!solid) continue;
                for (int d = 0; d < depth; d++) level.setBlock(top.below(d), Blocks.AIR.defaultBlockState(), 2);
                BlockState surface = ModBlocks.FOREST_HUMUS.get().defaultBlockState();
                if (sample.kind() == MagicForestMicrozones.Kind.GLADE
                        && Math.floorMod(MagicForestMicrozones.hash(level.getSeed(), x, z), 7) < 2) {
                    surface = ModBlocks.GENSOKYO_GRASS_BLOCK.get().defaultBlockState();
                }
                level.setBlock(top.below(depth), surface, 2);
                changed = true;
            }
        }
        return changed;
    }

    private static boolean decorate(FeaturePlaceContext<?> context, PlacementContext placement) {
        int minX = (context.origin().getX() >> 4) << 4;
        int minZ = (context.origin().getZ() >> 4) << 4;
        var level = context.level();
        var patch = MagicForestMicrozones.patch(level.getSeed(), Math.floorDiv(minX + 8, MagicForestMicrozones.CELL_SIZE),
                Math.floorDiv(minZ + 8, MagicForestMicrozones.CELL_SIZE));
        boolean changed = false;
        if (patch.x() >= minX && patch.x() < minX + 16 && patch.z() >= minZ && patch.z() < minZ + 16) {
            int y = groundY(level, patch.x(), patch.z());
            BlockPos center = new BlockPos(patch.x(), y + 1, patch.z());
            if (patch.kind() == MagicForestMicrozones.Kind.MUSHROOM_HOLLOW) {
                // An old living trunk or a small slope at the patch anchor must not make the entire hollow dry.
                for (int[] offset : new int[][]{{0, 0}, {4, 0}, {-4, 0}, {0, 4}, {0, -4}, {4, 4}, {-4, -4}}) {
                    int x = center.getX() + offset[0], z = center.getZ() + offset[1];
                    BlockPos pool = new BlockPos(x, groundY(level, x, z) + 1, z);
                    if (safeFootprint(context, placement, pool, 7) && hollowPool(context, pool, patch.researchTrace())) {
                        changed = true;
                        break;
                    }
                }
            } else if (safeFootprint(context, placement, center, 7)) {
                switch (patch.kind()) {
                    case GLADE -> {
                        changed = fallenLog(context, center, true);
                        if (patch.researchTrace()) changed |= observationPost(context, center.offset(0, 0, 4));
                    }
                    default -> { }
                }
            }
        }
        // A few old fallen stems also occur between patches, without a research prop at every stop.
        long hash = MagicForestMicrozones.hash(level.getSeed(), minX >> 4, minZ >> 4);
        if (Math.floorMod(hash, 24) == 0) {
            int x = minX + 8, z = minZ + 8;
            var sample = MagicForestMicrozones.sample(level.getSeed(), x, z);
            BlockPos center = new BlockPos(x, groundY(level, x, z) + 1, z);
            if (sample.kind() == MagicForestMicrozones.Kind.WOODLAND && safeFootprint(context, placement, center, 6)) {
                changed |= fallenLog(context, center, false);
            }
        }
        changed |= decorateOldTrunks(context, placement, minX, minZ);
        return changed;
    }

    private static boolean safeFootprint(FeaturePlaceContext<?> context, PlacementContext placement,
                                         BlockPos center, int radius) {
        var level = context.level();
        // Check the entire footprint against the shared filter, including biome edges and future landmark buffers.
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = center.getX() + dx, z = center.getZ() + dz;
                int y = groundY(level, x, z);
                BlockPos ground = new BlockPos(x, y, z);
                if (y < GensokyoLayout.SEA_LEVEL - 8 || !soil(level.getBlockState(ground))
                        || !level.getFluidState(ground.above()).isEmpty()
                        || !clear(context, placement, ground.above())) return false;
            }
        }
        // The actual log/pool preflight checks its narrower support area; a hillside beside it is harmless.
        return true;
    }

    private static boolean replaceable(WorldGenLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return level.getFluidState(pos).isEmpty() && (state.canBeReplaced() || undergrowth(state));
    }

    /** Native forest undergrowth may omit the replaceable flag despite having no collision. */
    static boolean undergrowth(BlockState state) {
        return state.getBlock() instanceof SpiritPlantBlock || state.getBlock() instanceof GlowLichenBlock
                || state.getBlock() instanceof HangingRootsBlock;
    }

    private static boolean fallenLog(FeaturePlaceContext<?> context, BlockPos center, boolean rootPlate) {
        var level = context.level();
        boolean alongX = context.random().nextBoolean();
        int y = 0;
        for (int d = -4; d <= 4; d++) {
            int x = center.getX() + (alongX ? d : 0), z = center.getZ() + (alongX ? 0 : d);
            y = Math.max(y, groundY(level, x, z) + 1);
        }
        BlockPos[] log = new BlockPos[9];
        for (int d = -4; d <= 4; d++) {
            log[d + 4] = new BlockPos(center.getX() + (alongX ? d : 0), y, center.getZ() + (alongX ? 0 : d));
            if (!replaceable(level, log[d + 4])) return false;
            if (y - groundY(level, log[d + 4].getX(), log[d + 4].getZ()) > 3) return false;
        }
        var wood = natural("starcrown_log").setValue(BlockStateProperties.AXIS,
                alongX ? Direction.Axis.X : Direction.Axis.Z);
        for (BlockPos pos : log) {
            level.setBlock(pos, wood, 2);
            plant(level, pos.relative(alongX ? Direction.NORTH : Direction.WEST), "magic_mushroom");
        }
        if (rootPlate) {
            BlockPos root = log[0];
            for (int h = 1; h <= 2; h++) {
                if (replaceable(level, root.above(h))) level.setBlock(root.above(h), natural("starcrown_log"), 2);
            }
            for (Direction side : alongX ? new Direction[]{Direction.NORTH, Direction.SOUTH}
                    : new Direction[]{Direction.EAST, Direction.WEST}) {
                BlockPos foot = root.relative(side);
                if (replaceable(level, foot)) level.setBlock(foot, ModBlocks.FOREST_HUMUS.get().defaultBlockState(), 2);
            }
        }
        return true;
    }

    private static boolean hollowPool(FeaturePlaceContext<?> context, BlockPos center, boolean research) {
        var level = context.level();
        int waterY = Integer.MAX_VALUE;
        int bankY = Integer.MIN_VALUE;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int y = groundY(level, center.getX() + dx, center.getZ() + dz);
                waterY = Math.min(waterY, y - 1);
                bankY = Math.max(bankY, y);
                for (int h = 1; h <= 3; h++) {
                    if (!replaceable(level, new BlockPos(center.getX() + dx, y + h, center.getZ() + dz))) return false;
                }
            }
        }
        if (bankY - waterY > 3) return false;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int x = center.getX() + dx, z = center.getZ() + dz;
                for (int y = waterY - 1; y <= groundY(level, x, z); y++) {
                    BlockState old = level.getBlockState(new BlockPos(x, y, z));
                    if (!soil(old) && !old.is(ModBlocks.GENSOKYO_STONE.get())) return false;
                }
            }
        }
        BlockState humus = ModBlocks.FOREST_HUMUS.get().defaultBlockState();
        // Only nine water columns, with a sealed native-humus floor and banks. The dark humus gives blackwater.
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int x = center.getX() + dx, z = center.getZ() + dz;
                boolean interior = Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
                int surface = groundY(level, x, z);
                level.setBlock(new BlockPos(x, waterY - 1, z), humus, 2);
                level.setBlock(new BlockPos(x, waterY, z), interior ? Blocks.WATER.defaultBlockState() : humus, 2);
                if (interior) {
                    for (int y = waterY + 1; y <= surface; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                } else {
                    plant(level, new BlockPos(x, surface + 1, z), "magic_mushroom");
                }
            }
        }
        // A wet horizontal stem is the shortcut across the pool; both ends rest on its banks.
        for (int dx : new int[]{-3, 3}) {
            int x = center.getX() + dx;
            for (int y = groundY(level, x, center.getZ()) + 1; y <= bankY; y++) {
                level.setBlock(new BlockPos(x, y, center.getZ()), natural("starcrown_log"), 2);
            }
        }
        for (int dx = -3; dx <= 3; dx++) {
            level.setBlock(new BlockPos(center.getX() + dx, bankY + 1, center.getZ()),
                    natural("starcrown_log").setValue(BlockStateProperties.AXIS, Direction.Axis.X), 2);
        }
        if (research) {
            gauge(level, new BlockPos(center.getX() - 2, waterY + 1, center.getZ() - 2), Direction.SOUTH);
            gauge(level, new BlockPos(center.getX() + 2, waterY + 1, center.getZ() - 2), Direction.SOUTH);
        }
        return true;
    }

    private static void gauge(WorldGenLevel level, BlockPos base, Direction facing) {
        for (int h = 0; h <= 3; h++) level.setBlock(base.above(h), Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState(), 2);
        // Alternating pale marks remain readable at the three old waterlines; these are ordinary harvestable props.
        for (int h = 0; h <= 2; h++) {
            level.setBlock(base.above(h).relative(facing), Blocks.STONE_BUTTON.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, facing), 2);
        }
    }

    private static boolean observationPost(FeaturePlaceContext<?> context, BlockPos base) {
        var level = context.level();
        base = new BlockPos(base.getX(), groundY(level, base.getX(), base.getZ()) + 1, base.getZ());
        for (int h = 0; h <= 2; h++) if (!replaceable(level, base.above(h))) return false;
        if (!replaceable(level, base.offset(1, 2, 0)) || !replaceable(level, base.offset(2, 2, 0))
                || !replaceable(level, base.offset(2, 1, 0))) return false;
        level.setBlock(base, Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 2);
        level.setBlock(base.above(), Blocks.DARK_OAK_FENCE.defaultBlockState(), 2);
        // Broken offset crossarm reads as a leaning, abandoned survey stake without a sign or loot container.
        for (int dx = 0; dx <= 2; dx++) level.setBlock(base.offset(dx, 2, 0),
                Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X), 2);
        level.setBlock(base.offset(2, 1, 0), Blocks.CHAIN.defaultBlockState(), 2);
        return true;
    }

    private static void plant(WorldGenLevel level, BlockPos pos, String path) {
        BlockState state = natural(path);
        if (replaceable(level, pos) && state.canSurvive(level, pos)) level.setBlock(pos, state, 2);
    }

    private static boolean decorateOldTrunks(FeaturePlaceContext<?> context, PlacementContext placement, int minX, int minZ) {
        var level = context.level();
        boolean changed = false;
        for (int x = minX + 1; x < minX + 15; x++) {
            for (int z = minZ + 1; z < minZ + 15; z++) {
                var sample = MagicForestMicrozones.sample(level.getSeed(), x, z);
                if (sample.kind() != MagicForestMicrozones.Kind.THICKET || sample.strength() < 0.5
                        || Math.floorMod(MagicForestMicrozones.hash(level.getSeed(), x >> 1, z >> 1), 5) != 0) continue;
                int y = groundY(level, x, z) + 1;
                BlockPos base = new BlockPos(x, y, z);
                if (!clear(context, placement, base) || !level.getBlockState(base).is(BlockTags.LOGS)) continue;
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    BlockPos pos = base.relative(side).above(2);
                    if (!clear(context, placement, pos)) continue;
                    var bracket = natural("ear_bracket").setValue(MultifaceBlock.getFaceProperty(side.getOpposite()), true);
                    if (replaceable(level, pos) && bracket.canSurvive(level, pos)) {
                        level.setBlock(pos, bracket, 2);
                        changed = true;
                    }
                    // The hanging roots block requires a sturdy ceiling; an old branch supplies it naturally.
                    for (int h = 7; h <= 13; h++) {
                        BlockPos vine = base.relative(side).above(h);
                        if (clear(context, placement, vine)) plant(level, vine, "bead_vine");
                    }
                    plant(level, base.relative(side), "bluecurl_fern");
                }
            }
        }
        return changed;
    }
}
