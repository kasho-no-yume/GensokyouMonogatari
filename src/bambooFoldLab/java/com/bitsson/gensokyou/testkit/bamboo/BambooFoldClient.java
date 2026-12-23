package com.bitsson.gensokyou.testkit.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.bamboo.FoldClientGate;
import com.bitsson.gensokyou.bamboo.FoldFace;
import com.bitsson.gensokyou.testkit.bamboo.BambooFoldWalk.Shot;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationClient;
import qouteall.imm_ptl.core.miscellaneous.IPortalInitialScreen;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;
import qouteall.imm_ptl.core.ducks.IEWorldRenderer;
import qouteall.imm_ptl.core.render.ImmPtlViewArea;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

import static com.bitsson.gensokyou.testkit.bamboo.BambooFoldScene.ROLE;
import static com.bitsson.gensokyou.testkit.bamboo.BambooFoldWalk.FLIGHT;
import static com.bitsson.gensokyou.testkit.bamboo.BambooFoldWalk.GROVE;
import static com.bitsson.gensokyou.testkit.bamboo.BambooFoldWalk.SHOTS;

/** Rendered integrated or TCP observer. Records both the vanilla hit and IP's redirected hit. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class BambooFoldClient {
    private static final boolean SOLO = ROLE.equals("solo");
    private static final boolean BETA = ROLE.equals("beta");
    private static final Path SYNC = SOLO ? Path.of(".") : Path.of("../server");
    private static final Path REPORT = Path.of(SOLO ? "client.txt" : "observations.txt");
    private static final Path FRAMES = Path.of("screenshots");
    private static Shot shot;
    private static boolean launched, captured;
    private static int age, waiting, frameIndex;
    private static int lastCapturedTick;
    private static long lastFrame;
    private static final StringBuilder frames = new StringBuilder();
    private static RemotePlayer deferredPeer;

    private BambooFoldClient() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre event) throws IOException {
        if (!SOLO && !BETA && !ROLE.equals("alpha")) return;
        Minecraft mc = Minecraft.getInstance();
        if (++waiting > 3600) {
            Gensokyou.LOGGER.error("[BAMBOO] Timeout at {} screen={}", shot, mc.screen);
            mc.stop();
            return;
        }
        if (mc.getOverlay() != null) return;
        if (!launched) {
            if (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen
                    || mc.screen instanceof IPortalInitialScreen) launch(mc);
            return;
        }
        if (mc.screen instanceof DisconnectedScreen) {
            mc.stop();
            return;
        }
        if (mc.screen != null || mc.player == null || mc.level == null) return;
        if (shot == null || captured) {
            String step = Files.readString(SYNC.resolve("step.txt"));
            if (step.isBlank() || step.equals("WAIT") || (shot != null && step.equals(shot.name()))) return;
            if (step.equals("DONE")) {
                mc.stop();
                return;
            }
            shot = Shot.valueOf(step);
            age = waiting = frameIndex = lastCapturedTick = 0;
            captured = false;
        }
        age++;
        if (GROVE) {
            if (!BETA) {
                double speed = switch (shot) {
                    case THROUGH, REPLAY, SOUTH_THROUGH -> age <= 8 ? 0.25 : 0;
                    case BACK, REVERSE, SOUTH_BACK -> age <= 8 ? -0.25 : 0;
                    case FLY, BELOW -> age <= 6 ? 2.5 : 0;
                    case FLY_BACK -> age <= 6 ? -2.5 : 0;
                    default -> 0;
                };
                boolean south = shot == Shot.SOUTH_THROUGH || shot == Shot.SOUTH_BACK;
                mc.player.setDeltaMovement(south ? 0 : speed, mc.player.getDeltaMovement().y, south ? speed : 0);
            }
            return;
        }
        if (FLIGHT) {
            if (!BETA) fly(mc);
            return;
        }
        if (age == 12) {
            if ((SOLO || BETA) && shot == Shot.PLACE) KeyMapping.click(mc.options.keyUse.getKey());
            if (((SOLO || BETA) && shot == Shot.REMOVE) || (!BETA && shot == Shot.BREAK) || shot == Shot.TRY_HIDDEN) {
                KeyMapping.click(mc.options.keyAttack.getKey());
            }
        }
        if (shot == Shot.STRAFE && age <= 17) {
            mc.player.setDeltaMovement(0, mc.player.getDeltaMovement().y, age <= 16 ? 0.125 : 0);
        }
        if (!BETA && shot != Shot.STRAFE) {
            double dx = switch (shot) {
                case PUSH, PASS_HIDDEN -> age <= 10 ? 0.2 : 0;
                case AD_HALF, CB_HALF, AD_THROUGH, CB_THROUGH -> age <= 8 ? 0.115 : 0;
                case AD_BACK, CB_BACK -> age <= 16 ? -0.115 : 0;
                default -> 0;
            };
            mc.player.setDeltaMovement(dx, mc.player.getDeltaMovement().y, 0);
        }
    }

    // Fault injection independent of the gate: let terrain and the roster arrive as usual,
    // but defer inserting the actual stationary peer into the client level.
    @SubscribeEvent
    public static void delayPeer(EntityJoinLevelEvent event) {
        if (!BETA && shot == Shot.ENTITY_DELAY && age < 111 && event.getEntity() instanceof RemotePlayer peer) {
            deferredPeer = peer;
            event.setCanceled(true);
        }
    }

    private static void fly(Minecraft mc) throws IOException {
        // Simulate a downlink stall on the lab client only. Server-bound movement keeps flowing.
        var channel = mc.getConnection().getConnection().channel();
        if (shot == Shot.DELAY && (age == 1 || age == 111)) {
            channel.config().setAutoRead(age == 111);
        }
        if (shot == Shot.ENTITY_DELAY && age == 111 && deferredPeer != null) {
            mc.level.addEntity(deferredPeer);
            deferredPeer = null;
        }
        double dx = switch (shot) {
            case FAST, HIGH -> age <= 6 ? 2.5 : 0;
            case FAST_BACK -> age <= 6 ? -2.5 : 0;
            case COLD -> age <= 260 ? 0.75 : 0;
            case RETURN -> age <= 8 ? -0.75 : 0;
            case COLD_FAST -> age <= 78 ? 2.5 : 0;
            case DELAY -> age <= 110 ? 0.75 : 0;
            case ENTITY_DELAY -> age <= 110 ? 2.5 : 0;
            case RECOVER, ENTITY_RECOVER -> age <= 8 ? 0.75 : 0;
            default -> 0;
        };
        var player = mc.player;
        var chunks = mc.level.getChunkSource();
        var face = BambooFoldScene.eastFromA(mc.level);
        String row = shot + " " + age + " " + player.getX() + " " + player.getY() + " " + player.getZ()
                + " " + player.getAbilities().flying + " " + chunks.hasChunk(64, 32) + " " + chunks.hasChunk(65, 32)
                + " " + chunks.getLoadedChunksCount() + " " + channel.config().isAutoRead() + " " + System.nanoTime()
                + " " + (face != null && FoldClientGate.ready(face)) + " " + (deferredPeer != null)
                + " " + (mc.level.players().size() > 1);
        Files.writeString(Path.of("loading.txt"), row + "\n", StandardOpenOption.APPEND);
        player.setDeltaMovement(dx, player.getDeltaMovement().y, 0);
    }

    private static void launch(Minecraft mc) throws IOException {
        if (!SOLO && (!Files.exists(SYNC.resolve("step.txt")) || !Files.readString(SYNC.resolve("step.txt")).equals("WAIT"))) return;
        Files.createDirectories(FRAMES);
        Files.deleteIfExists(REPORT);
        if (GROVE) Files.writeString(Path.of("frame-times.csv"), "step,tick,ns,chunks,received\n");
        if (FLIGHT && !BETA) {
            Files.writeString(Path.of("loading.txt"), "step tick x y z flying C D clientChunks reading nanoTime ADReady deferred peer\n");
        }
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = true;
        mc.options.autoJump().set(false);
        mc.options.renderDistance().set(5);
        mc.options.simulationDistance().set(5);
        mc.options.framerateLimit().set(60);
        if (SOLO) {
            mc.createWorldOpenFlows().createFreshLevel("fold-" + UUID.randomUUID(),
                    new LevelSettings("Bamboo fold lab", GameType.CREATIVE, false, Difficulty.PEACEFUL,
                            true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(424242, false, false),
                    r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(), mc.screen);
        } else {
            var server = new ServerData("Bamboo fold lab", "127.0.0.1:25582", ServerData.Type.OTHER);
            ConnectScreen.startConnecting(mc.screen, mc, ServerAddress.parseString(server.ip), server, false, null);
        }
        launched = true;
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Post event) throws IOException {
        if (shot == null || captured) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;
        if (GROVE) {
            long now = System.nanoTime();
            if (lastFrame != 0) frames.append(shot).append(',').append(age).append(',').append(now - lastFrame)
                    .append(',').append(mc.level.getChunkSource().getLoadedChunksCount()).append(',')
                    .append(mc.getConnection().getConnection().getAverageReceivedPackets()).append('\n');
            lastFrame = now;
        }
        if (age < shot.ticks) {
            if ((shot == Shot.AD_THROUGH || shot == Shot.CB_THROUGH || shot == Shot.FAST
                    || shot == Shot.THROUGH || shot == Shot.FLY || shot == Shot.SOUTH_THROUGH
                    || shot == Shot.FAST_BACK || shot == Shot.HIGH) && age <= 12) {
                saveFrame(mc, shot + "-" + frameIndex++);
            } else if (FLIGHT && !BETA && age != lastCapturedTick && sampleApproach()) {
                saveFrame(mc, shot + "-t" + age);
                lastCapturedTick = age;
            }
            return;
        }
        saveFrame(mc, shot.name());
        if (GROVE) {
            Files.writeString(Path.of("frame-times.csv"), frames, StandardOpenOption.APPEND);
            frames.setLength(0);
            lastFrame = 0;
        }
        if (shot == SHOTS[SHOTS.length - 1]) Files.writeString(REPORT, "DONE\n", StandardOpenOption.APPEND);
        Files.writeString(SYNC.resolve(BETA ? "b.ack" : "a.ack"), shot.name());
        captured = true;
    }

    private static boolean sampleApproach() {
        return switch (shot) {
            case COLD -> age == 212 || age == 236 || age == 250 || (age >= 254 && age <= 258);
            case COLD_FAST -> age == 63 || age == 71 || (age >= 74 && age <= 79);
            case DELAY, ENTITY_DELAY -> age == 75 || age == 85 || age == 95 || age == 109 || age == 120;
            case RECOVER, ENTITY_RECOVER -> age == 3 || age == 6;
            default -> false;
        };
    }

    private static void saveFrame(Minecraft mc, String name) throws IOException {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(FRAMES.resolve(name + ".png"));
        }
        String row = name + " " + mc.player.position() + " camera=" + mc.gameRenderer.getMainCamera().getPosition()
                + " local=" + target(mc.hitResult) + " remote=" + target(BlockManipulationClient.remoteHitResult);
        if (BETA) {
            for (var other : mc.level.players()) {
                if (other != mc.player) row += " peer=" + other.getId() + "@" + other.getPosition(RenderStates.getPartialTick());
            }
        }
        if (GROVE && !name.contains("-")) {
            for (var portal : GlobalPortalStorage.getGlobalPortals(mc.level)) {
                var face = new FoldFace(portal);
                if (!FoldFace.matches(portal) || face.direction() < 0 || portal.getDistanceToNearestPointInPortal(mc.player.position()) > 20) continue;
                row += " ready=" + FoldClientGate.ready(face);
                if (((IEWorldRenderer) mc.levelRenderer).ip_getBuiltChunkStorage() instanceof ImmPtlViewArea area) {
                    for (var dest : face.columns(false)) {
                        row += " " + dest + ":" + mc.level.hasChunk(dest.x, dest.z);
                        for (int y = 4; y <= 6; y++) {
                            var section = area.rawGet(dest.x, y, dest.z);
                            row += section == null ? "-" : section.getCompiled() == net.minecraft.client.renderer.chunk.SectionRenderDispatcher.CompiledSection.UNCOMPILED
                                    ? (section.hasAllNeighbors() ? "U" : "N") : "C";
                        }
                    }
                }
            }
        }
        Files.writeString(REPORT, row + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    private static String target(HitResult hit) {
        if (hit == null) return "-";
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            return block.getBlockPos().toShortString() + "/" + block.getDirection();
        }
        return hit.getType().name();
    }
}
