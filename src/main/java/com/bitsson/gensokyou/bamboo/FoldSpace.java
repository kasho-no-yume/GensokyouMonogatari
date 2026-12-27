package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Face;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Point;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntPredicate;

/** One immutable index per logical level, including the two sides of an integrated game. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class FoldSpace {
    static final int UNDERSTORY_RANGE = 28, CANOPY_RANGE = 13, ABOVE_RANGE = 8;
    private static final Map<Level, BambooPlan> PLANS = new ConcurrentHashMap<>();

    private FoldSpace() {}

    public static void attach(Level level, BambooPlan plan) {
        if (plan == null) PLANS.remove(level);
        else PLANS.put(level, plan);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) PLANS.remove(level);
    }

    public static BambooPlan plan(Level level) { return level == null ? null : PLANS.get(level); }

    public static Point point(Vec3 pos) { return new Point(pos.x, pos.z); }

    public static Vec3 sample(Entity entity, Vec3 interpolated) {
        var plan = plan(entity.level());
        if (plan == null || entity.position().distanceToSqr(interpolated) > 128 * 128) return interpolated;
        var pos = plan.trace(point(entity.position()), interpolated.x - entity.getX(), interpolated.z - entity.getZ()).end();
        return new Vec3(pos.x(), interpolated.y, pos.z());
    }

    /** Change the sheet for both ends of an interpolation interval. Keep packet coordinates real. */
    public static Vec3 rebase(Entity entity, Vec3 before) {
        var plan = plan(entity.level());
        if (plan == null) return Vec3.ZERO;
        var path = plan.trace(point(before), entity.getX() - before.x, entity.getZ() - before.z);
        if (path.crossings().isEmpty()) return Vec3.ZERO;
        double x = path.end().x() - entity.getX(), z = path.end().z() - entity.getZ();
        entity.setPos(path.end().x(), entity.getY(), path.end().z());
        entity.xo += x;
        entity.xOld += x;
        entity.zo += z;
        entity.zOld += z;
        Gensokyou.LOGGER.debug("Bamboo crossing side={} player={} start={} faces={} offset=({}, {}) actual={}",
                entity.level().isClientSide ? "client" : "server", entity.getId(), before,
                path.crossings().stream().map(BambooPlan.Crossing::index).toList(), x, z, entity.position());
        return new Vec3(x, 0, z);
    }

    public static int first(Level level, Vec3 a, Vec3 b) {
        var plan = plan(level);
        if (plan == null) return -1;
        var hits = plan.trace(point(a), b.x - a.x, b.z - a.z).crossings();
        return hits.isEmpty() ? -1 : hits.getFirst().index();
    }

    /** Conservative optical bound in the level, unprotected interior (floor Y=80).
     * Include descending rays, which spend part of their length in thinner mist. */
    static int mistRange(GensokyoLayout layout, Vec3 eye) {
        if (layout == null) return 40;
        int x = (int) Math.floor(eye.x), z = (int) Math.floor(eye.z);
        if (GensokyoLayout.inEientei(x, z, 48)
                || layout.bambooZone(x >> 4, z >> 4) != GensokyoLayout.BambooZone.INTERIOR) return 32;
        if (eye.y < 112) return UNDERSTORY_RANGE;
        return eye.y >= 116 ? ABOVE_RANGE : CANOPY_RANGE;
    }

    /** Positive side owns points on the plane. The two cuts of a swap are adjacent pairs. */
    public static List<ChunkPos> columns(Face f) {
        var result = new ArrayList<ChunkPos>();
        int n = f.plane() + (f.sign() < 0 ? -1 : 0);
        for (int s = f.low(); s < f.high(); s += 16) {
            int x = f.axis() == Axis.X ? n : s, z = f.axis() == Axis.X ? s : n;
            result.add(new ChunkPos((x + f.dx()) >> 4, (z + f.dz()) >> 4));
        }
        return List.copyOf(result);
    }

    /** Test the whole sweep plus a four-block braking distance, not just the starting chunk.
     * Preserve the tangential and vertical components, including when already inside the margin. */
    public static Vec3 limit(BambooPlan plan, Vec3 start, Vec3 delta, IntPredicate ready) {
        double speed = delta.horizontalDistance();
        if (speed < 1e-12) return delta;
        double scale = 1 + 4 / speed;
        double x = delta.x, z = delta.z;
        int ox = 0, oz = 0;
        for (var hit : plan.trace(point(start), x * scale, z * scale).crossings()) {
            var f = hit.face();
            if (!ready.test(hit.index())) {
                double gap = (f.plane() - f.axis().normal(start.x + ox, start.z + oz)) * f.sign();
                double travel = f.sign() * Math.min(Math.max(0, gap - 4), Math.abs(f.axis().normal(x, z)));
                return f.axis() == Axis.X ? new Vec3(travel, delta.y, z) : new Vec3(x, delta.y, travel);
            }
            ox += f.dx();
            oz += f.dz();
        }
        return delta;
    }
}
