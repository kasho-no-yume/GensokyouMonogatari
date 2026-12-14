package com.bitsson.gensokyou.client.resident;

import com.bitsson.gensokyou.client.resident.ResidentRoute.Point;
import com.bitsson.gensokyou.client.resident.VillageAmbienceTime.Period;
import com.bitsson.gensokyou.client.resident.VillageSiteIndex.SiteSource;

import java.util.*;
import java.util.function.Predicate;

/** Local game ticks drive both presentation and admission. Rendering never changes the schedule. */
final class VillageAmbience {
    static final int ANIMALS = 12, MICRO = 48, SOUNDS = 4, RADIUS = 48;
    private static final int FADE = 12;
    record Settings(boolean animals, boolean micro, boolean sound) {}
    interface Space {
        Point floor(Point expected, boolean perch);
        Point canopy(Point expected);
        boolean clear(Point base, double radius, double height);
    }
    interface Voice {
        boolean active();
        void stopNow();
    }
    interface Audio { Voice play(Call call, Point point, float pitch); }
    enum Call {
        BIRD("bird",24,160,.38f), INSECT("insect",24,160,.26f), CHIME("chime",12,240,.36f);
        final String name;
        final int range, cooldown;
        final float volume;
        Call(String name,int range,int cooldown,float volume) {
            this.name=name; this.range=range; this.cooldown=cooldown; this.volume=volume;
        }
    }
    enum Kind {
        CAT("cat",.5f), SPARROW("sparrow",.22f), BUTTERFLY("butterfly_a",.18f),
        SMOKE("smoke",.32f), LEAF("leaf",.16f), FIREFLY("firefly",.12f);
        final String sprite;
        final float size;
        Kind(String sprite,float size) { this.sprite=sprite; this.size=size; }
    }

    record Frame(Point point, String sprite, float alpha, float size) {}
    record Visual(String id, Kind kind, Point base, double radius, long seed, long start, long fade) {
        Frame frame(double time) {
            double x = base.x(), y = base.y(), z = base.z();
            double phase = (seed & 65535) * (2 * Math.PI / 65536);
            double t = time + (seed & 65535);
            double alpha = fade < 0 ? 1 : Math.clamp(1-(time-fade)/FADE,0,1);
            float size = kind.size;
            String sprite = kind.sprite;
            switch (kind) {
                case CAT -> {
                    if (t % (120 + Math.floorMod(seed,181)) < 26) sprite = "cat_alert";
                    y += size;
                }
                case SPARROW -> {
                    double hop = t % 108;
                    double u = Math.min(1, (hop % 54) / 8);
                    double lateral = (.5-u) * (hop < 54 ? 1 : -1) * .36;
                    x += Math.cos(phase)*lateral;
                    z += Math.sin(phase)*lateral;
                    y += size + .22 * Math.sin(u*Math.PI);
                    if (u < 1) sprite = "sparrow_wing";
                }
                case BUTTERFLY, FIREFLY -> {
                    double angle = time * (kind == Kind.FIREFLY ? .036 : .052) + phase;
                    x += Math.cos(angle)*radius;
                    z += Math.sin(angle)*radius*.8;
                    y += .38 + Math.sin(angle*2.3+phase)*.15;
                    if (kind == Kind.FIREFLY) alpha *= .58 + .41 * Math.sin(t*.113);
                    else if (t % 7 < 3) sprite = "butterfly_b";
                }
                case SMOKE, LEAF -> {
                    double life = Math.clamp((time-start)/48,0,1);
                    alpha *= Math.sin(Math.PI * life);
                    if (kind == Kind.SMOKE) {
                        y += .26 + 1.95 * life;
                        x += Math.sin(life*5+phase)*.12;
                        z += Math.cos(life*4+phase)*.12;
                        size *= .6f + (float)life;
                        alpha *= .62;
                    } else {
                        x += Math.sin(life*8+phase)*.28;
                        z += Math.cos(life*6+phase)*.26;
                        y -= .2 + life * 2.55;
                    }
                }
            }
            return new Frame(new Point(x,y,z),sprite,(float)alpha,size);
        }
    }

