package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.worldgen.forest.ForestSiteData;
import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Real block collision, water and fire checks in a disposable integrated or dedicated world. */
final class InverseRainChecks {
    private InverseRainChecks() {}

    static void verify(ServerLevel level, BlockPos origin) {
        var tree = ForestSites.placement(level, "tree").orElseThrow();
        var anchors = ForestSites.inverseRainAnchors(level).orElseThrow();
        var data = level.getDataStorage().computeIfAbsent(ForestSiteData.FACTORY, ForestSiteData.NAME);
        int chunks = 0, water = 0, leaves = 0;
        for (int x = tree.minX() >> 4; x <= tree.maxX() >> 4; x++) for (int z = tree.minZ() >> 4; z <= tree.maxZ() >> 4; z++) {
            var chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk == null || !data.placed(ChunkPos.asLong(x, z))) throw new AssertionError("Missing tree chunk " + x + "," + z);
            chunks++;
            for (var pos : BlockPos.betweenClosed(Math.max(tree.minX(), x << 4), tree.minY(), Math.max(tree.minZ(), z << 4),
                    Math.min(tree.maxX(), (x << 4) + 15), tree.maxY(), Math.min(tree.maxZ(), (z << 4) + 15))) {
                var state = chunk.getBlockState(pos);
                if (state.getFluidState().is(Fluids.WATER) || state.getFluidState().is(Fluids.FLOWING_WATER)) {
                    if (!state.getFluidState().isSource() || !ForestSites.staticPool(level, pos)) throw new AssertionError("Leak at " + pos);
                    water++;
                }
                if (state.getBlock() instanceof LeavesBlock && ForestSites.isProtected(level, pos)) {
                    if (!state.getValue(LeavesBlock.PERSISTENT)) throw new AssertionError("Decaying leaves at " + pos);
                    leaves++;
                }
            }
        }
        if (water != 616 || leaves != 42427) throw new AssertionError("water=" + water + " leaves=" + leaves);
        if (ForestSites.isProtected(level, origin.offset(56, 0, 44)) || ForestSites.reservesColumn(level,
                origin.getX() + 56, origin.getZ() + 44, 5)) throw new AssertionError("Grading reserved natural corner");
        if (level.getBlockCollisions(null, anchors.volumes().get("flight").move(origin)).iterator().hasNext())
            throw new AssertionError("Blocked flight shaft");
        var targets = new HashSet<BlockPos>();
        for (var offset : anchors.feet().values()) {
            var pos = origin.offset(offset);
            if (!ForestSites.isProtected(level, pos)) throw new AssertionError("Unprotected landing " + pos);
            targets.add(pos);
        }
        search(level, origin.offset(anchors.feet().get("entrance")), targets, tree::contains);
        if (!targets.isEmpty()) throw new AssertionError("Unreachable: " + targets.stream().map(p -> p.subtract(origin)).toList());
        fire(level, origin);
        Gensokyou.LOGGER.info("INVERSE_RAIN_CHECKS PASS chunks={} water={} leaves={} walk={} flight=true fire=true",
                chunks, water, leaves, anchors.feet().size());
    }

    static List<BlockPos> route(ServerLevel level, BlockPos origin, BlockPos from, BlockPos to) {
        var bounds = new AABB(-14, 27, -14, 16, 67, 15).move(origin);
        var start = origin.offset(from);
        var end = origin.offset(to);
        var prev = search(level, start, new HashSet<>(Set.of(end)), p -> bounds.contains(p.getCenter()));
        var route = new ArrayDeque<BlockPos>();
        for (var p = end; !p.equals(start); p = prev.get(p)) {
            if (!prev.containsKey(p)) throw new AssertionError("No route " + from + " -> " + to);
            route.addFirst(p);
        }
        return List.copyOf(route);
    }

    private static HashMap<BlockPos, BlockPos> search(ServerLevel level, BlockPos start, Set<BlockPos> targets, Predicate<BlockPos> inBounds) {
        var queue = new ArrayDeque<BlockPos>();
        var seen = new HashMap<BlockPos, BlockPos>();
        var support = new HashMap<BlockPos, Boolean>();
        queue.add(start);
        seen.put(start, start);
        while (!queue.isEmpty() && !targets.isEmpty()) {
            var pos = queue.removeFirst();
            targets.remove(pos);
            for (var direction : Direction.Plane.HORIZONTAL) for (int dy = -1; dy <= 1; dy++) {
                var next = pos.relative(direction).above(dy);
                if (!inBounds.test(next) || seen.containsKey(next) || !support.computeIfAbsent(next, p -> {
                    var box = body(p);
                    return level.getFluidState(p).isEmpty() && clear(level, box) && !clear(level, box.move(0, -.02, 0));
                })) continue;
                var raised = dy < 0 ? next.above() : pos.above(dy);
                if (!clear(level, body(raised).expandTowards(direction.getStepX() * (dy < 0 ? -1 : 1), 0,
                        direction.getStepZ() * (dy < 0 ? -1 : 1)))) continue;
                seen.put(next, pos);
                queue.addLast(next);
            }
        }
        return seen;
    }

    private static AABB body(BlockPos p) {
        return new AABB(p.getX() + .2, p.getY(), p.getZ() + .2, p.getX() + .8, p.getY() + 1.8, p.getZ() + .8);
    }

    private static boolean clear(ServerLevel level, AABB box) {
        return !level.getBlockCollisions(null, box).iterator().hasNext();
    }

    private static void fire(ServerLevel level, BlockPos origin) {
        // The east rim crosses a chunk seam at x=31/32 on the planner's 32-block grid.
        var inside = origin.offset(31, 2, 33);
        var fire = inside.east();
        var outside = fire.east();
        if (!ForestSites.isProtected(level, inside) || ForestSites.isProtected(level, fire)
                || new ChunkPos(inside).equals(new ChunkPos(fire))) throw new AssertionError("Missing fire seam");
        var before = new HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
        for (var pos : BlockPos.betweenClosed(fire.offset(-1, -1, -1), fire.offset(1, 4, 1)))
            before.put(pos.immutable(), level.getBlockState(pos));
        try {
            level.setBlock(fire.below(), Blocks.NETHERRACK.defaultBlockState(), 18);
            level.setBlock(inside, Blocks.OAK_LEAVES.defaultBlockState(), 18);
            level.setBlock(outside, Blocks.OAK_LEAVES.defaultBlockState(), 18);
            var random = RandomSource.create(112358);
            var flame = Blocks.FIRE.defaultBlockState();
            for (int i = 0; i < 100; i++) {
                level.setBlock(fire, flame, 18);
                flame.tick(level, fire, random);
            }
            if (!level.getBlockState(inside).is(Blocks.OAK_LEAVES) || level.getBlockState(outside).is(Blocks.OAK_LEAVES))
                throw new AssertionError("Fire boundary failed at " + fire);
        } finally { before.forEach((p, state) -> level.setBlock(p, state, 18)); }
    }
}
