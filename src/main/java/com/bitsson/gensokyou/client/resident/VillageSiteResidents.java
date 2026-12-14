package com.bitsson.gensokyou.client.resident;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Site-backed resident candidates share resident routes, admissions and ground probes. */
public final class VillageSiteResidents {
    public static final int MAX_PROBES_PER_TICK = 24;
    private static final Map<String, ResidentScene.Slot> resolved = new LinkedHashMap<>();
    private static final Map<String, SiteWork> workById = new HashMap<>();
    private static final ArrayDeque<SiteWork> pending = new ArrayDeque<>();
    private static final Map<String, Long> retry = new HashMap<>();
    private static long tick;
    private static int rejected, budgetRejected, probes;

    private VillageSiteResidents() {}

    static List<ResidentScene.Slot> update(ResidentRoute.Point viewer, List<VillageSiteIndex.SiteSource> sources,
                                           ResidentWalker.Surface ground) {
        tick++;
        budgetRejected = 0;
        Set<String> desired = new HashSet<>();
        // Sources arrive nearest first. Leave at least half the route cache available for streets.
        for (var source : sources) for (var slot : source.definition().slots()) {
            if (!slot.use().equals("stand") && !slot.use().equals("walk")) continue;
            String id = VillageSiteIndex.residentIdentity(source, slot);
            if (desired.size() >= ResidentStreetCrowd.MAX_CACHED / 2) { budgetRejected++; continue; }
            if (!desired.add(id) || retry.getOrDefault(id,0L) > tick) continue;
            if (!resolved.containsKey(id) && !workById.containsKey(id)) {
                SiteWork work = slot.use().equals("stand") ? new StandWork(source, slot, id) : new WalkWork(source, slot, id);
                workById.put(id, work);
                pending.addLast(work);
            }
        }
        retry.entrySet().removeIf(e -> e.getValue() <= tick || !desired.contains(e.getKey()));
        resolved.keySet().removeIf(id -> !desired.contains(id));
        for (Iterator<SiteWork> iterator = pending.iterator(); iterator.hasNext();) {
            SiteWork work = iterator.next();
            if (!desired.contains(work.identity)) {
                workById.remove(work.identity);
                iterator.remove();
            }
        }

        probes = 0;
        while (probes < MAX_PROBES_PER_TICK && !pending.isEmpty()) {
            SiteWork work = pending.removeFirst();
            boolean used = work.step(ground);
            if (used) probes++;
            if (work.done) {
                workById.remove(work.identity);
                if (work.result == null) { rejected++; retry.put(work.identity,tick+20); }
                else if (desired.contains(work.identity)) resolved.put(work.identity, work.result);
            } else if (used) pending.addLast(work);
            else {
                work.finish(null);
                workById.remove(work.identity);
                rejected++;
            }
        }
        return resolved.values().stream()
                .filter(slot -> slot.route().distanceSquared(viewer) <= 72 * 72)
                .sorted(Comparator.comparingDouble((ResidentScene.Slot slot) -> slot.route().distanceSquared(viewer))
                        .thenComparing(ResidentScene.Slot::identity))
                .limit(ResidentScene.MAX_RESIDENTS).toList();
    }

    static void blockChanged(BlockPos pos) {
        // Rebuild the candidate, but let an admitted walker stop at a new obstacle and resume in place.
        resolved.values().removeIf(slot -> intersects(slot.route().points(), pos));
        for (Iterator<SiteWork> iterator = pending.iterator(); iterator.hasNext();) {
            SiteWork work = iterator.next();
            if (intersects(work.bounds, pos)) {
                iterator.remove();
                workById.remove(work.identity);
            }
        }
    }

    static void unload(long chunk) {
        resolved.values().removeIf(slot -> ChunkPos.asLong(slot.marker()) == chunk || touchesChunk(slot.route().points(),chunk));
        pending.removeIf(work -> {
            if (work.source.chunkKey() != chunk && !touchesChunk(work.bounds,chunk)) return false;
            workById.remove(work.identity);
            return true;
        });
    }

    private static boolean touchesChunk(List<ResidentRoute.Point> points, long chunk) {
        return points.stream().anyMatch(p -> ChunkPos.asLong((int)Math.floor(p.x()) >> 4, (int)Math.floor(p.z()) >> 4) == chunk);
    }

    public static void forgetSource(String prefix) {
        resolved.keySet().removeIf(id -> id.startsWith(prefix));
        retry.keySet().removeIf(id -> id.startsWith(prefix));
        budgetRejected = 0;
        pending.removeIf(work -> {
            if (!work.identity.startsWith(prefix)) return false;
            workById.remove(work.identity);
            return true;
        });
    }

    public static int rejectedLandings() { return rejected; }
    public static int budgetRejected() { return budgetRejected + (int) pending.stream().filter(w -> w.done).count(); }
    public static int cachedCount() { return resolved.size() + pending.size(); }
    static int lastProbes() { return probes; }
    static int pendingCount() { return pending.size(); }
    public static void clear() {
        resolved.clear(); workById.clear(); pending.clear(); retry.clear();
        tick = probes = rejected = budgetRejected = 0;
    }

