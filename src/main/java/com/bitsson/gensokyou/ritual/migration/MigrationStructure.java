package com.bitsson.gensokyou.ritual.migration;

import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.WujinzangRecovery;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/** Template-relative, sparse material capture. AIR is a constraint; IGNORE is never a write. */
public final class MigrationStructure {
    private MigrationStructure() {}

    /** Match without requesting chunks. Known mismatches rule out a tier even if its distant cells are unloaded. */
    public static Optional<RitualMatch> matchLoaded(Level world, BlockPos anchor) {
        var modelLayout = com.bitsson.gensokyou.ritual.model.ModelRitualLayout.at(world.getBlockState(anchor));
        if (modelLayout != null) {
            if (modelLayout.cells().keySet().stream().anyMatch(offset -> !world.hasChunkAt(anchor.offset(offset)))) throw new IllegalArgumentException("unloaded");
            return Optional.ofNullable(com.bitsson.gensokyou.block.ModelRitualAssembly.match(world, anchor));
        }
        for (RitualPattern pattern : RitualPatternLoader.all()) {
            for (int tier = pattern.levels().size() - 1; tier >= 0; tier--) {
                var slice = pattern.levels().get(tier);
                for (int rotation = 0; rotation < 4; rotation++) {
                    boolean missing = false, mismatch = false;
                    int maxTier = 0;
                    Map<Character, List<BlockPos>> keyed = new HashMap<>();
                    for (var entry : slice.blocks()) {
                        BlockPos pos = anchor.offset(orient(offset(entry), rotation));
                        if (!world.hasChunkAt(pos)) { missing = true; continue; }
                        var state = world.getBlockState(pos);
                        if (!pattern.palette().get(entry.key()).test(state) || entry.orientation() != null
                                && !Orientation.matches(state, Orientation.rotateBy(entry.orientation(), rotation))) {
                            mismatch = true;
                            break;
                        }
                        maxTier = Math.max(maxTier, com.bitsson.gensokyou.registry.ModBlocks.tierOf(state.getBlock()));
                        keyed.computeIfAbsent(entry.key(), key -> new ArrayList<>()).add(pos);
                    }
                    if (mismatch) continue;
                    if (missing) throw new IllegalArgumentException("unloaded");
                    return Optional.of(new RitualMatch(pattern.id(), slice.level(), anchor.immutable(), keyed, maxTier));
                }
            }
        }
        return Optional.empty();
    }

    public static BlockPos orient(BlockPos offset, int rotation) {
        return switch (Math.floorMod(rotation, 4)) {
            case 0 -> offset;
            case 1 -> new BlockPos(-offset.getZ(), offset.getY(), offset.getX());
            case 2 -> new BlockPos(-offset.getX(), offset.getY(), -offset.getZ());
            default -> new BlockPos(offset.getZ(), offset.getY(), -offset.getX());
        };
    }

