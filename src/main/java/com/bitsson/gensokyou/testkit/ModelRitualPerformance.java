package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.client.VisualPreferences;
import com.bitsson.gensokyou.config.GensokyouClientConfig;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.client.renderer.ModelRitualStaticMeshes;
import com.bitsson.gensokyou.ritual.RitualBuilderPlacement;
import com.bitsson.gensokyou.ritual.RitualPatternLoader;
import com.bitsson.gensokyou.ritual.migration.RitualMigration;
import com.bitsson.gensokyou.ritual.migration.MigrationLedger;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Opt-in, disposable flat-world baseline. Counts actual BER submissions, not placed models. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ModelRitualPerformance {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.modelRitualPerf");
    private static final boolean SUPPLEMENT = Boolean.getBoolean("gensokyou.modelRitualPerfSupplement");
    private static final boolean OFFERS = !Boolean.getBoolean("gensokyou.modelRitualPerfNoOffers");
    private static final long SECOND = 1_000_000_000L;
    private static final int FLAGS = 2 | 16 | 32;
    private record Stage(String mode, int count) {}
    private record Frame(long ns, int submissions) {}
    private static final List<Stage> STAGES = SUPPLEMENT ? List.of(new Stage("model", 1), new Stage("mixed", 4),
            new Stage("mixedNight", 4), new Stage("mixedReload", 4), new Stage("preview", 10))
            : List.of(new Stage("empty", 0), new Stage("legacy", 10),
            new Stage("model", 1), new Stage("model", 10), new Stage("model", 50),
            new Stage("model", 100), new Stage("mixed", 4), new Stage("mixedTurn", 4));
    private static final List<Frame> frames = new ArrayList<>();
    private static final List<Long> ticks = new ArrayList<>();
    private static final List<BlockPos> anchors = new ArrayList<>(), written = new ArrayList<>();
    private static volatile long sampleStart, sampleEnd;
    private static long lastFrame, tickStart;
    private static int stageIndex, submissions, loaded, formed;
    private static boolean launched, discardFirstFrame;
    private static CompletableFuture<Void> setup;
    private static ModelRitualStaticMeshes.Stats meshStart, meshEnd, reloadStart;

    public static void submitted() { submissions++; }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (!ENABLED || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        long now = System.nanoTime();
        if (now >= sampleStart && now < sampleEnd && lastFrame >= sampleStart) {
            if (discardFirstFrame) {
                discardFirstFrame = false;
                meshStart = ModelRitualStaticMeshes.stats();
            } else {
                frames.add(new Frame(now - lastFrame, submissions));
                meshEnd = ModelRitualStaticMeshes.stats();
            }
        }
        lastFrame = now;
        submissions = 0;
    }

    @SubscribeEvent public static void preTick(ServerTickEvent.Pre event) {
        if (ENABLED) tickStart = System.nanoTime();
    }

    @SubscribeEvent public static void postTick(ServerTickEvent.Post event) {
        if (!ENABLED) return;
        long now = System.nanoTime();
        if (tickStart >= sampleStart && now < sampleEnd) ticks.add(now - tickStart);
    }

    @SubscribeEvent public static void clientTick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        var mc = Minecraft.getInstance();
        if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)
                && mc.getOverlay() == null) {
            launched = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.hideGui = true;
            mc.options.renderDistance().set(12);
            mc.options.simulationDistance().set(12);
            mc.options.fov().set(95);
            mc.options.enableVsync().set(false);
            mc.getWindow().updateVsync(false);
            mc.options.framerateLimit().set(260);
            mc.getWindow().setFramerateLimit(260);
            GensokyouClientConfig.FX_QUALITY.set(System.getProperty("gensokyou.modelRitualPerfFx", "high"));
            var rules = new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("perf-" + UUID.randomUUID(),
                    new LevelSettings("Ritual benchmark", GameType.CREATIVE, false, Difficulty.PEACEFUL,
                            true, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(1701, false, false),
                    registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(), mc.screen);
            return;
        }
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
        if (sampleEnd != 0) {
            if (System.nanoTime() < sampleEnd) return;
            long end = sampleEnd;
            Stage stage = STAGES.get(stageIndex++);
            sampleEnd = 0;
            if (stage.mode().startsWith("mixed") || stage.mode().equals("preview")) {
                String cache = ModelRitualStaticMeshes.enabled() ? "on" : "off";
                Screenshot.grab(mc.gameDirectory, "model-ritual-perf-cache-" + cache + "-" + stage.mode() + ".png",
                        mc.getMainRenderTarget(), ignored -> {});
            }
            var measuredFrames = List.copyOf(frames);
            var measuredMeshStart = meshStart;
            var measuredMeshEnd = meshEnd;
            setup = CompletableFuture.runAsync(() -> {
                var world = server.overworld();
                loaded = 0; formed = 0;
                for (int i = 0; i < stage.count(); i++) {
                    var at = anchor(stage, i);
                    if (!world.hasChunkAt(at)) continue;
                    loaded++;
                    if (world.getBlockEntity(at) instanceof RitualCoreBlockEntity core && core.activeMatch() != null) {
                        var match = core.activeMatch();
                        if (stage.mode().startsWith("mixed")) {
                            var expected = mixedLayouts().get(i);
                            if (match.patternId().equals(expected.pattern()) && match.level() == expected.level()) formed++;
                        } else if (match.level() == 5) formed++;
                    }
                }
                report(stage, end, measuredFrames, measuredMeshStart, measuredMeshEnd);
            }, server);
            return;
        }
        if (setup != null) {
            if (!setup.isDone()) return;
            try { setup.join(); } catch (RuntimeException error) {
                Gensokyou.LOGGER.error("[RITUAL-PERF] Setup or reporting failed", error);
                mc.stop(); stageIndex = STAGES.size(); return;
            }
            setup = null;
            if (sampleStart == 0) {
                frames.clear();
                ticks.clear(); // Reload keeps the world, so it has no build step to reset tick samples.
                discardFirstFrame = true;
                meshStart = meshEnd = ModelRitualStaticMeshes.stats();
                sampleStart = System.nanoTime() + 12 * SECOND;
                sampleEnd = sampleStart + 12 * SECOND;
                return;
            }
            sampleStart = 0;
        }
        if (stageIndex >= STAGES.size()) {
            try {
                java.nio.file.Files.writeString(mc.gameDirectory.toPath().resolve("model-ritual-perf-pass.txt"),
                        "RITUAL_PERF PASS stages=" + STAGES.size() + " staticMeshes=" + ModelRitualStaticMeshes.enabled()
                                + " offers=" + OFFERS + " fxQuality=" + VisualPreferences.quality() + "\n");
            } catch (java.io.IOException failure) { Gensokyou.LOGGER.error("[RITUAL-PERF] Cannot write acceptance marker", failure); }
            mc.stop(); return;
        }
        Stage stage = STAGES.get(stageIndex);
        if (stageIndex == 0) {
            Gensokyou.LOGGER.info("[RITUAL-PERF] renderer={} framebuffer={}x{} view=12 simulation=12 fov=95 vsync=false uncapped (260 sentinel) staticMeshes={} offers={} fxQuality={} meshCounters=sample-only",
                    GL11.glGetString(GL11.GL_RENDERER), mc.getWindow().getWidth(), mc.getWindow().getHeight(),
                    ModelRitualStaticMeshes.enabled(), OFFERS, VisualPreferences.quality());
        }
        if (stage.mode().equals("mixedReload")) {
            var before = ModelRitualStaticMeshes.stats();
            reloadStart = before;
            setup = mc.reloadResourcePacks().thenRun(() -> {
                var after = ModelRitualStaticMeshes.stats();
                Gensokyou.LOGGER.info("[RITUAL-PERF] resourceReload clears={}->{} releasedBytes/entries={}/{} uploads={}->{} residentBytes/entries={}/{}",
                        before.clears(), after.clears(), after.releasedBytes() - before.releasedBytes(),
                        after.releasedEntries() - before.releasedEntries(), before.uploads(), after.uploads(), after.bytes(), after.entries());
                // The world can render during LoadingOverlay's fade and repopulate the new cache
                // before this future completes. Verify releases, not an empty cache at that later instant.
                if (after.clears() <= before.clears()
                        || after.releasedBytes() - before.releasedBytes() < before.bytes()
                        || after.releasedEntries() - before.releasedEntries() < before.entries())
                    throw new IllegalStateException("Resource reload did not release old meshes: " + before + " -> " + after);
            });
            // Continue with the same stage after the reload; the world remains the night scene.
            sampleStart = 0;
            return;
        }
        var uuid = mc.player.getUUID();
        setup = CompletableFuture.runAsync(() -> {
            ticks.clear();
            var player = server.getPlayerList().getPlayer(uuid);
            var world = player.serverLevel();
            if (stageIndex == 0) {
                for (int z = 0; z < 10; z++) for (int x = 0; x < 10; x++) anchors.add(new BlockPos(16*x-72, 140, 16*z-72));
                anchors.sort(Comparator.comparingInt(p -> p.getX()*p.getX() + p.getZ()*p.getZ()));
                world.setDayTime(1000);
                player.getAbilities().flying = true; player.onUpdateAbilities(); player.setNoGravity(true);
                player.teleportTo(world, 0, 250, 34, 180, 71);
            }
            if (stage.mode().equals("preview")) player.teleportTo(world, 0, 187, 15, 180, 72);
            if (stage.mode().startsWith("mixed")) player.teleportTo(world, 0, 250, 34,
                    stage.mode().equals("mixedTurn") ? 90 : 180, 71);
            if (stage.mode().equals("mixedNight")) world.setDayTime(18000);
            if (SUPPLEMENT && stage.mode().equals("model")) {
                probe(world, player, anchors.getFirst(), 5);
                probe(world, player, anchors.get(1), 5);
                probe(world, player, anchors.get(2), 1);
                for (int i = 1; i < 3; i++) {
                    var at = anchors.get(i);
                    var copies = ModelRitualLayout.chinkon(i == 1 ? 5 : 1).targets(at).keySet();
                    for (var pos : copies) world.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
                    written.removeAll(copies);
                }
                player.teleportTo(world, 0, 250, 34, 180, 71);
            } else build(world, stage);
        }, server);
    }

    private static void build(ServerLevel world, Stage stage) {
        long start = System.nanoTime();
        for (BlockPos pos : written) world.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
        written.clear();
        var layout = ModelRitualLayout.chinkon(5);
        var pattern = RitualPatternLoader.byId(layout.pattern()).orElseThrow();
        var slice = RitualBuilderPlacement.sliceFor(pattern, 5);
        for (int i = 0; i < stage.count(); i++) {
            BlockPos at = anchor(stage, i);
            var selectedLayout = stage.mode().startsWith("mixed") ? mixedLayouts().get(i) : layout;
            switch (stage.mode()) {
                case "legacy" -> {
                    for (var e : slice.blocks()) {
                        var state = RitualBuilderPlacement.resolveState(pattern, e, 5);
                        if (state == null) continue;
                        var pos = at.offset(e.x(), e.y(), e.z());
                        world.setBlock(pos, state, FLAGS);
                        written.add(pos);
                        if (world.getBlockEntity(pos) instanceof RitualPedestalBlockEntity pedestal) fill(pedestal);
                    }
                }
                case "model" -> {
                    for (var e : layout.targets(at).entrySet()) {
                        world.setBlock(e.getKey(), e.getValue(), FLAGS);
                        written.add(e.getKey());
                    }
                    ModelRitualAssembly.bind(world, at, layout);
                    for (var slot : layout.slots()) fill((RitualPedestalBlockEntity) world.getBlockEntity(at.offset(slot.cell())));
                }
                case "mixed", "mixedTurn", "mixedNight" -> {
                    for (var e : selectedLayout.targets(at).entrySet()) {
                        world.setBlock(e.getKey(), e.getValue(), FLAGS);
                        written.add(e.getKey());
                    }
                    ModelRitualAssembly.bind(world, at, selectedLayout);
                    for (var slot : selectedLayout.slots()) fill((RitualPedestalBlockEntity) world.getBlockEntity(at.offset(slot.cell())));
                }
                case "preview" -> {
                    world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
                    ((PackedRitualBlockEntity) world.getBlockEntity(at)).setFreshLayout(layout);
                    written.add(at);
                }
                default -> throw new IllegalStateException(stage.mode());
            }
        }
        Gensokyou.LOGGER.info("[RITUAL-PERF] built {} x{} blocks={} offers={} viewYaw={} fxQuality={} setupMs={}",
                stage.mode(), stage.count(), written.size(), OFFERS ? "all-slots" : "empty", stage.mode().equals("mixedTurn") ? 90 : 180,
                VisualPreferences.quality(), (System.nanoTime()-start)/1e6);
    }

    private static List<ModelRitualLayout> mixedLayouts() {
        return List.of(ModelRitualLayout.chinkon(5), ModelRitualLayout.byId("gensokyou:kagutsuchi_hearth_t3"),
                ModelRitualLayout.byId("gensokyou:reiyoku_circle_t3"), ModelRitualLayout.byId("gensokyou:bousen_circle_t3"));
    }

    private static void probe(ServerLevel world, net.minecraft.server.level.ServerPlayer player, BlockPos at, int tier) {
        var layout = ModelRitualLayout.chinkon(tier);
        var chunks = layout.targets(at).keySet().stream().map(net.minecraft.world.level.ChunkPos::new).distinct().toList();
        for (var chunk : chunks) world.getChunk(chunk.x, chunk.z);
        long emptyBytes = chunkBytes(world, chunks);
        world.setBlockAndUpdate(at.below(), Blocks.SMOOTH_STONE.defaultBlockState());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        var packed = (PackedRitualBlockEntity) world.getBlockEntity(at);
        packed.setFreshLayout(layout);
        long previewBytes = chunkBytes(world, chunks);
        player.teleportTo(world, at.getX() + .5, at.getY() + 2, at.getZ() + 4, 180, 15);
        long start = System.nanoTime();
        RitualMigration.useFresh(player, at, packed);
        double expandMs = (System.nanoTime() - start) / 1e6;
        if (!(world.getBlockEntity(at) instanceof RitualCoreBlockEntity)) throw new IllegalStateException("T" + tier + " transaction did not expand");
        written.addAll(layout.targets(at).keySet());
        for (var slot : layout.slots()) fill((RitualPedestalBlockEntity) world.getBlockEntity(at.offset(slot.cell())));
        long modelBytes = chunkBytes(world, chunks);
        int hits = 0;
        for (var slot : layout.slots()) {
            var hit = world.clip(new ClipContext(new Vec3(at.getX()+.5+slot.x()/16, at.getY()+slot.y()/16+2, at.getZ()+.5+slot.z()/16),
                    new Vec3(at.getX()+.5+slot.x()/16, at.getY()+slot.y()/16-.1, at.getZ()+.5+slot.z()/16),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            if (hit.getType() == BlockHitResult.Type.BLOCK && ModelRitualAssembly.offeringSlot(world, hit.getBlockPos()) == slot.id()) hits++;
        }
        long ledgerBytes;
        try {
            ledgerBytes = java.nio.file.Files.size(world.getServer().getWorldPath(LevelResource.ROOT)
                    .resolve("data").resolve(MigrationLedger.FILE_ID + ".dat"));
        } catch (java.io.IOException failure) { throw new IllegalStateException("Cannot measure committed ledger", failure); }
        Gensokyou.LOGGER.info("[RITUAL-PERF] T{} transactionMs={} offerRayHits={}/4 chunks={} uncompressedPacketBytes empty/preview/model={}/{}/{} ledgerRecords/bytes={}/{}",
                tier, expandMs, hits, chunks.size(), emptyBytes, previewBytes, modelBytes,
                MigrationLedger.get(world).records().size(), ledgerBytes);
    }

    private static long chunkBytes(ServerLevel world, List<net.minecraft.world.level.ChunkPos> chunks) {
        long total = 0;
        for (var pos : chunks) {
            var chunk = world.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null) throw new IllegalStateException("Missing benchmark chunk " + pos);
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
            try {
                ClientboundLevelChunkWithLightPacket.STREAM_CODEC.encode(buffer,
                        new ClientboundLevelChunkWithLightPacket(chunk, world.getChunkSource().getLightEngine(), null, null));
                total += buffer.readableBytes();
            } finally { buffer.release(); }
        }
        return total;
    }

    private static void fill(RitualPedestalBlockEntity pedestal) {
        if (OFFERS) pedestal.setHeld(new ItemStack(ModItems.BOSS_RESIDUAL_CODEX.get()));
    }

    private static BlockPos anchor(Stage stage, int i) {
        if (stage.mode().startsWith("mixed")) return switch (i) {
            case 0 -> new BlockPos(-72, 140, -72);
            case 1 -> new BlockPos(72, 140, -72);
            case 2 -> new BlockPos(-72, 140, 72);
            case 3 -> new BlockPos(72, 140, 72);
            default -> throw new IndexOutOfBoundsException(i);
        };
        var p = anchors.get(i);
        return stage.mode().equals("legacy") ? new BlockPos(p.getX()*5/2, p.getY(), p.getZ()*5/2) : p;
    }

    private static void report(Stage stage, long end, List<Frame> measuredFrames,
                               ModelRitualStaticMeshes.Stats meshStart, ModelRitualStaticMeshes.Stats meshEnd) {
        if (measuredFrames.isEmpty()) throw new IllegalStateException("No frames sampled for " + stage);
        if (stage.mode().equals("mixedReload") && ModelRitualStaticMeshes.enabled()
                && reloadStart.entries() > 0 && meshEnd.uploads() <= reloadStart.uploads())
            throw new IllegalStateException("Resource reload did not rebuild visible static meshes");
        var frameTimes = measuredFrames.stream().map(Frame::ns).sorted().toList();
        var counts = measuredFrames.stream().map(Frame::submissions).sorted().toList();
        var tickTimes = ticks.stream().sorted().toList();
        long full = counts.stream().filter(n -> n == stage.count()).count();
        var fullFrameTimes = measuredFrames.stream().filter(f -> f.submissions() == stage.count()).map(Frame::ns).sorted().toList();
        Gensokyou.LOGGER.info("[RITUAL-PERF] {} x{} loaded={} formed={} frames={} durationSec={} submittedMin/Median/Max={}/{}/{} fullFrames={} frameP50/P95/P99Ms={}/{}/{} fullFrameP95Ms={} ticks={} MSPT50/95/99={}/{}/{} meshHits/uploads/draws/fallbacks={}/{}/{}/{} meshBytes/entries={}/{} meshUploadsTotal/clears={}/{} heapMiB={}",
                stage.mode(), stage.count(), loaded, formed, measuredFrames.size(), (end-sampleStart)/1e9,
                pick(counts, 0), pick(counts, .50), pick(counts, 1), full, ms(frameTimes, .50), ms(frameTimes, .95), ms(frameTimes, .99),
                ms(fullFrameTimes, .95), ticks.size(), ms(tickTimes, .50), ms(tickTimes, .95), ms(tickTimes, .99),
                meshEnd.hits() - meshStart.hits(), meshEnd.uploads() - meshStart.uploads(),
                meshEnd.draws() - meshStart.draws(), meshEnd.fallbacks() - meshStart.fallbacks(), meshEnd.bytes(), meshEnd.entries(),
                meshEnd.uploads(), meshEnd.clears(),
                (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576);
    }

    private static long pick(List<Integer> sorted, double p) {
        return sorted.isEmpty() ? -1 : sorted.get(Math.max(0, (int) Math.ceil(sorted.size()*p)-1));
    }

    private static double ms(List<Long> sorted, double p) {
        return sorted.isEmpty() ? Double.NaN : sorted.get(Math.max(0, (int) Math.ceil(sorted.size()*p)-1)) / 1e6;
    }
}