    private record Playing(String id, Call call, Point point, Voice voice) {}
    private final Map<String,Visual> animals = new LinkedHashMap<>(), micro = new LinkedHashMap<>();
    private final Map<String,Long> nextCall = new HashMap<>();
    private final Map<Call,Long> groupReady = new EnumMap<>(Call.class);
    private final List<Playing> playing = new ArrayList<>();
    private int invalid, refused, recycled;
    private long lastTick = Long.MIN_VALUE;
    private Point lastViewer;
    private Period period;

    void tick(long now, long dayTime, Point viewer, List<SiteSource> nearest, Space world, Settings enabled, Audio audio) {
        if (!enabled.animals) remove(animals, id -> true);
        if (!enabled.micro) remove(micro, id -> true);
        if (!enabled.sound) stopSounds();
        // A clock resync can repeat a tick while a teleport changes the audible and visible area.
        if (now == lastTick && viewer.equals(lastViewer)) return;
        lastTick = now;
        lastViewer = viewer;
        invalid = refused = 0;
        period = VillageAmbienceTime.at(dayTime);
        Map<String,Visual> nextAnimals = new LinkedHashMap<>(), nextMicro = new LinkedHashMap<>();
        Set<String> audible = new HashSet<>();
        stopIf(p -> !p.voice.active() || p.point.distance(viewer) >= p.call.range || !inPeriod(p.call));
        for (var source : nearest) {
            if (VillageSiteIndex.distanceSquared(source.position(),viewer) > RADIUS*RADIUS) continue;
            for (var slot : source.definition().slots()) {
                String use = slot.use();
                if (use.equals("stand") || use.equals("walk")) continue;
                String key = VillageSiteIndex.residentIdentity(source,slot) + "/";
                var point = VillageSiteIndex.worldPoint(source.position(),slot.offset(),source.facing());
                if (point.distance(viewer) > RADIUS) continue;
                switch (use) {
                    case "animal" -> {
                        if (!enabled.animals) continue;
                        add(nextAnimals,key+"cat",Kind.CAT,world.floor(point,false),0,now);
                        for (int side : new int[]{-1,1}) {
                            // The tree's two templates mirror the low branches. Try both levels independently.
                            Point perch = null;
                            for (int y=5; y<=10 && perch==null; y++) {
                                var offset = new VillageSiteDefinition.Vec(side*2,y,0);
                                perch = world.floor(VillageSiteIndex.worldPoint(source.position(),offset,source.facing()),true);
                            }
                            add(nextAnimals,key+"sparrow"+side,Kind.SPARROW,perch,0,now);
                        }
                    }
                    case "leaves" -> {
                        if (!enabled.micro && !enabled.sound) continue;
                        var crown = world.canopy(point);
                        if (crown == null) { invalid++; continue; }
                        if (enabled.sound) schedule(Call.BIRD,key,crown,viewer,now,audible,audio);
                        if (enabled.micro) emit(nextMicro,key,Kind.LEAF,crown,now);
                    }
                    case "smoke" -> {
                        if (!enabled.micro) continue;
                        if (world.clear(point,.48,2.8)) emit(nextMicro,key,Kind.SMOKE,point,now);
                        else invalid++;
                    }
                    case "butterfly", "firefly" -> {
                        boolean day = use.equals("butterfly");
                        if (!day && enabled.sound) schedule(Call.INSECT,key,point,viewer,now,audible,audio);
                        if (day ? !enabled.animals : !enabled.micro) continue;
                        Map<String,Visual> next = day ? nextAnimals : nextMicro;
                        boolean active = period == (day ? Period.DAY : Period.NIGHT);
                        int count = (day ? 1 : 2) + Math.floorMod(ResidentAppearance.hash(key),day ? 2 : 3);
                        // Flowers have no collision. Check the soil beneath the marker, then fly at the slot height.
                        var marker = source.position();
                        var root = new Point(marker.getX()+.5,marker.getY(),marker.getZ()+.5);
                        if (world.floor(root,false) == null) { if (active) invalid++; continue; }
                        double radius = Math.min(1.5,slot.radius());
                        while (radius >= .25 && !world.clear(point,radius+.18,.8)) radius -= .25;
                        if (radius < .25) { if (active) invalid++; continue; }
                        for (int i=0;i<count;i++) {
                            String id = key+i;
                            if (active) add(next,id,day ? Kind.BUTTERFLY : Kind.FIREFLY,point,radius*(1-i*.16),now);
                            else fade(next,id,now);
                        }
                    }
                    case "sound" -> { if (enabled.sound) schedule(Call.CHIME,key,point,viewer,now,audible,audio); }
                }
            }
        }
        replace(animals,nextAnimals);
        replace(micro,nextMicro);
        nextCall.keySet().retainAll(audible);
        stopIf(p -> !audible.contains(p.id));
        if (audible.isEmpty()) groupReady.clear();
    }

