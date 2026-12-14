package com.bitsson.gensokyou.client.resident;

import com.bitsson.gensokyou.client.resident.VillageAmbience.*;
import com.bitsson.gensokyou.client.resident.ResidentRoute.Point;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;

import static com.bitsson.gensokyou.client.resident.VillageSiteCatalogTest.site;
import static com.bitsson.gensokyou.client.resident.VillageSiteTest.source;
import static org.junit.jupiter.api.Assertions.*;

class VillageAmbienceTest {
    private static final Point VIEW = new Point(0,72,0);
    private static class Space implements VillageAmbience.Space {
        boolean open = true;
        int floors;
        public Point floor(Point expected,boolean perch) { floors++; return expected; }
        public Point canopy(Point expected) { return expected; }
        public boolean clear(Point base,double radius,double height) { return open; }
    }
    private static final class Voice implements VillageAmbience.Voice {
        boolean active = true;
        int stopped;
        public boolean active() { return active; }
        public void stopNow() { if (active) stopped++; active=false; }
    }
    private record CallAt(long tick,Call call,Point point,Voice voice) {}
    private static final class Sound implements Audio {
        long tick;
        final List<CallAt> calls = new ArrayList<>();
        public Voice play(Call call,Point point,float pitch) {
            var voice = new Voice(); calls.add(new CallAt(tick,call,point,voice)); return voice;
        }
    }

    @Test void periodsActionsPauseAndIndependentTogglesHaveHardBudgets() throws IOException {
        assertEquals(VillageAmbienceTime.Period.DAY,VillageAmbienceTime.at(11999));
        assertEquals(VillageAmbienceTime.Period.DUSK,VillageAmbienceTime.at(12000));
        assertEquals(VillageAmbienceTime.Period.NIGHT,VillageAmbienceTime.at(13000));
        assertEquals(VillageAmbienceTime.Period.DAWN,VillageAmbienceTime.at(23000));
        assertEquals(VillageAmbienceTime.Period.DAY,VillageAmbienceTime.at(24000));
        var tree=site("rest_tree");var flowers=site("flowers");var chimney=site("chimney");
        var sources=new ArrayList<VillageSiteIndex.SiteSource>();
        for(int i=0;i<14;i++) {
            var p=new BlockPos(i%7,72,i/7);
            sources.add(source(p,Direction.SOUTH,tree));
            sources.add(source(p.offset(0,0,4),Direction.SOUTH,flowers));
            sources.add(source(p.offset(0,0,8),Direction.SOUTH,chimney));
        }
        var ambience=new VillageAmbience();var space=new Space();var sound=new Sound();
        for(long t=1;t<250;t++) {
            sound.tick=t;
            ambience.tick(t,4000,VIEW,sources,space,new Settings(true,true,true),sound);
            assertTrue(ambience.animals().size()<=12);
            assertTrue(ambience.micro().size()<=48);
            assertTrue(ambience.sounds()<=4);
        }
        assertEquals(12,ambience.animals().size());
        assertTrue(ambience.micro().stream().anyMatch(v->v.kind()==Kind.LEAF));
        assertTrue(ambience.micro().stream().anyMatch(v->v.kind()==Kind.SMOKE));
        var cat=ambience.animals().stream().filter(v->v.kind()==Kind.CAT).findFirst().orElseThrow();
        assertEquals(cat.base().y()+cat.kind().size,cat.frame(248).point().y());
        double pausedFrame=cat.frame(249).point().y();
        assertEquals(pausedFrame,cat.frame(249).point().y());

        sound.tick=250;
        ambience.tick(250,12000,VIEW,sources,space,new Settings(true,true,true),sound);
        assertTrue(ambience.animals().stream().filter(v->v.kind()==Kind.BUTTERFLY)
                .allMatch(v->v.frame(251).alpha()<1));
        for(long t=251;t<275;t++) { sound.tick=t; ambience.tick(t,12000,VIEW,sources,space,new Settings(true,true,true),sound); }
        assertEquals(0,ambience.animals().stream().filter(v->v.kind()==Kind.BUTTERFLY).count());

        ambience.tick(275,13000,VIEW,sources,space,new Settings(false,true,false),sound);
        assertTrue(ambience.animals().isEmpty());
        assertTrue(ambience.micro().stream().anyMatch(v->v.kind()==Kind.FIREFLY));
        assertEquals(0,ambience.sounds());assertEquals(0,ambience.scheduled());
        space.open=false;
        ambience.tick(276,13001,VIEW,sources,space,new Settings(false,false,false),sound);
        assertTrue(ambience.micro().isEmpty());
        assertEquals(0,ambience.animals().size());
        assertEquals(0,ambience.sounds());
        int probes=space.floors;
        ambience.tick(276,13001,VIEW,sources,space,new Settings(true,true,true),sound);
        assertEquals(probes,space.floors,"paused ticks do not advance simulation or spawn presentations");
    }

