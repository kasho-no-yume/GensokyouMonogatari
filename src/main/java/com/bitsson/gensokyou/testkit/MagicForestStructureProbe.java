package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Opt-in disposable server acceptance: use naturally generated sections, never /place. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class MagicForestStructureProbe {
    private MagicForestStructureProbe() {}

    private static int countdown;

    @SubscribeEvent
    public static void onStart(ServerStartedEvent event) {
        if (!Boolean.getBoolean("gensokyou.magicForestProbe")) return;
        var level = event.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, Gensokyou.id("gensokyo")));
        for (var id : new String[]{"alice", "marisa", "tree"}) {
            if (level == null) continue;
            ForestSites.origin(level, id).ifPresent(p -> {
                int r = id.equals("tree") ? 60 : 28;
                for (int x=(p.getX()-r)>>4; x<=(p.getX()+r)>>4; x++)
                    for (int z=(p.getZ()-r)>>4; z<=(p.getZ()+r)>>4; z++)
                        level.setChunkForced(x,z,true);
            });
        }
        countdown = 220; // runtime places each newly loaded section on a separate server tick
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (countdown<=0 || --countdown!=0) return;
        var server = event.getServer();
        try {
            var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, Gensokyou.id("gensokyo")));
            if (level == null) throw new AssertionError("missing dimension");
            if (ForestSites.inverseRainAnchors(level).isPresent()) {
                check(level, origin(level, "marisa").offset(3, 7, 0), "forest_telescope");
                check(level, origin(level, "alice").offset(-1, 1, 0), "landmark_brick_stairs");
                InverseRainChecks.verify(level, origin(level, "tree"));
                Gensokyou.LOGGER.info("MAGIC_FOREST_PROBE PASS seed={} layout=inverse_rain_v2", level.getSeed());
                return;
            }
            var alice = origin(level, "alice");
            var core = alice.offset(12, 2, 0);
            var match = java.util.Optional.ofNullable(com.bitsson.gensokyou.block.ModelRitualAssembly.match(level, core)).orElseThrow(() -> new AssertionError("no array at " + core));
            if (!match.patternId().equals(Gensokyou.id("doll_orchestration_circle")) || match.level() != 3)
                throw new AssertionError("unexpected ritual " + match);
            check(level, alice.offset(-1, 1, 0), "landmark_brick_stairs");
            var marisa = origin(level, "marisa");
            var tree = origin(level, "tree");
            check(level, marisa.offset(3, 7, 0), "forest_telescope");
            check(level, tree.offset(12, 40, 0), "forest_main_reward");
            check(level, tree.offset(22, 57, 1), "forest_water_dial");
            check(level, tree.offset(25, 57, 1), "forest_side_reward");
            check(level, tree.offset(-8, 2, 1), "forest_watermark");
            check(level, tree.offset(-5, 40, 5), "forest_emitter");
            check(level, tree.offset(-9, 3, 7), "forest_guard_seal");
            check(level, tree.offset(16, 79, 9), "forest_guard_seal");
            Gensokyou.LOGGER.info("MAGIC_FOREST_PROBE PASS seed={} alice={} core={} marisa={} tree={} array={}/{}",
                    level.getSeed(), alice, core, marisa, tree, match.patternId(), match.level());
        } catch (Throwable e) {
            Gensokyou.LOGGER.error("MAGIC_FOREST_PROBE FAIL", e);
        } finally {
            server.halt(false);
        }
    }

    private static BlockPos origin(ServerLevel level, String site) {
        return ForestSites.origin(level, site).orElseThrow(() -> new AssertionError("missing " + site));
    }

    private static void check(ServerLevel level, BlockPos pos, String path) {
        var actual = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock());
        if (!actual.equals(Gensokyou.id(path))) throw new AssertionError(pos + ": " + actual + " expected " + path);
    }
}
