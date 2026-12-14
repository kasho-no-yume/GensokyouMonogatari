package com.bitsson.gensokyou.client.resident;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.List;

/** Bounded local presentation state. No Entity, server hooks, persistence or packets. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ClientResidents {
    private static List<ResidentScene> scenes = List.of();
    private static List<ResidentScene.Slot> preview = List.of();
    private static final ResidentPopulation population = new ResidentPopulation();
    private static final ResidentStreetCrowd streetCrowd = new ResidentStreetCrowd();
    private static ClientLevel lastLevel;
    private static int drawn;

    private ClientResidents() {}

    static void install(List<ResidentScene> definitions) {
        scenes = List.copyOf(definitions);
        clearWorld();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != lastLevel) {
            clearWorld();
            lastLevel = mc.level;
        }
        if (mc.level == null || mc.player == null) return;
        var position=mc.player.position();
        var viewer=new ResidentRoute.Point(position.x,position.y,position.z);
        ResidentGround ground = ground(mc.level);
        if (mc.isPaused()) return;
        List<ResidentScene.Slot> candidates = new ArrayList<>();
        String dimension = mc.level.dimension().location().toString();
        List<VillageSiteIndex.SiteSource> sites = VillageSiteIndex.tick(mc.level, viewer);
        ClientVillageAmbience.tick(mc.level, viewer, sites, ground);
        if (!preview.isEmpty()) {
            population.tick(preview, viewer, ground);
            return;
        }
        var siteSlots = VillageSiteResidents.update(viewer, sites, ground);
            for (ResidentScene scene : scenes) {
                if (scene.dimension().equals(dimension)) scene.residents().stream().map(VillageResidentAnchors::coreSlot)
                        .filter(s->s.route().distanceSquared(viewer)<=ResidentScene.VIEW_DISTANCE*ResidentScene.VIEW_DISTANCE).forEach(candidates::add);
            }
            if(dimension.equals("gensokyou:gensokyo")) {
                streetCrowd.update(viewer,()->streetInterests(viewer,candidates),new ResidentStreetCrowd.Streets() {
                    @Override public ResidentRoute.Point groundAt(double x,double z) {
                        int bx=(int)Math.floor(x),bz=(int)Math.floor(z);
                        // Never ask the heightmap for a chunk not already in the client cache.
                        if(!mc.level.hasChunk(bx>>4,bz>>4) || !VillageResidentAnchors.publicGround(bx,bz,Double.NEGATIVE_INFINITY)) return null;
                        // MOTION_BLOCKING is sent to clients; NO_LEAVES is a server-only heightmap.
                        int y=mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING,bx,bz);
                        if(Math.abs(y-viewer.y())>ResidentScene.VIEW_DISTANCE || !VillageResidentAnchors.publicGround(bx,bz,y)) return null;
                        return ground.resolve(new ResidentRoute.Point(x,y,z),1.025f,true);
                    }
                    @Override public boolean clear(ResidentRoute.Point a,ResidentRoute.Point b) {return ground.clear(a,b,1.025f);}
                }, ResidentStreetCrowd.PROBES_PER_TICK - VillageSiteResidents.lastProbes(),
                        ResidentStreetCrowd.MAX_CACHED - VillageSiteResidents.cachedCount());
                candidates.addAll(VillageResidentAnchors.nearIndoors(viewer));
                candidates.addAll(streetCrowd.near(viewer,ResidentScene.MAX_RESIDENTS-candidates.size()));
            }
        population.tickAoi(VillageResidentAnchors.mergeSiteSlots(candidates, siteSlots, viewer), viewer, ground);
    }

    private static List<ResidentStreetCrowd.Seed> streetInterests(ResidentRoute.Point viewer,List<ResidentScene.Slot> authored) {
        var seeds=new ArrayList<>(VillageResidentAnchors.interests(viewer));
        for(var slot:authored) {
            var points=slot.route().points();
            for(int i=0;i<points.size();i++) {
                var a=points.get(i);var b=points.get(Math.min(i+1,points.size()-1));
                int samples=Math.max(1,(int)Math.ceil(a.distance(b)/4));
                int axis=Math.abs(b.x()-a.x())>=Math.abs(b.z()-a.z())?0:1;
                for(int step=0;step<samples;step++) {
                    var p=a.lerp(b,(double)step/samples);
                    seeds.add(ResidentStreetCrowd.Seed.at(p.x(),p.z(),axis));
                }
            }
        }
        return seeds;
    }

    static ResidentGround ground(ClientLevel level) {
        return new ResidentGround(new ResidentGround.World() {
            @Override public BlockGetter blocks() { return level; }
            @Override public boolean loaded(int x, int z) { return level.hasChunk(x >> 4, z >> 4); }
            @Override public int minY() { return level.getMinBuildHeight(); }
            @Override public int maxY() { return level.getMaxBuildHeight(); }
        });
    }

    public static int preview(int count) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.player.isCreative()) return 0;
        if (lastLevel != mc.level) { clearWorld(); lastLevel = mc.level; }
        List<ResidentScene.Slot> slots = new ArrayList<>();
        var p = mc.player.position();
        int total = Math.max(1, Math.min(ResidentScene.ACTIVE_LIMIT, count));
        int columns = Math.min(8, total);
        double yaw = Math.toRadians(mc.player.getYRot());
        double forwardX = -Math.sin(yaw), forwardZ = Math.cos(yaw);
        double rightX = Math.cos(yaw), rightZ = Math.sin(yaw);
        for (int i = 0; i < total; i++) {
            double side = (i % columns - (columns - 1) / 2.0) * 2.5;
            double forward = 5 + (i / columns) * 3.5;
            double x = p.x + rightX * side + forwardX * forward;
            double z = p.z + rightZ * side + forwardZ * forward;
            List<ResidentRoute.Point> points = new ArrayList<>();
            points.add(new ResidentRoute.Point(x, p.y, z));
            if ((i & 1) != 0) points.add(new ResidentRoute.Point(x + forwardX * 2, p.y, z + forwardZ * 2));
            slots.add(new ResidentScene.Slot("gensokyou:preview/resident_" + i,
                    new ResidentRoute(points), ResidentWalker.wrapDegrees(mc.player.getYRot() + 180), false));
        }
        preview = List.copyOf(slots);
        population.clear(); streetCrowd.clear();
        return total;
    }

    public static void clearPreview() {
        preview = List.of();
        population.clear(); streetCrowd.clear(); drawn = 0;
    }

    public static void villageLayoutChanged() {
        population.clear(); streetCrowd.clear(); drawn=0;
        VillageSiteIndex.clearWorld();
    }

    static void siteResourcesReloaded() {
        population.invalidateSiteSource("gensokyou:village_site/");
        VillageSiteResidents.clear();
    }

    static void invalidateSiteSource(String sourcePrefix) { population.invalidateSiteSource(sourcePrefix); }
    static void unloadSiteChunk(long key) { population.unloadSiteChunk(key); }

    private static void clearWorld() {
        clearPreview();
        VillageSiteIndex.clearWorld();
        lastLevel = null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clearWorld(); }

    static List<ResidentWalker> visible() {
        // A render may occur between the level replacement and the next client tick.
        return Minecraft.getInstance().level == lastLevel ? population.visible() : List.of();
    }
    static void drawn(int value) { drawn = value; }
    public static int activeCount() { return population.size(); }
    public static int drawnCount() { return drawn; }
    public static int previewCount() { return preview.size(); }
    public static int routeCacheCount() { return streetCrowd.size() + VillageSiteResidents.cachedCount(); }
    public static List<String> villageDebugStatus() {
        var status = new ArrayList<String>();
        status.add("场所：已发现 " + VillageSiteIndex.discoveredCount() + "，资源错误 " + VillageSiteIndex.resourceErrorCount()
                + "，落点无效 " + VillageSiteResidents.rejectedLandings() + "，扫描候选截取 " + VillageSiteIndex.budgetRejected());
        status.add("场所扫描：本 tick " + VillageSiteIndex.scannedPositions() + "/" + VillageSiteIndex.SCAN_POSITIONS_PER_TICK
                + "，待扫描 " + VillageSiteIndex.pendingCount() + "，居民路线缓存 " + routeCacheCount()
                + "，场所预算拒绝 " + VillageSiteResidents.budgetRejected() + "/" + VillageSiteIndex.budgetRejected());
        var player = Minecraft.getInstance().player;
        if (player != null && player.level() instanceof ClientLevel current) {
            var p = player.position();
            status.add(String.format(java.util.Locale.ROOT, "观察点：%s %.2f,%.2f,%.2f，日时 %d",
                    current.dimension().location(),p.x,p.y,p.z,current.getDayTime()));
        }
        status.addAll(VillageSiteIndex.nearbySourceStatus(8));
        if (player != null) for (var walker : visible()) {
            if (!walker.slot().site()) continue;
            var frame = walker.frame(1);
            if (frame == null) continue;
            var pos = frame.position();
            if (player.distanceToSqr(pos.x(), pos.y(), pos.z()) > 12 * 12) continue;
            status.add(String.format(java.util.Locale.ROOT, "附近居民：%s @ %.2f,%.2f,%.2f yaw=%.1f %s",
                    walker.slot().identity(), pos.x(), pos.y(), pos.z(), frame.yaw(), frame.walking() ? "行走" : "驻足"));
        }
        status.add(ClientVillageAmbience.debugStatus());
        status.add("回收总数：居民/场所 " + VillageSiteIndex.recycledCount() + "，环境 " + ClientVillageAmbience.recycledCount());
        return List.copyOf(status);
    }
    static float opacity(ResidentWalker walker, float partial) { return population.opacity(walker, partial); }
}