    private static boolean intersects(List<ResidentRoute.Point> points, BlockPos pos) {
        var a = points.getFirst();
        for (var b : points) {
            if (pos.getX()+1 > Math.min(a.x(),b.x())-.31 && pos.getX() < Math.max(a.x(),b.x())+.31
                    && pos.getZ()+1 > Math.min(a.z(),b.z())-.31 && pos.getZ() < Math.max(a.z(),b.z())+.31
                    && pos.getY()+1 >= Math.min(a.y(),b.y())-2 && pos.getY() < Math.max(a.y(),b.y())+2.4) return true;
            a = b;
        }
        return false;
    }

    private abstract static class SiteWork {
        final VillageSiteIndex.SiteSource source;
        final VillageSiteDefinition.Slot definition;
        final String identity;
        final List<ResidentRoute.Point> bounds = new ArrayList<>();
        ResidentScene.Slot result;
        boolean done;
        SiteWork(VillageSiteIndex.SiteSource source, VillageSiteDefinition.Slot definition, String identity) {
            this.source = source; this.definition = definition; this.identity = identity;
        }
        abstract boolean step(ResidentWalker.Surface ground);
        void finish(ResidentScene.Slot slot) { result = slot; done = true; }
    }

    private static final class StandWork extends SiteWork {
        final List<ResidentRoute.Point> options = new ArrayList<>();
        final ResidentRoute.Point lookAt;
        int option;
        StandWork(VillageSiteIndex.SiteSource source, VillageSiteDefinition.Slot definition, String id) {
            super(source, definition, id);
            var origin = source.position();
            var base = VillageSiteIndex.worldPoint(origin, definition.offset(), source.facing());
            lookAt = VillageSiteIndex.worldPoint(origin, definition.lookAt(), source.facing());
            options.add(base);
            if (source.definition().kind().equals("stall")) {
                double dx = lookAt.x() - base.x(), dz = lookAt.z() - base.z();
                double length = Math.max(.001, Math.hypot(dx, dz));
                for (int i = 1; i <= 2; i++) options.add(new ResidentRoute.Point(base.x() - dx / length * i,
                        base.y(), base.z() - dz / length * i));
            }
            bounds.addAll(options);
        }
        @Override boolean step(ResidentWalker.Surface ground) {
            if (option >= options.size()) { finish(null); return false; }
            ResidentRoute.Point p = ground.resolve(options.get(option++), 1.0f, true);
            if (p != null) {
                float yaw = (float) -Math.toDegrees(Math.atan2(lookAt.x() - p.x(), lookAt.z() - p.z()));
                finish(new ResidentScene.Slot(identity, new ResidentRoute(List.of(p)), yaw, true, source.position()));
            } else if (option == options.size()) finish(null);
            return true;
        }
    }

    private static final class WalkWork extends SiteWork {
        final List<ResidentRoute.Point> controls;
        final List<ResidentRoute.Point> path = new ArrayList<>();
        ResidentRoute.Point previous;
        int segment, step, steps;
        double length;
        boolean originResolved;
        WalkWork(VillageSiteIndex.SiteSource source, VillageSiteDefinition.Slot definition, String id) {
            super(source, definition, id);
            controls = definition.points().stream().map(point -> VillageSiteIndex.worldPoint(source.position(), point, source.facing())).toList();
            bounds.addAll(controls);
            if (!controls.isEmpty()) path.add(controls.getFirst());
            prepareSegment();
        }
        void prepareSegment() {
            if (segment + 1 < controls.size()) {
                steps = Math.max(1, (int) Math.ceil(controls.get(segment).distance(controls.get(segment + 1)) * 2));
                step = 1;
            }
        }
        @Override boolean step(ResidentWalker.Surface ground) {
            if (controls.size() < 2 || path.isEmpty()) { finish(null); return false; }
            if (!originResolved) {
                previous = ground.resolve(controls.getFirst(), 1.0f, true);
                if (previous == null) { finish(null); return true; }
                path.set(0, previous); originResolved = true; return true;
            }
            if (segment + 1 >= controls.size()) { finish(asSlot()); return false; }
            ResidentRoute.Point expected = controls.get(segment).lerp(controls.get(segment + 1), (double) step / steps);
            ResidentRoute.Point next = ground.resolve(expected, 1.0f, true);
            if (next == null || Math.abs(next.y() - previous.y()) > .6 || !ground.clear(previous, next, 1.0f)) {
                finish(asSlot()); return true;
            }
            if (length + previous.distance(next) > 16) { finish(asSlot()); return true; }
            length += previous.distance(next);
            previous = next;
            ResidentStreetCrowd.Work.append(path, next);
            if (length >= 16) { finish(asSlot()); return true; }
            if (++step > steps) { segment++; prepareSegment(); }
            return true;
        }
        ResidentScene.Slot asSlot() {
            if (length < 4 || path.size() < 2 || path.size() > ResidentRoute.MAX_POINTS) return null;
            try { return new ResidentScene.Slot(identity, new ResidentRoute(path), 0, true, source.position()); }
            catch (IllegalArgumentException ignored) { return null; }
        }
    }

}
