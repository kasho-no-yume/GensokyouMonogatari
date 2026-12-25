package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.worldgen.GensokyoLayoutDensity;
import com.bitsson.gensokyou.worldgen.human_village.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Opt-in, disposable integrated worlds. Both runs frame exactly the same seed-derived locations. */
@EventBusSubscriber(modid=Gensokyou.MODID,value=Dist.CLIENT)
public final class VillageLandscapePreview {
    private static final String PHASE = System.getProperty("gensokyou.villageLandscapePreview", "");
    private static final long SEED = Long.getLong("gensokyou.villageLandscapeSeed",42L);
    private record View(String name, int x, int z, float yaw, int elevation, float pitch) {}
    private static final List<View> views = new ArrayList<>();
    private static CompletableFuture<Void> work;
    private static boolean launched, moved, capturing, done;
    private static int index, ticks;

    private static void prepare(ServerLevel level) {
        if (PHASE.equals("probe")) {
            HumanVillageProbe.verifyLandscape(level,HumanVillageManager.get(level));
            return;
        }
        var state = level.getChunkSource().randomState();
        var layout = GensokyoLayoutDensity.layoutOf(state.sampler().continentalness());
        var plan = HumanVillagePlanner.plan(level.getSeed(),layout,(x,z) -> (int)Math.ceil(state.router().finalDensity()
                .compute(new DensityFunction.SinglePointContext(x,0,z)))-1);
        var data = level.getDataStorage().computeIfAbsent(HumanVillageSavedData.FACTORY,HumanVillageSavedData.NAME);
        data.setPlan(PHASE.equals("before") ? plan.withLandscape(VillageLandscape.NONE) : plan);
        var landscape = plan.landscape();
        views.add(new View("river-air",-207,132,-90,53,76));
        views.add(new View("river-walk",-200,163,-85,0,5));
        var narrow = landscape.pieces().stream().filter(p -> {
            var d = landscape.districts().get(p.district()).lane();
            return d.gap()==4 && d.peripheral() && d.homes().size()>=5 && Math.abs(d.along(p.x(),p.z()))>=20
                    && Math.abs(d.across(p.x(),p.z()))<9 && LandscapeTemplate.get(p.key()).node();
        }).min(Comparator.comparingDouble(p->Math.hypot(p.x()+200,p.z()-100))).orElseThrow();
        var farm = landscape.pieces().stream().filter(p -> {
            var d = landscape.districts().get(p.district()).lane();
            return d.gap()==10 && d.homes().size()==2 && p.key().startsWith("paddy_")
                    && Math.abs(d.along(p.x(),p.z()))>=18 && Math.abs(d.across(p.x(),p.z()))<20;
        }).min(Comparator.comparingDouble(p->Math.hypot(p.x()+200,p.z()-100))).orElseThrow();
        for (var p : List.of(narrow,farm)) {
            var d = landscape.districts().get(p.district()).lane();
            boolean wide = d.gap()==10;
            String name = wide?"farm":"lane";
            int sign = Integer.signum(d.along(p.x(),p.z()));
            int side = Integer.signum(d.across(p.x(),p.z()));
            float yaw = d.quarter() ? (sign==1?0:180) : -90*sign;
            int turn = (d.quarter()?-1:1)*sign*side;
            int along = wide ? sign*3 : -sign*7, across = wide ? side*6 : side*2;
            views.add(new View(name+"-air",d.worldX(along,across),d.worldZ(along,across),yaw+turn*26,40,wide?72:68));
            int u = wide ? sign*9 : -sign*12;
            views.add(new View(name+"-walk",d.worldX(u,0),d.worldZ(u,0),yaw+turn*(wide?43:6),0,wide?10:3));
        }
        if (PHASE.equals("after")) HumanVillageProbe.verifyLandscape(level,HumanVillageManager.get(level));
    }

    static void startWorld(Minecraft mc, String label, long seed) {
        startWorld(mc, "village-", "Village " + label, seed);
    }

    static void startWorld(Minecraft mc, String prefix, String label, long seed) {
        mc.options.pauseOnLostFocus=false;
        mc.options.renderDistance().set(9);
        mc.options.simulationDistance().set(6);
        mc.options.fov().set(70);
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false,null);
        mc.createWorldOpenFlows().createFreshLevel(prefix+UUID.randomUUID(),new LevelSettings(label,
                GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),
                new WorldOptions(seed,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(),mc.screen);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (PHASE.isEmpty() || done || capturing) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay()!=null) return;
        if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
            launched=true;
            startWorld(mc, PHASE, SEED);
            return;
        }
        var server=mc.getSingleplayerServer();
        if (server==null || mc.player==null || mc.level==null) return;
        if (work!=null) {
            if (!work.isDone()) return;
            try { work.join(); }
            catch (RuntimeException e) {
                Gensokyou.LOGGER.error("VILLAGE_PREVIEW failed",e);
                done=true; mc.stop(); return;
            }
            work=null; ticks=0;
            if (PHASE.equals("probe")) { done=true; mc.stop(); return; }
        }
        if (!moved) {
            mc.options.hideGui=true;
            mc.getToasts().clear();
            moved=true;
            var id=mc.player.getUUID();
            work=CompletableFuture.runAsync(()->{
                var level=Objects.requireNonNull(server.getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION));
                if (views.isEmpty()) prepare(level);
                if (PHASE.equals("probe")) return;
                var player=Objects.requireNonNull(server.getPlayerList().getPlayer(id));
                player.setGameMode(GameType.SPECTATOR);
                server.overworld().setDayTime(4500);
                level.setWeatherParameters(6000,0,false,false);
                var manager=HumanVillageManager.get(level);
                var view=views.get(index);
                for (int x=(view.x>>4)-5;x<=(view.x>>4)+5;x++) for (int z=(view.z>>4)-5;z<=(view.z>>4)+5;z++) {
                    level.getChunk(x,z);
                    if (!manager.ensureChunkPopulated(new ChunkPos(x,z))) throw new IllegalStateException("Unfinished "+x+","+z);
                }
                int y=view.elevation==0 ? level.getHeight(Heightmap.Types.OCEAN_FLOOR,view.x,view.z) : 74+view.elevation;
                Gensokyou.LOGGER.info("VILLAGE_PREVIEW {} seed={} {} feetY={}",PHASE,SEED,view,y);
                player.teleportTo(level,view.x+.5,y,view.z+.5,view.yaw,view.pitch);
            },server);
            return;
        }
        if (!mc.level.dimension().equals(HakureiShrineLandmark.GENSOKYO_DIMENSION) || mc.screen!=null) return;
        var v=views.get(index);
        mc.options.fov().set(v.elevation>0 ? (v.name.startsWith("farm")?48:52) : 70);
        mc.player.setYRot(v.yaw); mc.player.setXRot(v.pitch);
        if (++ticks<145) return;
        if (ticks<400) for (int x=-5;x<=5;x++) for (int z=-5;z<=5;z++) {
            if (!mc.level.hasChunk((v.x>>4)+x,(v.z>>4)+z)) return;
        }
        capturing=true;
        String name=SEED+"-"+PHASE+"-"+v.name+".png";
        Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),message->mc.execute(()->{
            if (!Files.isRegularFile(mc.gameDirectory.toPath().resolve("screenshots").resolve(name))) throw new IllegalStateException(message.getString());
            moved=false; capturing=false;
            if (++index==views.size()) {
                Gensokyou.LOGGER.info("VILLAGE_PREVIEW PASS {} seed={} screenshots={}",PHASE,SEED,index);
                done=true; mc.stop();
            }
        }));
    }
}
