package com.bitsson.gensokyou.client.resident;

import com.bitsson.gensokyou.client.resident.VillageSiteIndex.SiteSource;
import com.bitsson.gensokyou.client.resident.ResidentRoute.Point;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;
import java.util.function.Predicate;

import static com.bitsson.gensokyou.client.resident.VillageSiteCatalogTest.site;
import static com.bitsson.gensokyou.client.resident.VillageSiteIndex.worldPoint;
import static org.junit.jupiter.api.Assertions.*;

class VillageSiteTest {
    private static final BlockPos WELL = new BlockPos(15,72,-1);
    private static final Point VIEW = new Point(15,72,8);

    @AfterEach void reset() { VillageSiteResidents.clear(); }

    static SiteSource source(BlockPos pos, Direction facing, VillageSiteDefinition definition) {
        return new SiteSource(ChunkPos.asLong(pos),pos,facing,definition);
    }

    private static class Street implements ResidentWalker.Surface, ResidentStreetCrowd.Streets {
        Predicate<Point> dry = p -> true;
        int probes;
        public Point resolve(Point p,float scale,boolean protect) {
            assertTrue(protect);
            probes++;
            return dry.test(p) ? p : null;
        }
        public Point groundAt(double x,double z) { return resolve(new Point(x,72,z),1,true); }
        public boolean clear(Point from,Point to,float scale) { return true; }
        public boolean clear(Point from,Point to) { return true; }
    }

    @Test void wellRotationAndIndependentAdmissions() throws IOException {
        var well = site("well");
        var facings = List.of(Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST);
        int[][] expected = {{14,0,16,0,15,-2},{14,-2,14,0,16,-1},{16,-2,14,-2,15,0},{16,0,16,-2,14,-1}};
        for (int i=0; i<4; i++) {
            var row = expected[i];
            for (int j=0; j<2; j++) {
                var slot = well.slots().get(j);
                assertEquals(new Point(row[j*2]+.5,72,row[j*2+1]+.5),worldPoint(WELL,slot.offset(),facings.get(i)));
                assertEquals(new Point(row[4]+.5,72,row[5]+.5),worldPoint(WELL,slot.lookAt(),facings.get(i)));
            }
        }
        var street = new Street();
        var population = new ResidentPopulation();
        var source = source(WELL,Direction.SOUTH,well);
        var sites = List.of(source,source);
        for (int t=0;t<45;t++) population.tickAoi(VillageSiteResidents.update(VIEW,sites,street),VIEW,street);
        assertEquals(2,population.size());
        var left = population.visible().stream().filter(w -> w.slot().identity().endsWith("/left")).findFirst().orElseThrow();
        assertEquals(-153.435,left.frame(1).yaw(),.001);
        long right = ChunkPos.asLong(1,0);
        VillageSiteResidents.unload(right);
        population.unloadSiteChunk(right);
        street.dry = p -> p.x() < 16;
        population.tickAoi(VillageSiteResidents.update(VIEW,sites,street),VIEW,street);
        assertEquals(List.of(left),population.visible());
        assertEquals(1,VillageSiteResidents.cachedCount());
        street.dry = p -> true;
        for (int t=0;t<30;t++) population.tickAoi(VillageSiteResidents.update(VIEW,sites,street),VIEW,street);
        assertEquals(2,population.size());
        assertSame(left,population.visible().getFirst());
        assertEquals(153.435,population.visible().getLast().frame(1).yaw(),.001);
    }

    @Test void blockedRidgeOnlyKeepsContiguousHalfStepPrefix() throws IOException {
        var road = site("field_path");
        var start = road.slots().getFirst().offset();
        var slot = new VillageSiteDefinition.Slot("ridge","walk",start,null,List.of(start,new VillageSiteDefinition.Vec(10,1,0)),0);
        var ridge = new VillageSiteDefinition(1,road.kind(),road.variant(),road.block(),List.of(slot));
        var sources = List.of(source(new BlockPos(0,71,0),Direction.SOUTH,ridge));
        var street = new Street();
        street.dry = p -> p.x() != 4.5;
        assertTrue(VillageSiteResidents.update(VIEW,sources,street).isEmpty());
        assertEquals(9,street.probes);
        street.dry = p -> p.x() != 6;
        for (int t=0;t<20;t++) VillageSiteResidents.update(VIEW,sources,street);
        var route = VillageSiteResidents.update(VIEW,sources,street).getFirst().route();
        assertEquals(List.of(new Point(.5,72,.5),new Point(5.5,72,.5)),route.points());
        assertEquals(-90,route.sample(1,.1,1,0).yaw());
        assertEquals(90,route.sample(52,.1,1,0).yaw());
        var walker = new ResidentWalker(new ResidentScene.Slot("test",route,0,true,WELL));
        walker.tick(street);
        var before = walker.frame(1).position();
        street.dry = before::equals;
        for (int t=0;t<50;t++) walker.tick(street);
        assertEquals(before,walker.frame(1).position());
        assertFalse(walker.frame(1).walking());
    }

    @Test void treeFacesPartnerAndStallStepsBackFromObstruction() throws IOException {
        var street = new Street();
        street.dry = p -> p.x()!=.5 || p.z()!=1.5;
        var result = VillageSiteResidents.update(VIEW,List.of(source(WELL,Direction.SOUTH,site("rest_tree")),
                source(new BlockPos(0,72,0),Direction.SOUTH,site("stall"))),street);
        assertEquals(3,result.size());
        assertEquals(-90,result.getFirst().facing());
        assertEquals(90,result.get(1).facing());
        assertEquals(new Point(.5,72,2.5),result.getLast().route().points().getFirst());
        assertEquals(180,Math.abs(result.getLast().facing()));
    }

    @Test void sharedProbeCacheAndAdmissionLimits() throws IOException {
        var well = site("well");
        var sites = new ArrayList<SiteSource>();
        var interests = new ArrayList<ResidentStreetCrowd.Seed>();
        for (int x=-32;x<64;x+=4) for (int z=-24;z<40;z+=4) {
            sites.add(source(new BlockPos(x,72,z),Direction.SOUTH,well));
            interests.add(ResidentStreetCrowd.Seed.at(x,z,0));
        }
        sites.sort(Comparator.comparingDouble(s -> VillageSiteIndex.distanceSquared(s.position(),VIEW)));
        var streets = new ResidentStreetCrowd();
        var surface = new Street();
        var population = new ResidentPopulation();
        for (int t=0;t<160;t++) {
            surface.probes=0;
            var slots = VillageSiteResidents.update(VIEW,sites.subList(0,256),surface);
            streets.update(VIEW,()->interests,surface,48-VillageSiteResidents.lastProbes(),384-VillageSiteResidents.cachedCount());
            assertTrue(surface.probes<=48);
            assertTrue(streets.size()+VillageSiteResidents.cachedCount()<=384);
            var merged = VillageResidentAnchors.mergeSiteSlots(streets.near(VIEW,512),slots,VIEW);
            assertTrue(merged.size()<=512);
            population.tickAoi(merged,VIEW,surface);
            assertTrue(population.size()<=96);
        }
        assertTrue(streets.size()>0);
        assertTrue(population.visible().stream().anyMatch(w -> w.slot().site()));
        assertTrue(population.visible().stream().anyMatch(w -> !w.slot().site()));
    }
}
