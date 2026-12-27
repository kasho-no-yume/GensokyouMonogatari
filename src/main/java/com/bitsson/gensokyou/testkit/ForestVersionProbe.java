package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.ClientForestColors;
import com.bitsson.gensokyou.client.ClientInverseRain;
import com.bitsson.gensokyou.client.screen.ForestTelescopeScreen;
import com.bitsson.gensokyou.landmark.ForestTelescope;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.landmark.LandmarkColors;
import com.bitsson.gensokyou.worldgen.forest.ForestSiteData;
import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeDungeonData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/** Opt-in integrated server: reopen each disposable save with the opposite planning switch. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ForestVersionProbe {
    private static final String PHASE = System.getProperty("gensokyou.inverseRainProbe", "");
    private static final boolean LENS = PHASE.equals("lens");
    private static final boolean GATES = PHASE.equals("gates");
    private static final boolean STATION = PHASE.startsWith("station");
    private static final boolean WELL = PHASE.startsWith("well");
    private static final boolean PARTY = PHASE.equals("split") || PHASE.equals("revisit");
    private static final boolean REOPEN = PHASE.equals("reload") || PHASE.equals("resume") || PHASE.equals("revisit")
            || PHASE.equals("stationReload") || PHASE.equals("wellReload") || PHASE.equals("wellRevisit");
    private static final boolean V2 = WELL || STATION || PARTY || GATES || LENS || PHASE.equals("fresh") || PHASE.equals("reload");
    private static boolean launched, done;
    private static CompletableFuture<Void> work;
    private static BlockPos origin;
    private static int step, ticks;

    private ForestVersionProbe() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post ignored) {
        if (PHASE.isEmpty() || done) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null) return;
        try {
            if (REOPEN) {
                mc.options.pauseOnLostFocus = false;
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.screen.onClose();
                    return;
                }
                if (mc.screen instanceof BackupConfirmScreen backup) {
                    var label = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                    backup.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                            .filter(button -> button.getMessage().getString().equals(label)).findFirst().orElseThrow().onPress();
                    return;
                }
            }
            if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)
                    && !REOPEN) {
                launched = true;
                String prefix = switch (PHASE) {
                    case "split", "gates", "lens", "station", "stationPeace", "well", "wellFlight" -> "forest-" + PHASE + "-";
                    case "fresh" -> "forest-v2-";
                    default -> "forest-v1-";
                };
                VillageLandscapePreview.startWorld(mc, prefix, "Forest " + PHASE,
                        Long.getLong("gensokyou.forestProbeSeed", 112358L));
                return;
            }
            if (++ticks > (PARTY ? 3600 : 1200)) throw new AssertionError("Timeout at step " + step + ", screen=" + mc.screen);
            if (work != null) {
                if (!work.isDone()) return;
                work.join();
                work = null;
                ticks = 0;
                step++;
            }
            var server = mc.getSingleplayerServer();
            if (server == null || mc.player == null || mc.level == null) return;
            if (LENS && step == 2) {
                mc.getToasts().clear();
                if (!(mc.screen instanceof ForestTelescopeScreen) || ticks < 20) return;
                done = true;
                Screenshot.grab(mc.gameDirectory, "inverse-rain-lens.png", mc.getMainRenderTarget(),
                        message -> mc.execute(() -> pass(mc)));
                return;
            }
            if (mc.screen != null) return;
            if (WELL && step >= 2) {
                if (InverseRainWellProbe.finished(PHASE, step)) { pass(mc); return; }
                if (!InverseRainWellProbe.ready(mc, origin, step, ticks, PHASE)) return;
                var id = mc.player.getUUID();
                work = CompletableFuture.runAsync(() -> InverseRainWellProbe.advance(server.getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION),
                        server.getPlayerList().getPlayer(id), origin, step, PHASE), server);
                return;
            }
            if (STATION && step >= 2) {
                if (step == 19 || REOPEN && step == 3) { pass(mc); return; }
                if (!InverseRainStationProbe.ready(mc, origin, step, ticks, PHASE)) return;
                var id = mc.player.getUUID();
                work = CompletableFuture.runAsync(() -> InverseRainStationProbe.advance(server.getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION),
                        server.getPlayerList().getPlayer(id), origin, step, PHASE), server);
                return;
            }
            if (GATES && step >= 2) {
                if (ticks >= 180 && InverseRainGateProbe.tick(mc, origin)) pass(mc);
                return;
            }
            if (PARTY && step >= 2) {
                if (!InverseRainPartyProbe.ready(mc, origin, step, ticks, REOPEN)) return;
                if (step == 8 || REOPEN && step == 3) { pass(mc); return; }
                var id = mc.player.getUUID();
                work = CompletableFuture.runAsync(() -> InverseRainPartyProbe.advance(server.getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION),
                        server.getPlayerList().getPlayer(id), origin, step, REOPEN), server);
                return;
            }
            if ((step == 2 && PHASE.equals("legacy")) || step == 5) {
                pass(mc);
                return;
            }
            if (step == 2 || step == 4) {
                if (!mc.level.dimension().equals(HakureiShrineLandmark.GENSOKYO_DIMENSION) || ticks < (step == 2 ? 180 : 40)) return;
                if (ClientInverseRain.view().isPresent() != V2) throw new AssertionError("Wrong expedition version");
                if (V2) {
                    var pos = origin.offset(-12, 0, 41);
                    if (!mc.level.hasChunkAt(pos) || tint(pos) == LandmarkColors.NO_TINT) return;
                    if (!mc.level.getBlockState(pos).is(com.bitsson.gensokyou.registry.LandmarkBlocks.BRICK.get())
                            || !mc.player.blockPosition().equals(pos.above())) throw new AssertionError("Invalid arrival " + mc.player.position());
                }
            } else if (step == 3) {
                if (mc.level.dimension() != Level.OVERWORLD || ticks < 15) return;
                if (ClientInverseRain.view().isPresent() || V2 && tint(origin.offset(-12, 0, 41)) != LandmarkColors.NO_TINT)
                    throw new AssertionError("Stale dimension view");
            } else if (step == 1 && ticks < 45) return;
            var uuid = mc.player.getUUID();
            work = CompletableFuture.runAsync(() -> {
                var level = Objects.requireNonNull(server.getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION));
                var player = Objects.requireNonNull(server.getPlayerList().getPlayer(uuid));
                switch (step) {
                    case 0 -> {
                        start(level);
                        if (LENS) travel(player, "gensokyo magic_forest marisa");
                    }
                    case 1 -> {
                        if (LENS) lookThroughTelescope(level, player);
                        else firstVisit(level, player);
                    }
                    case 2 -> {
                        if (V2) {
                            InverseRainChecks.verify(level, origin);
                            if (PHASE.equals("fresh")) level.setBlock(origin.offset(11, 29, -4), Blocks.GOLD_BLOCK.defaultBlockState(), 2);
                        } else {
                            requireBlock(level, origin.offset(22, 57, 1), "forest_water_dial");
                            requireBlock(level, origin.offset(16, 79, 9), "forest_guard_seal");
                        }
                        travel(player, "overworld");
                    }
                    case 3 -> travel(player, "gensokyo magic_forest tree");
                    case 4 -> travel(player, "overworld");
                    default -> throw new AssertionError(step);
                }
            }, server);
        } catch (Throwable e) {
            Gensokyou.LOGGER.error("FOREST_VERSION_PROBE FAIL {} step={}", PHASE, step, e);
            done = true;
            mc.stop();
        }
    }

    private static int tint(BlockPos pos) {
        return ClientForestColors.colorAt(pos.getX(), pos.getY(), pos.getZ(), Gensokyou.id("landmark_brick"));
    }

    private static void start(ServerLevel level) {
        origin = ForestSites.origin(level, "tree").orElseThrow();
        var scope = ForestTelescope.position(ForestSites.origin(level, "marisa").orElseThrow());
        var source = level.getChunkSource();
        int count = source.getLoadedChunksCount();
        var sight = ForestTelescope.observe(level, scope).orElseThrow();
        if (sight.inverseRain() != V2 || !sight.focus().equals(origin.above(75)) || source.getLoadedChunksCount() != count
                || ForestTelescope.observe(level, scope.above()).isPresent()) throw new AssertionError("Bad remote target " + sight);
        var data = level.getDataStorage().computeIfAbsent(ForestSiteData.FACTORY, ForestSiteData.NAME);
        var main = new ChunkPos(origin);
        boolean resumed = REOPEN;
        if (ForestSites.expedition(level).isPresent() != V2) throw new AssertionError("Wrong expedition owner");
        if (data.placed(main.toLong()) != resumed) throw new AssertionError("Wrong starting receipt");
        if (PHASE.equals("resume") && data.placed(new ChunkPos(origin.offset(48, 0, 48)).toLong()))
            throw new AssertionError("Expected unfinished v1 trial");
        Gensokyou.LOGGER.info("FOREST_VERSION_PROBE {} metadata={} loaded={} receipt={}", PHASE, sight, count, resumed);
        if (!LENS) level.setChunkForced(main.x, main.z, true);
    }

    private static void lookThroughTelescope(ServerLevel level, ServerPlayer player) {
        var scope = ForestTelescope.position(ForestSites.origin(level, "marisa").orElseThrow());
        requireBlock(level, scope, "forest_telescope");
        var aim = ForestTelescope.bearing(scope, ForestTelescope.observe(level, scope).orElseThrow());
        player.teleportTo(level, scope.getX() - .5, scope.getY(), scope.getZ() + .5, (float) aim.yaw(), (float) aim.pitch());
        var source = level.getChunkSource();
        int count = source.getLoadedChunksCount();
        player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(scope), Direction.WEST, scope, false));
        var tree = ForestSites.placement(level, "tree").orElseThrow();
        if (source.getLoadedChunksCount() != count) throw new AssertionError("Eyepiece loaded chunks");
        for (int x = tree.minX() >> 4; x <= tree.maxX() >> 4; x++) for (int z = tree.minZ() >> 4; z <= tree.maxZ() >> 4; z++) {
            if (source.getChunkNow(x, z) != null) throw new AssertionError("Loaded remote tree chunk " + x + "," + z);
        }
        Gensokyou.LOGGER.info("FOREST_VERSION_PROBE lens scope={} bearing={} remoteChunks=0", scope, aim);
    }

    private static void firstVisit(ServerLevel level, ServerPlayer player) {
        var main = new ChunkPos(origin);
        level.setChunkForced(main.x, main.z, false);
        if (WELL && REOPEN) return; // Inspect the actual saved position before any travel.
        if (!V2) {
            requireBlock(level, origin.offset(12, 40, 0), "forest_main_reward");
            var data = TreeDungeonData.get(level);
            var progress = data.tree(origin);
            var marker = origin.offset(11, 40, 1);
            var visitor = new java.util.UUID(0, 112358);
            if (PHASE.equals("legacy")) {
                progress.completeTrial(visitor);
                data.setDirty();
                level.setBlock(marker, Blocks.GOLD_BLOCK.defaultBlockState(), 2);
                return;
            }
            if (!progress.completedTrial(visitor) || !level.getBlockState(marker).is(Blocks.GOLD_BLOCK))
                throw new AssertionError("Lost v1 progress or repeated placement");
        } else if (PHASE.equals("reload") && !level.getBlockState(origin.offset(11, 29, -4)).is(Blocks.GOLD_BLOCK)) {
            throw new AssertionError("Repeated v2 placement");
        }
        travel(player, "gensokyo magic_forest tree");
    }

    private static void requireBlock(ServerLevel level, BlockPos pos, String name) {
        var state = level.getBlockState(pos);
        if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(Gensokyou.id(name)))
            throw new AssertionError("Unexpected " + state + " at " + pos + ", expected " + name);
    }

    static void travel(ServerPlayer player, String destination) {
        try {
            var source = player.createCommandSourceStack().withPermission(4);
            if (source.getServer().getCommands().getDispatcher().execute("gs_debug tp " + destination, source) != 1)
                throw new AssertionError("Travel failed: " + destination);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new AssertionError(e); }
    }

    private static void pass(Minecraft mc) {
        Gensokyou.LOGGER.info("FOREST_VERSION_PROBE PASS {} origin={}", PHASE, origin);
        done = true;
        mc.stop();
    }
}
