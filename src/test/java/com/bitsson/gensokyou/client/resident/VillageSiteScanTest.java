package com.bitsson.gensokyou.client.resident;

import com.bitsson.gensokyou.client.resident.VillageSiteIndex.SiteSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;

import static com.bitsson.gensokyou.client.resident.VillageSiteCatalogTest.site;
import static com.bitsson.gensokyou.client.resident.VillageSiteTest.source;
import static org.junit.jupiter.api.Assertions.*;

class VillageSiteScanTest {
    private static class Section implements VillageSiteScan.Section {
        final Map<Integer,SiteSource> blocks = new HashMap<>();
        int reads;
        public boolean hasMarkers() { return !blocks.isEmpty(); }
        public SiteSource read(int local) { reads++; return blocks.get(local); }
    }
    private final Section section = new Section();
    private final BlockPos origin = new BlockPos(0,64,0);
    private final ResidentRoute.Point viewer = new ResidentRoute.Point(8,65,8);
    private final Map<Long,VillageSiteScan.Section> loaded = Map.of(SectionPos.asLong(origin),section);
    private final List<SiteSource> removed = new ArrayList<>();
    private final VillageSiteScan scan = new VillageSiteScan(removed::add);

    @Test void placementRotationAndTeleportDiscardStaleWork() throws IOException {
        assertTrue(scan.tick(loaded,viewer,4096).isEmpty());
        assertEquals(0,section.reads);
        var well = source(origin,Direction.SOUTH,site("well"));
        section.blocks.put(0,well);
        for (int i=0;i<100;i++) scan.changed(origin,well);
        assertEquals(List.of(well),scan.tick(loaded,viewer,4096));
        assertEquals(1,section.reads);
        var west = source(origin,Direction.WEST,well.definition());
        section.blocks.put(0,west);
        scan.changed(origin,west);
        scan.changed(origin,west);
        assertEquals(List.of(well),removed);
        assertEquals(List.of(west),scan.tick(loaded,viewer,4096));
        scan.changed(origin,west);
        assertEquals(List.of(west),scan.tick(loaded,viewer,4096));
        assertEquals(2,section.reads);
        scan.unload(well.chunkKey());
        assertEquals(0,scan.size());
        scan.tick(loaded,viewer,32);
        assertEquals(1,scan.pending());
        int reads = section.reads;
        scan.tick(Map.of(),new ResidentRoute.Point(1000,70,-2000),4096);
        assertEquals(0,scan.size());
        assertEquals(0,scan.pending());
        assertEquals(reads,section.reads);
        section.blocks.clear();
        assertTrue(scan.tick(loaded,viewer,4096).isEmpty());
    }

    @Test void nearest256AndReplacementDuringPartialScan() throws IOException {
        var well = site("well");
        for (int i=0;i<512;i++) section.blocks.put(i,source(origin.offset(i&15,i>>8,i>>4&15),Direction.SOUTH,well));
        var expected = section.blocks.values().stream().sorted(Comparator
                .comparingDouble((SiteSource s) -> VillageSiteIndex.distanceSquared(s.position(),viewer))
                .thenComparingInt(s->s.position().getX()).thenComparingInt(s->s.position().getY())
                .thenComparingInt(s->s.position().getZ())).limit(256).toList();
        for(int i=0;i<8;i++) {
            var active = scan.tick(loaded,viewer,512);
            assertEquals(512,scan.reads());
            assertTrue(active.size()<=256);
            assertTrue(scan.size()<=256);
        }
        assertEquals(expected,scan.tick(loaded,viewer,4096));
        assertEquals(0,scan.reads());
        assertEquals(256,scan.rejected());
        scan.clear();
        assertEquals(0,scan.size());
        scan.tick(loaded,viewer,256);
        var at = section.blocks.get(136).position();
        var replacement = source(at,Direction.EAST,site("stall"));
        section.blocks.put(136,replacement);
        scan.changed(at,replacement);
        var active = scan.tick(loaded,viewer,10000);
        assertEquals(3841,scan.reads());
        assertEquals(List.of(replacement),active.stream().filter(s -> s.position().equals(at)).toList());
        assertEquals(256,active.size());
        scan.changed(at,null);
        section.blocks.remove(136);
        assertEquals(256,scan.tick(loaded,viewer,4096).size());
        assertEquals(4096,scan.reads());
    }
}