    @Test void flowersStandOnSoilButFlightNeedsClearanceAboveTheNonSolidMarker() throws IOException {
        var flowers = List.of(source(new BlockPos(0,72,0),Direction.NORTH,site("flowers")));
        var space = new Space() {
            boolean soil = true;
            @Override public Point floor(Point p, boolean perch) { return soil && p.y() == 72 ? p : null; }
            @Override public boolean clear(Point p, double radius, double height) { return p.y() >= 73 && radius <= 1; }
        };
        var ambience = new VillageAmbience();
        var settings = new Settings(true,true,false);
        var sound = new Sound();
        ambience.tick(1,6000,VIEW,flowers,space,settings,sound);
        var butterfly = ambience.animals().iterator().next();
        assertEquals(Kind.BUTTERFLY,butterfly.kind());
        assertEquals(73,butterfly.base().y());
        assertTrue(butterfly.radius() <= 1);
        ambience.tick(2,18000,VIEW,flowers,space,settings,sound);
        var firefly = ambience.micro().iterator().next();
        assertEquals(Kind.FIREFLY,firefly.kind());
        assertEquals(73,firefly.base().y());
        space.soil = false;
        ambience.tick(3,18000,VIEW,flowers,space,settings,sound);
        assertTrue(ambience.micro().isEmpty());
        assertEquals(1,ambience.invalid());
    }

    @Test void teleportDuringARepeatedGameTickReleasesVoicesAndVisualsBeforeTheNextFrame() throws IOException {
        var sources = List.of(source(new BlockPos(0,72,0),Direction.NORTH,site("flowers")),
                source(new BlockPos(5,72,0),Direction.SOUTH,site("rest_tree")));
        var ambience = new VillageAmbience();
        var settings = new Settings(true,true,true);
        var sound = new Sound();
        var space = new Space();
        for (int t = 1; t <= 61; t++) ambience.tick(t,18000,VIEW,sources,space,settings,sound);
        assertEquals(1,ambience.sounds());
        assertFalse(ambience.animals().isEmpty());
        assertFalse(ambience.micro().isEmpty());
        ambience.tick(61,18000,new Point(0,245,0),List.of(),space,settings,sound);
        assertEquals(1,sound.calls.getFirst().voice().stopped);
        assertEquals(0,ambience.sounds());
        assertEquals(0,ambience.scheduled());
        assertTrue(ambience.animals().isEmpty());
        assertTrue(ambience.micro().isEmpty());
        ambience.tick(61,18000,VIEW,sources,space,settings,sound);
        assertFalse(ambience.animals().isEmpty());
        assertEquals(1,ambience.scheduled());
        assertEquals(1,sound.calls.size());
    }

    @Test void blockedFlightAndSealedChimneyFailLocallyAndWorldExitReleasesState() throws IOException {
        var flower=source(new BlockPos(0,72,0),Direction.SOUTH,site("flowers"));
        var chimney=source(new BlockPos(3,72,0),Direction.SOUTH,site("chimney"));
        var tree=source(new BlockPos(6,72,0),Direction.SOUTH,site("rest_tree"));
        var chime=source(new BlockPos(0,72,3),Direction.SOUTH,site("chime"));
        var secondChime=source(new BlockPos(2,72,3),Direction.WEST,site("chime"));
        var sources=List.of(flower,chime,secondChime,chimney,tree);
        var ambience=new VillageAmbience();var space=new Space();var sound=new Sound();
        space.open=false;
        for(long t=1;t<140;t++) {
            sound.tick=t;
            ambience.tick(t,6000,VIEW,sources,space,new Settings(true,true,false),sound);
        }
        assertTrue(ambience.animals().stream().noneMatch(v->v.kind()==Kind.BUTTERFLY));
        for(long t=140;t<300;t++) ambience.tick(t,14000,VIEW,sources,space,new Settings(true,true,false),sound);
        assertTrue(ambience.micro().stream().noneMatch(v->v.kind()==Kind.SMOKE||v.kind()==Kind.FIREFLY));
        space.open=true;
        for(long t=300;t<900;t++) {
            sound.tick=t;
            ambience.tick(t,14000,VIEW,sources,space,new Settings(true,true,true),sound);
        }
        assertTrue(ambience.micro().stream().anyMatch(v->v.kind()==Kind.SMOKE));
        assertTrue(ambience.micro().stream().anyMatch(v->v.kind()==Kind.FIREFLY));
        assertTrue(sound.calls.stream().map(CallAt::call).distinct().count()>=2);
        var ringTicks=sound.calls.stream().filter(c->c.call()==Call.CHIME)
                .mapToLong(CallAt::tick).distinct().sorted().toArray();
        for(int i=1;i<ringTicks.length;i++) assertTrue(ringTicks[i]-ringTicks[i-1]>=240,
                "adjacent chimes share a 240-tick cooldown");
        assertTrue(ambience.sounds()<=4);
        var prior=sound.calls.size();
        ambience.tick(901,14001,VIEW,List.of(),space,new Settings(true,true,true),sound);
        assertEquals(0,ambience.animals().size());assertEquals(0,ambience.micro().size());
        assertEquals(0,ambience.sounds());assertEquals(0,ambience.scheduled());
        assertTrue(sound.calls.subList(0,prior).stream().allMatch(c->!c.voice().active));
        ambience.clear();
        sound.tick=902;
        ambience.tick(1,1000,VIEW,sources,space,new Settings(true,false,false),sound);
        assertTrue(ambience.animals().size()<=12);
    }
}
