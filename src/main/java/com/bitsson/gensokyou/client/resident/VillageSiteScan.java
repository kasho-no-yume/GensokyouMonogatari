package com.bitsson.gensokyou.client.resident;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;

import java.util.*;
import java.util.function.Consumer;

import static com.bitsson.gensokyou.client.resident.VillageSiteIndex.*;

/** Only the cursor is retained for unfinished sections. Reads always use this tick's loaded sections. */
final class VillageSiteScan {
    interface Section {
        boolean hasMarkers();
        SiteSource read(int local);
    }

    private static final class Work {
        int cursor;
        boolean partialCoverage;
        boolean overflow;
    }

    private final Map<Long, Work> sections = new HashMap<>();
    private final Map<BlockPos, SiteSource> sources = new HashMap<>();
    private final Set<BlockPos> updates = new LinkedHashSet<>();
    private final Consumer<SiteSource> invalidate;
    private ResidentRoute.Point lastViewer;
    private boolean refill;
    private int reads, rejected;

    VillageSiteScan(Consumer<SiteSource> invalidate) { this.invalidate = invalidate; }

    void changed(BlockPos pos, SiteSource replacement) {
        long key = SectionPos.asLong(pos);
        Work work = sections.get(key);
        if (work == null) return;
        var old = sources.get(pos);
        if (Objects.equals(old, replacement)) return;
        if (old != null) {
            sources.remove(pos);
            invalidate.accept(old);
            refill = true;
        }
        if (replacement == null) updates.remove(pos);
        else if (updates.size() < SCAN_POSITIONS_PER_TICK) updates.add(pos.immutable());
        else work.cursor = 0;
    }

    void unload(long chunk) {
        sections.keySet().removeIf(key -> ChunkPos.asLong(SectionPos.x(key), SectionPos.z(key)) == chunk);
        updates.removeIf(pos -> ChunkPos.asLong(pos) == chunk);
        sources.values().removeIf(source -> {
            if (source.chunkKey() != chunk) return false;
            invalidate.accept(source);
            refill = true;
            return true;
        });
    }

    List<SiteSource> tick(Map<Long, Section> loaded, ResidentRoute.Point viewer, int budget) {
        reads = 0;
        budget = Math.clamp(budget, 0, SCAN_POSITIONS_PER_TICK);
        boolean moved = lastViewer == null || viewer.distance(lastViewer) >= 8;
        if (moved) lastViewer = viewer;
        sections.keySet().retainAll(loaded.keySet());
        updates.removeIf(pos -> !loaded.containsKey(SectionPos.asLong(pos)));
        sources.values().removeIf(source -> {
            Work work = sections.get(SectionPos.asLong(source.position()));
            if (distanceSquared(source.position(), viewer) > INDEX_RADIUS * INDEX_RADIUS) {
                if (work != null) work.partialCoverage = true;
            } else if (work == null) invalidate.accept(source);
            else return false;
            refill = true;
            return true;
        });
        Comparator<SiteSource> order = Comparator.comparingDouble((SiteSource s) -> distanceSquared(s.position(), viewer))
                .thenComparingInt(s -> s.position().getX()).thenComparingInt(s -> s.position().getY())
                .thenComparingInt(s -> s.position().getZ());
        var sorted = new TreeSet<>(order);
        sorted.addAll(sources.values());
        List<Long> todo = new ArrayList<>();
        for (var entry : loaded.entrySet()) {
            long key = entry.getKey();
            var work = sections.get(key);
            if (work == null) {
                work = new Work();
                sections.put(key, work);
                if (!entry.getValue().hasMarkers()) work.cursor = 4096;
            } else if (work.cursor == 4096 && (moved && work.partialCoverage || (moved || refill) && work.overflow)) {
                work.cursor = 0;
                work.partialCoverage = work.overflow = false;
            }
            if (work.cursor < 4096) todo.add(key);
        }
        refill = false;
        for (var it = updates.iterator(); it.hasNext() && reads < budget;) {
            var pos = it.next();
            it.remove();
            int local = (pos.getX() & 15) | (pos.getZ() & 15) << 4 | (pos.getY() & 15) << 8;
            long key = SectionPos.asLong(pos);
            visit(loaded.get(key).read(local), sorted, viewer);
        }
        todo.sort(Comparator.comparingDouble((Long key) -> sectionDistance(key, viewer)).thenComparingLong(k -> k));
        for (long key : todo) {
            Work work = sections.get(key);
            var data = loaded.get(key);
            while (work.cursor < 4096 && reads < budget) visit(data.read(work.cursor++), sorted, viewer);
            if (reads >= budget) break;
        }
        return List.copyOf(sorted);
    }

    private void visit(SiteSource source, TreeSet<SiteSource> sorted, ResidentRoute.Point viewer) {
        reads++;
        if (source == null) return;
        if (distanceSquared(source.position(), viewer) > INDEX_RADIUS * INDEX_RADIUS) {
            sections.get(SectionPos.asLong(source.position())).partialCoverage = true;
            return;
        }
        var old = sources.put(source.position(), source);
        if (old != null) {
            if (old.equals(source)) return;
            sorted.remove(old);
            invalidate.accept(old);
        }
        sorted.add(source);
        if (sorted.size() > MAX_SOURCES) {
            var last = sorted.pollLast();
            sections.get(SectionPos.asLong(last.position())).overflow = true;
            sources.remove(last.position());
            if (last != source) invalidate.accept(last);
            rejected++;
        }
    }

    static double sectionDistance(long key, ResidentRoute.Point viewer) {
        double x = Math.max(0, Math.abs(SectionPos.x(key)*16 + 8 - viewer.x()) - 8);
        double y = Math.max(0, Math.abs(SectionPos.y(key)*16 + 8 - viewer.y()) - 8);
        double z = Math.max(0, Math.abs(SectionPos.z(key)*16 + 8 - viewer.z()) - 8);
        return x*x + y*y + z*z;
    }

    int size() { return sources.size(); }
    int pending() { return updates.size() + (int) sections.values().stream().filter(w -> w.cursor < 4096).count(); }
    int reads() { return reads; }
    int rejected() { return rejected; }
    void clear() {
        sources.values().forEach(invalidate);
        sources.clear(); sections.clear(); updates.clear();
        lastViewer = null; reads = rejected = 0; refill = false;
    }
}
