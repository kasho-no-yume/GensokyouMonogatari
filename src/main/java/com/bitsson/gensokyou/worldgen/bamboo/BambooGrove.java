package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.worldgen.GensokyoBiomeSource;
import com.bitsson.gensokyou.worldgen.GensokyoIslandDensity;
import com.bitsson.gensokyou.worldgen.GensokyoLayoutDensity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@EventBusSubscriber(modid = Gensokyou.MODID)
public final class BambooGrove {
    private static final Map<ServerLevel, BambooPlanner.Result> PLANS = new ConcurrentHashMap<>();
    private BambooGrove() {}

    public static BambooPlan plan(ServerLevel level) {
        var result = PLANS.get(level);
        return result == null ? null : result.plan();
    }

    public static BambooRoutes.Report routes(ServerLevel level) {
        return PLANS.get(level).routes();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) PLANS.remove(level);
    }

    // ForestSites already samples initial/final density during the normal-priority Load event.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void load(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !level.dimension().equals(HakureiShrineLandmark.GENSOKYO_DIMENSION)) return;
        var directory = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT));
        try {
            var mode = BambooStore.mode(directory);
            if (mode == BambooStore.Mode.LEGACY) return;
            var source = level.getChunkSource();
            var state = source.randomState();
            var layout = GensokyoLayoutDensity.layoutOf(state.sampler().continentalness());
            if (!(source.getGenerator().getBiomeSource() instanceof GensokyoBiomeSource)
                    || !GensokyoIslandDensity.usesLayout(state.router().initialDensityWithoutJaggedness(), layout)
                    || !GensokyoIslandDensity.usesLayout(state.router().finalDensity(), layout)) {
                throw new IllegalStateException("Bamboo folds require the shared Gensokyo biome and terrain layout");
            }
            var planner = new BambooPlanner(layout);
            var result = mode == BambooStore.Mode.SAVED ? BambooStore.read(directory, level.getSeed(), planner)
                    : planner.generate(level.getSeed());
            if (mode == BambooStore.Mode.NEW) BambooStore.save(directory, level.getSeed(), result);
            layout.enableBambooFolds();
            PLANS.put(level, result);
            Gensokyou.LOGGER.info("Bamboo folds {}: {} chunks, {} swaps, attempt {}, diverted in/out {}/{}",
                    mode, result.cells(), result.plan().swaps().size(), result.attempt(),
                    result.routes().missedIn(), result.routes().missedOut());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot initialize bamboo folds in " + directory, e);
        }
    }
}
