package com.bitsson.gensokyou.client.resident;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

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
    private static int rejected;
    private static int budgetRejected;

    private VillageSiteResidents() {}

    public static List<ResidentScene.Slot> update(ClientLevel level, ResidentRoute.Point viewer,
                                                   List<VillageSiteIndex.SiteSource> sources,
                                                   ResidentGround ground, int probeBudget) {
        Set<String> desired = new HashSet<>();
        List<SiteWork> created = new ArrayList<>();
        for (var source : sources) for (var slot : source.definition().slots()) {
            if (!slot.use().equals("stand") && !slot.use().equals("walk")) continue;
            String id = VillageSiteIndex.residentIdentity(source, slot);
            desired.add(id);
            if (!resolved.containsKey(id) && !workById.containsKey(id)) {
                SiteWork work = slot.use().equals("stand") ? new StandWork(source, slot, id) : new WalkWork(source, slot, id);
                workById.put(id, work);
                created.add(work);
            }
        }
        created.sort(Comparator.comparingDouble((SiteWork work) -> distanceSquared(work.source.position(), viewer))
                .thenComparing(work -> work.identity));
        pending.addAll(created);
        resolved.keySet().removeIf(id -> !desired.contains(id));
        for (Iterator<SiteWork> iterator = pending.iterator(); iterator.hasNext();) {
            SiteWork work = iterator.next();
            if (!desired.contains(work.identity)) {
                workById.remove(work.identity);
                iterator.remove();
            }
        }

        rejected = 0;
        int probes = 0, maximum = Math.max(0, Math.min(MAX_PROBES_PER_TICK, probeBudget));
        while (probes < maximum && !pending.isEmpty()) {
            SiteWork work = pending.removeFirst();
            boolean used = work.step(ground);
            if (used) probes++;
            if (work.done) {
                workById.remove(work.identity);
                if (work.result == null) rejected++;
                else if (desired.contains(work.identity)) resolved.put(work.identity, work.result);
            } else if (used) pending.addLast(work);
            else {
                work.finish(null);
                workById.remove(work.identity);
                rejected++;
            }
        }
        budgetRejected = pending.size();
        return resolved.values().stream().filter(slot -> desired.contains(slot.identity()))
                .filter(slot -> slot.route().distanceSquared(viewer) <= 72 * 72)
                .filter(slot -> loaded(level, slot))
                .sorted(Comparator.comparingDouble((ResidentScene.Slot slot) -> slot.route().distanceSquared(viewer))
                        .thenComparing(ResidentScene.Slot::identity))
                .limit(ResidentScene.MAX_RESIDENTS).toList();
    }

    public static void blockChanged(BlockPos pos, VillageSiteIndex.SiteSource updated) {
        for (var entry : List.copyOf(resolved.entrySet())) {
            if (entry.getValue().route().points().stream().anyMatch(point -> intersects(point, pos))) {
                resolved.remove(entry.getKey());
                ClientResidents.invalidateSiteResident(entry.getKey());
            }
        }
        for (Iterator<SiteWork> iterator = pending.iterator(); iterator.hasNext();) {
            SiteWork work = iterator.next();
            if (work.expectedBounds().stream().anyMatch(point -> intersects(point, pos))) {
                iterator.remove();
                workById.remove(work.identity);
            }
        }
        if (updated != null) {
            for (var slot : updated.definition().slots()) {
                if (!slot.use().equals("stand") && !slot.use().equals("walk")) continue;
                String id = VillageSiteIndex.residentIdentity(updated, slot);
                if (resolved.remove(id) != null) ClientResidents.invalidateSiteResident(id);
                SiteWork work = slot.use().equals("stand") ? new StandWork(updated, slot, id) : new WalkWork(updated, slot, id);
                if (workById.putIfAbsent(id, work) == null) pending.addLast(work);
            }
        }
    }

    public static void forgetSource(String prefix) {
        for (String id : List.copyOf(resolved.keySet())) {
            if (id.startsWith(prefix)) {
                resolved.remove(id);
                ClientResidents.invalidateSiteResident(id);
            }
        }
        pending.removeIf(work -> {
            if (!work.identity.startsWith(prefix)) return false;
            workById.remove(work.identity);
            return true;
        });
    }

    public static int rejectedLandings() { return rejected; }
    public static int budgetRejected() { return budgetRejected; }
    public static int cachedCount() { return resolved.size(); }
    public static void clear() { resolved.clear(); workById.clear(); pending.clear(); rejected = 0; budgetRejected = 0; }

    private static boolean loaded(ClientLevel level, ResidentScene.Slot slot) {
        for (var point : slot.route().points()) {
            int x = (int) Math.floor(point.x()), z = (int) Math.floor(point.z());
            if (!level.hasChunk(x >> 4, z >> 4)) return false;
        }
        return true;
    }
    private static double distanceSquared(BlockPos pos, ResidentRoute.Point viewer) {
        double dx = pos.getX() + .5 - viewer.x(), dy = pos.getY() + .5 - viewer.y(), dz = pos.getZ() + .5 - viewer.z();
        return dx * dx + dy * dy + dz * dz;
    }
    private static boolean intersects(ResidentRoute.Point point, BlockPos pos) {
        return Math.abs(point.x() - (pos.getX() + .5)) <= 2.5 && Math.abs(point.y() - (pos.getY() + .5)) <= 3
                && Math.abs(point.z() - (pos.getZ() + .5)) <= 2.5;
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
        abstract boolean step(ResidentGround ground);
        List<ResidentRoute.Point> expectedBounds() { return bounds; }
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
        @Override boolean step(ResidentGround ground) {
            if (option >= options.size()) { finish(null); return false; }
            ResidentRoute.Point p = ground.resolve(options.get(option++), 1.0f, true);
            if (p != null) {
                float yaw = (float) -Math.toDegrees(Math.atan2(lookAt.x() - p.x(), lookAt.z() - p.z()));
                finish(new ResidentScene.Slot(identity, new ResidentRoute(List.of(p)), yaw, true));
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
        @Override boolean step(ResidentGround ground) {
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
            length += previous.distance(next);
            previous = next;
            append(path, next);
            if (length >= 16) { finish(asSlot()); return true; }
            if (++step > steps) { segment++; prepareSegment(); }
            return true;
        }
        ResidentScene.Slot asSlot() {
            if (length < 4 || path.size() < 2 || path.size() > ResidentRoute.MAX_POINTS) return null;
            try { return new ResidentScene.Slot(identity, new ResidentRoute(path), 0, true); }
            catch (IllegalArgumentException ignored) { return null; }
        }
    }

    private static void append(List<ResidentRoute.Point> path, ResidentRoute.Point point) {
        if (path.getLast().distance(point) < .05) return;
        if (path.size() >= 2) {
            ResidentRoute.Point a = path.get(path.size() - 2), b = path.getLast();
            double ux = b.x() - a.x(), uy = b.y() - a.y(), uz = b.z() - a.z();
            double vx = point.x() - b.x(), vy = point.y() - b.y(), vz = point.z() - b.z();
            if (Math.abs(ux * vy - uy * vx) < 1e-8 && Math.abs(ux * vz - uz * vx) < 1e-8
                    && Math.abs(uy * vz - uz * vy) < 1e-8 && ux * vx + uy * vy + uz * vz > 0) {
                path.set(path.size() - 1, point); return;
            }
        }
        path.add(point);
    }
}