    public static String fingerprint(RitualPattern pattern, int tier) {
        CompoundTag canonical = new CompoundTag();
        canonical.putString("Pattern", pattern.id().toString());
        canonical.putInt("Anchor", pattern.anchorKey());
        ListTag palette = new ListTag();
        pattern.palette().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            CompoundTag item = new CompoundTag();
            item.putInt("Key", entry.getKey());
            item.putString("Kind", entry.getValue().kind().name());
            if (entry.getValue().block() != null) item.putString("Block", BuiltInRegistries.BLOCK.getKey(entry.getValue().block()).toString());
            if (entry.getValue().tag() != null) item.putString("Tag", entry.getValue().tag().location().toString());
            palette.add(item);
        });
        canonical.put("Palette", palette);
        ListTag cells = new ListTag();
        for (var entry : slice(pattern, tier).blocks()) {
            CompoundTag item = new CompoundTag();
            item.putLong("Pos", offset(entry).asLong());
            item.putInt("Key", entry.key());
            if (entry.orientation() != null) item.putInt("Orientation", entry.orientation());
            cells.add(item);
        }
        canonical.put("Cells", cells);
        return WujinzangRecovery.fingerprint(canonical);
    }

    public static CompoundTag capture(Level world, RitualPattern pattern, RitualMatch match) {
        if (match.isModel()) {
            var current = matchLoaded(world, match.anchorPos()).orElseThrow(() -> new IllegalArgumentException("structure_changed"));
            if (!current.equals(match)) throw new IllegalArgumentException("structure_changed");
            return com.bitsson.gensokyou.ritual.model.ModelRitualLayout.forMatch(match).structure();
        }
        return capture(world::getBlockState, pattern, match);
    }

    /** Model migration needs no legacy template; resolve old geometry only in the legacy branch. */
    public static CompoundTag capture(Level world, RitualMatch match) {
        if (match.isModel()) {
            var current = matchLoaded(world, match.anchorPos()).orElseThrow(() -> new IllegalArgumentException("structure_changed"));
            if (!current.equals(match)) throw new IllegalArgumentException("structure_changed");
            return com.bitsson.gensokyou.ritual.model.ModelRitualLayout.forMatch(match).structure();
        }
        var pattern = RitualPatternLoader.byId(match.patternId()).orElseThrow(() -> new IllegalArgumentException("template_changed"));
        return capture(world, pattern, match);
    }

    public static Map<BlockPos, BlockState> resolve(CompoundTag data, BlockPos anchor) {
        if (data.getString("Representation").equals("model"))
            return com.bitsson.gensokyou.ritual.model.ModelRitualLayout.fromStructure(data).targets(anchor);
        var id = net.minecraft.resources.ResourceLocation.tryParse(data.getString("Pattern"));
        var pattern = RitualPatternLoader.byId(id).orElseThrow(() -> new IllegalArgumentException("template_changed"));
        return resolve(pattern, data, anchor);
    }

    public static CompoundTag capture(java.util.function.Function<BlockPos, BlockState> states, RitualPattern pattern, RitualMatch match) {
        for (int rotation = 0; rotation < 4; rotation++) {
            boolean matches = true;
            for (var entry : slice(pattern, match.level()).blocks()) {
                var predicate = pattern.palette().get(entry.key());
                BlockState state = states.apply(match.anchorPos().offset(orient(offset(entry), rotation)));
                if (!predicate.test(state) || entry.orientation() != null
                        && !Orientation.matches(state, Orientation.rotateBy(entry.orientation(), rotation))) {
                    matches = false;
                    break;
                }
            }
            if (!matches) continue;
            CompoundTag data = new CompoundTag();
            data.putString("Pattern", pattern.id().toString());
            data.putInt("Level", match.level());
            data.putInt("Rotation", rotation);
            data.putString("Fingerprint", fingerprint(pattern, match.level()));
            ListTag differences = new ListTag();
            for (var entry : slice(pattern, match.level()).blocks()) {
                var predicate = pattern.palette().get(entry.key());
                if (predicate.kind() == RitualPattern.Kind.AIR || predicate.kind() == RitualPattern.Kind.IGNORE) continue;
                BlockState actual = states.apply(match.anchorPos().offset(orient(offset(entry), rotation)));
                BlockState normal = expected(pattern, entry, rotation);
                if (predicate.kind() == RitualPattern.Kind.TAG || actual != normal) {
                    CompoundTag difference = new CompoundTag();
                    difference.putLong("Pos", offset(entry).asLong());
                    difference.put("State", NbtUtils.writeBlockState(actual));
                    differences.add(difference);
                }
            }
            data.put("Differences", differences);
            return data;
        }
        throw new IllegalArgumentException("structure_changed");
    }

    public static Map<BlockPos, BlockState> resolve(RitualPattern pattern, CompoundTag data, BlockPos anchor) {
        if (data.getString("Representation").equals("model")) {
            var layout = com.bitsson.gensokyou.ritual.model.ModelRitualLayout.fromStructure(data);
            if (!layout.pattern().equals(pattern.id())) throw new IllegalArgumentException("template_changed");
            return layout.targets(anchor);
        }
        if (data.contains("Representation") && !data.getString("Representation").equals("legacy")) throw new IllegalArgumentException("template_changed");
        int tier = data.getInt("Level");
        if (!pattern.id().toString().equals(data.getString("Pattern"))
                || !fingerprint(pattern, tier).equals(data.getString("Fingerprint"))) throw new IllegalArgumentException("template_changed");
        int rotation = data.getInt("Rotation");
        if (rotation < 0 || rotation > 3) throw new IllegalArgumentException("template_changed");
        Map<Long, BlockState> overrides = new HashMap<>();
        for (Tag value : data.getList("Differences", Tag.TAG_COMPOUND)) {
            CompoundTag item = (CompoundTag) value;
            if (overrides.put(item.getLong("Pos"), readState(item.getCompound("State"))) != null) throw new IllegalArgumentException("template_changed");
        }
        Map<BlockPos, BlockState> result = new LinkedHashMap<>();
        for (var entry : slice(pattern, tier).blocks()) {
            var predicate = pattern.palette().get(entry.key());
            if (predicate.kind() == RitualPattern.Kind.IGNORE) continue;
            BlockState state = overrides.remove(offset(entry).asLong());
            if (state == null) state = expected(pattern, entry, rotation);
            if (state == null || !predicate.test(state) || entry.orientation() != null
                    && !Orientation.matches(state, Orientation.rotateBy(entry.orientation(), rotation))) throw new IllegalArgumentException("template_changed");
            result.put(anchor.offset(orient(offset(entry), rotation)), state);
        }
        if (!overrides.isEmpty()) throw new IllegalArgumentException("template_changed");
        return result;
    }

    public static BlockState readState(CompoundTag tag) {
        // Reject removed blocks/properties instead of silently accepting NbtUtils' air/default fallback.
        BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag);
        if (!NbtUtils.writeBlockState(state).equals(tag)) throw new IllegalArgumentException("template_changed");
        return state;
    }

    private static BlockState expected(RitualPattern pattern, RitualPattern.BlockEntry entry, int rotation) {
        var predicate = pattern.palette().get(entry.key());
        if (predicate.kind() == RitualPattern.Kind.AIR) return Blocks.AIR.defaultBlockState();
        if (predicate.kind() != RitualPattern.Kind.EXACT) return null;
        BlockState state = predicate.block().defaultBlockState();
        if (entry.orientation() != null) state = Orientation.apply(state, Orientation.rotateBy(entry.orientation(), rotation));
        return state;
    }

    private static RitualPattern.LevelSlice slice(RitualPattern pattern, int tier) {
        var slice = RitualBuilderPlacement.sliceFor(pattern, tier);
        if (slice == null) throw new IllegalArgumentException("template_changed");
        return slice;
    }

    private static BlockPos offset(RitualPattern.BlockEntry entry) {
        return new BlockPos(entry.x(), entry.y(), entry.z());
    }
}