    private void emit(Map<String,Visual> next,String key,Kind kind,Point point,long now) {
        long seed = ResidentAppearance.hash(key);
        long age = Math.floorMod(now + (seed & 65535), 52 + Math.floorMod(seed,69));
        if (age < 48) add(next,key,kind,point,0,now-age);
    }

    private void add(Map<String,Visual> next,String id,Kind kind,Point point,double radius,long start) {
        if (point == null) { invalid++; return; }
        boolean animal = kind == Kind.CAT || kind == Kind.SPARROW || kind == Kind.BUTTERFLY;
        if (next.size() >= (animal ? ANIMALS : MICRO)) { refused++; return; }
        var old = (animal ? animals : micro).get(id);
        if (old != null && old.fade < 0 && old.base.equals(point) && old.radius == radius
                && (kind != Kind.SMOKE && kind != Kind.LEAF || old.start == start)) next.put(id,old);
        else next.put(id,new Visual(id,kind,point,radius,ResidentAppearance.hash(id),start,-1));
    }

    private void fade(Map<String,Visual> next,String id,long now) {
        boolean animal = animals.containsKey(id);
        var old = (animal ? animals : micro).get(id);
        if (old == null || next.size() >= (animal ? ANIMALS : MICRO)) return;
        if (old.fade < 0) next.put(id,new Visual(id,old.kind,old.base,old.radius,old.seed,old.start,now));
        else if (now-old.fade < FADE) next.put(id,old);
    }

    private boolean inPeriod(Call call) {
        return call == Call.CHIME || period == (call == Call.BIRD ? Period.DAY : Period.NIGHT);
    }

    private void schedule(Call call,String key,Point point,Point viewer,long now,Set<String> audible,Audio audio) {
        if (!inPeriod(call) || point.distance(viewer) >= call.range || !audible.add(key)) return;
        long seed = ResidentAppearance.hash(key);
        long due = nextCall.computeIfAbsent(key,id -> now + 10 + Math.floorMod(seed,51));
        if (now < due) return;
        nextCall.put(key,now+call.cooldown+Math.floorMod(seed^now,501-call.cooldown));
        if (now < groupReady.getOrDefault(call,Long.MIN_VALUE)) return;
        if (playing.size() >= SOUNDS) { refused++; return; }
        Voice voice = audio.play(call,point,.94f + Math.floorMod(seed,13)*.01f);
        if (voice != null) {
            playing.add(new Playing(key,call,point,voice));
            groupReady.put(call,now+call.cooldown);
        }
    }

    private void replace(Map<String,Visual> values,Map<String,Visual> next) {
        remove(values,id -> !next.containsKey(id));
        values.putAll(next);
    }
    private void remove(Map<String,Visual> values,Predicate<String> matches) {
        int before = values.size();
        values.keySet().removeIf(matches);
        recycled += before-values.size();
    }
    private void stopIf(Predicate<Playing> test) {
        playing.removeIf(p -> {
            if (!test.test(p)) return false;
            p.voice.stopNow(); recycled++; return true;
        });
    }
    private void stopSounds() {
        stopIf(p -> true);
        nextCall.clear(); groupReady.clear();
    }
    void forgetSource(String prefix) {
        remove(animals,id -> id.startsWith(prefix));
        remove(micro,id -> id.startsWith(prefix));
        stopIf(p -> p.id.startsWith(prefix));
        nextCall.keySet().removeIf(id -> id.startsWith(prefix));
        if (nextCall.isEmpty()) groupReady.clear();
    }
    void clear() {
        remove(animals,id -> true); remove(micro,id -> true); stopSounds();
        lastTick = Long.MIN_VALUE; lastViewer = null; period = null; invalid = refused = 0;
    }
    Collection<Visual> animals() { return animals.values(); }
    Collection<Visual> micro() { return micro.values(); }
    int sounds() { return playing.size(); }
    int scheduled() { return nextCall.size(); }
    int recycled() { return recycled; }
    int invalid() { return invalid; }
    int refused() { return refused; }
}
