package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.SpiritPowerClientState;
import com.bitsson.gensokyou.spirit.ModAttachments;
import com.bitsson.gensokyou.spirit.SpiritPowerData;
import com.bitsson.gensokyou.spirit.grace.GraceFlight;
import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Explicit fresh-world keyboard capture. Excluded with all testkit classes from the production jar. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class DanmakuFlightCalibration {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.danmakuFlightCalibration");
    private static final String[] CASES = {"forward_release", "reverse", "diagonal", "vertical", "combined", "turning", "sprint_transition"};
    private static final Gson JSON = new Gson();
    private static final Object IO = new Object();
    private static boolean launched, done;
    private static volatile boolean capturing;
    private static volatile String activeCase = "";
    private static Path directory, latest;
    private static int age, caseIndex, step, readyAge, clientSamples, serverSamples;
    private static CompletableFuture<Void> setup;
    private static Map<String, Object> before, input;

    private DanmakuFlightCalibration() {}

    @SubscribeEvent public static void client(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (++age > 12000) throw new IllegalStateException("flight capture timed out");
            if (mc.getOverlay() != null) return;
            if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                launched = true;
                Path root = mc.gameDirectory.toPath();
                latest = root.resolve("latest.json");
                directory = root.resolve("traces").resolve(UUID.randomUUID().toString());
                Files.createDirectories(directory);
                manifest(false, "capturing");
                mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(3);
                mc.options.simulationDistance().set(5);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("danmaku-flight-" + UUID.randomUUID(),
                        new LevelSettings("Danmaku flight capture", GameType.SURVIVAL, false,
                                Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1701, false, false), registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            if (!launched || mc.player == null || mc.level == null || mc.screen != null || capturing) return;
            release(mc);
            if (caseIndex == CASES.length * 2) {
                manifest(true, "captured");
                Gensokyou.LOGGER.info("DANMAKU_FLIGHT_CAPTURE COMPLETE client={} server={}", clientSamples, serverSamples);
                done = true; mc.stop(); return;
            }
            var server = mc.getSingleplayerServer();
            if (server == null) return;
            boolean inertia = caseIndex < CASES.length;
            if (setup == null) {
                readyAge = 0;
                var id = mc.player.getUUID();
                setup = CompletableFuture.runAsync(() -> {
                    var player = server.getPlayerList().getPlayer(id);
                    if (player == null) throw new IllegalStateException("missing calibration player");
                    player.setGameMode(GameType.SURVIVAL);
                    player.removeAllEffects();
                    ModAttachments.set(player, SpiritPowerData.initial().withTemper(1).withFlightInertia(inertia));
                    GraceFlight.applyPermission(player);
                    GraceFlight.syncGraceState(player);
                    player.getAbilities().flying = true;
                    player.getAbilities().setFlyingSpeed(.05F);
                    player.onUpdateAbilities();
                    player.teleportTo(player.serverLevel(), .5, 200, .5, 0, 0);
                    player.setDeltaMovement(Vec3.ZERO);
                }, server);
                return;
            }
            if (!setup.isDone()) return;
            setup.join();
            if (!mc.player.getAbilities().mayfly || SpiritPowerClientState.flightInertia() != inertia) return;
            if (++readyAge < 20) return;
            mc.player.getAbilities().flying = true;
            mc.player.onUpdateAbilities();
            mc.player.setPos(.5, 200, .5);
            mc.player.setDeltaMovement(Vec3.ZERO);
            mc.player.setYRot(0); mc.player.setXRot(0); mc.player.setSprinting(false);
            activeCase = CASES[caseIndex % CASES.length] + ":inertia-" + inertia;
            step = 0;
            capturing = true;
        } catch (Throwable failure) { fail(mc, failure); }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void pre(PlayerTickEvent.Pre event) {
        if (!ENABLED || done || !capturing || !event.getEntity().level().isClientSide()) return;
        var mc = Minecraft.getInstance();
        if (event.getEntity() != mc.player) return;
        try {
            if (mc.screen != null) throw new IllegalStateException("screen interrupted keyboard capture");
            before = snapshot(mc.player);
            int kind = caseIndex % CASES.length;
            boolean forward = (kind == 0 || kind == 2 || kind == 4) && step < 40
                    || kind == 1 && step < 40 || kind == 5 && step < 80 || kind == 6 && step < 100;
            boolean backward = kind == 1 && step >= 40 && step < 80;
            boolean right = (kind == 2 || kind == 4) && step < 40;
            boolean up = (kind == 3 || kind == 4) && step < 40;
            boolean down = kind == 3 && step >= 40 && step < 80;
            boolean sprint = kind == 6 && step >= 40 && step < 80;
            float turn = kind == 5 && step < 80 ? 3 : 0;
            mc.options.keyUp.setDown(forward); mc.options.keyDown.setDown(backward);
            mc.options.keyLeft.setDown(false); mc.options.keyRight.setDown(right);
            mc.options.keyJump.setDown(up); mc.options.keyShift.setDown(down); mc.options.keySprint.setDown(sprint);
            mc.player.setYRot(mc.player.getYRot() + turn);
            input = Map.of("forward", (forward ? 1 : 0) - (backward ? 1 : 0), "right", right ? 1 : 0,
                    "up", (up ? 1 : 0) - (down ? 1 : 0), "sprint", sprint, "yawRate", turn, "pitchRate", 0);
        } catch (Throwable failure) { fail(mc, failure); }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void post(PlayerTickEvent.Post event) {
        if (!ENABLED || done || !capturing) return;
        try {
            Player player = event.getEntity();
            if (!player.level().isClientSide()) {
                append("server.jsonl", Map.of("case", activeCase, "gameTime", player.level().getGameTime(), "body", snapshot(player)));
                serverSamples++;
                return;
            }
            var mc = Minecraft.getInstance();
            if (player != mc.player || before == null) return;
            append("client.jsonl", Map.of("case", activeCase, "step", step, "gameTime", player.level().getGameTime(),
                    "inertia", SpiritPowerClientState.flightInertia(), "input", input, "before", before, "after", snapshot(player)));
            before = null;
            clientSamples++;
            if (++step == 120) {
                capturing = false; caseIndex++; setup = null; release(mc);
            }
        } catch (Throwable failure) { fail(Minecraft.getInstance(), failure); }
    }

    private static Map<String, Object> snapshot(Player player) {
        var box = player.getBoundingBox();
        var result = new LinkedHashMap<String, Object>();
        result.put("feet", vector(player.position())); result.put("velocity", vector(player.getDeltaMovement()));
        result.put("yaw", player.getYRot()); result.put("pitch", player.getXRot()); result.put("sprinting", player.isSprinting());
        result.put("aabb", Map.of("minX", box.minX, "minY", box.minY, "minZ", box.minZ,
                "maxX", box.maxX, "maxY", box.maxY, "maxZ", box.maxZ));
        result.put("eyeHeight", player.getEyeHeight()); result.put("flyingSpeed", player.getAbilities().getFlyingSpeed());
        result.put("flying", player.getAbilities().flying); result.put("creative", player.isCreative());
        result.put("spectator", player.isSpectator());
        return result;
    }

    private static Map<String, Double> vector(Vec3 p) { return Map.of("x", p.x, "y", p.y, "z", p.z); }
    private static void release(Minecraft mc) {
        for (var key : new net.minecraft.client.KeyMapping[]{mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft,
                mc.options.keyRight, mc.options.keyJump, mc.options.keyShift, mc.options.keySprint}) key.setDown(false);
    }
    private static void append(String file, Object value) throws Exception {
        synchronized (IO) {
            Files.writeString(directory.resolve(file), JSON.toJson(value) + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
    }
    private static void manifest(boolean complete, String reason) throws Exception {
        synchronized (IO) {
            Files.writeString(latest, JSON.toJson(Map.of("version", 1, "complete", complete,
                    "traceDirectory", directory.getFileName().toString(), "clientSamples", clientSamples,
                    "serverSamples", serverSamples, "reason", reason)) + "\n", StandardCharsets.UTF_8);
        }
    }
    private static void fail(Minecraft mc, Throwable failure) {
        done = true; capturing = false;
        Gensokyou.LOGGER.error("DANMAKU_FLIGHT_CAPTURE FAIL", failure);
        try { if (latest != null) manifest(false, failure.getClass().getSimpleName()); }
        catch (Exception ignored) { }
        release(mc); mc.stop();
    }
}
