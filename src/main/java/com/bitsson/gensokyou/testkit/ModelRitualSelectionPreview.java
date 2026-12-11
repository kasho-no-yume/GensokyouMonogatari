package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.client.renderer.ModelRitualSelection;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.google.gson.GsonBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Opt-in real-world screenshots and selection-event verification for every pedestal layout. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ModelRitualSelectionPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.modelRitualSelectionPreview");
    private static boolean launched, finished;
    private static List<ModelRitualLayout> layouts;
    private static int index, phase, age, observed, slot;
    private static AABB expected;
    private static Vec3 viewFeet;
    private static float viewYaw, viewPitch;
    private static CompletableFuture<Void> action;
    private static final List<Map<String, Object>> report = new ArrayList<>();

    private static BlockPos anchor() { return new BlockPos(index * 64, 100, 0); }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void highlight(RenderHighlightEvent.Block event) {
        if (!ENABLED || finished || expected == null) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var hit = event.getTarget(); var pos = hit.getBlockPos();
        var link = ModelRitualAssembly.link(mc.level, pos);
        if (link == null || link.layout() != layouts.get(index)) return;
        var actual = ModelRitualSelection.outline(link.layout(), link.offset(),
                hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ()));
        if (event.isCanceled() && expected.equals(actual)) observed++;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || finished) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)
                    && mc.getOverlay() == null) {
                launched = true;
                String pattern = System.getProperty("gensokyou.modelRitualSelectionPattern", "");
                layouts = ModelRitualLayout.all().stream().filter(l -> !l.slots().isEmpty())
                        .filter(l -> pattern.isEmpty() || l.pattern().toString().equals(pattern)).toList();
                if (Boolean.getBoolean("gensokyou.modelRitualSelectionAllFacings")) {
                    layouts = layouts.stream().flatMap(l -> java.util.stream.Stream.of(net.minecraft.core.Direction.NORTH,
                            net.minecraft.core.Direction.EAST, net.minecraft.core.Direction.SOUTH, net.minecraft.core.Direction.WEST)
                            .map(l::facing)).toList();
                }
                if (layouts.isEmpty()) throw new IllegalArgumentException("No pedestal layouts for pattern " + pattern);
                mc.options.pauseOnLostFocus = false; mc.options.hideGui = false;
                mc.options.renderDistance().set(4); mc.options.simulationDistance().set(6);
                mc.options.fov().set(70); mc.options.guiScale().set(3);
                mc.options.enableVsync().set(false); mc.getWindow().updateVsync(false);
                mc.options.framerateLimit().set(60);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("selection-" + UUID.randomUUID(),
                        new LevelSettings("Pedestal selection acceptance", GameType.CREATIVE, false,
                                Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1703, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), mc.screen);
                return;
            }
            var server = mc.getSingleplayerServer();
            if (mc.player == null || mc.level == null || server == null || mc.getOverlay() != null) return;
            mc.getToasts().clear();
            if (action != null) {
                if (!action.isDone()) return;
                action.join(); action = null; age = 0;
            }
            var layout = layouts.get(index); var at = anchor(); var uuid = mc.player.getUUID();
            if (viewFeet != null && phase > 0) {
                mc.player.setPos(viewFeet);
                mc.player.setDeltaMovement(Vec3.ZERO);
                mc.player.setYRot(viewYaw); mc.player.yRotO = viewYaw;
                mc.player.setXRot(viewPitch); mc.player.xRotO = viewPitch;
            }
            if (phase == 0) {
                var selected = layout.slots().stream().max(Comparator.comparingDouble(s -> {
                    var box = Objects.requireNonNull(ModelRitualSelection.bounds(layout, s.id()));
                    var center = box.getCenter(); return center.x * center.x + center.z * center.z;
                })).orElseThrow();
                slot = selected.id(); expected = ModelRitualSelection.bounds(layout, slot); observed = 0;
                action = CompletableFuture.runAsync(() -> {
                    var player = server.getPlayerList().getPlayer(uuid); var world = player.serverLevel();
                    player.closeContainer(); player.getInventory().clearContent(); player.setGameMode(GameType.CREATIVE);
                    player.getAbilities().flying = true; player.onUpdateAbilities(); player.setNoGravity(true);
                    world.setDayTime(6000); world.setWeatherParameters(0, 6000, false, false);
                    layout.targets(at).forEach((pos, state) -> {
                        world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                        world.setBlock(pos, state, 2 | 16 | 32);
                    });
                    ModelRitualAssembly.bind(world, at, layout);
                    aim(player, at, expected);
                }, server);
                phase = 1; return;
            }
            if (++age < (phase == 1 ? 30 : 15)) return;
            if (observed == 0) {
                if (age < 120) return;
                throw new IllegalStateException("No complete pedestal highlight for " + layout.id() + "/" + slot
                        + ", actual hit=" + mc.hitResult + ", position=" + mc.player.position()
                        + ", view=" + mc.player.getYRot() + "/" + mc.player.getXRot());
            }
            String state = phase == 1 ? "empty" : "full";
            Screenshot.grab(mc.gameDirectory, layout.id().getPath() + "-" + layout.facing().getName() + "-" + state + ".png", mc.getMainRenderTarget(), message -> {});
            report.add(Map.of("layout", layout.id().toString(), "facing", layout.facing().getName(), "slot", slot, "state", state,
                    "selectionEvents", observed, "bounds", expected.toString()));
            Gensokyou.LOGGER.info("[PEDESTAL-SELECTION] {} {} PASS slot={} frames={}", layout.id(), state, slot, observed);
            if (phase == 1) {
                action = CompletableFuture.runAsync(() -> {
                    var world = server.getPlayerList().getPlayer(uuid).serverLevel();
                    for (var pos : layout.pedestalPositions(at))
                        ((RitualPedestalBlockEntity) world.getBlockEntity(pos)).setHeld(new ItemStack(Items.DIAMOND));
                }, server);
                phase = 2; observed = 0;
            } else if (++index < layouts.size()) {
                phase = 0; age = 0; expected = null; viewFeet = null;
            } else finish(mc, true);
        } catch (Exception error) {
            Gensokyou.LOGGER.error("[PEDESTAL-SELECTION] FAIL layoutIndex={} phase={}", index, phase, error);
            finish(mc, false);
        }
    }

    private static void aim(ServerPlayer player, BlockPos at, AABB box) {
        var center = box.getCenter();
        var outward = new Vec3(center.x - .5, 0, center.z - .5).normalize();
        // Find a real unobstructed view, rather than aiming blindly through a bridge or railing.
        for (double height : new double[]{.45, .75, .95}) for (double distance : new double[]{3, 2.5, 2})
            for (double angle : new double[]{0, .5, -.5, 1, -1}) {
                var target = new Vec3(center.x, box.minY + box.getYsize() * height, center.z)
                        .add(at.getX(), at.getY(), at.getZ());
                var radial = new Vec3(outward.x * Math.cos(angle) - outward.z * Math.sin(angle), 0,
                        outward.x * Math.sin(angle) + outward.z * Math.cos(angle));
                var eye = target.add(radial.scale(distance)).add(0, .9, 0);
                var hit = player.level().clip(new ClipContext(eye, target, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
                if (hit.getType() != HitResult.Type.BLOCK) continue;
                var pos = hit.getBlockPos(); var link = ModelRitualAssembly.link(player.level(), pos);
                if (link == null || link.layout() != layouts.get(index)
                        || !box.equals(ModelRitualSelection.outline(link.layout(), link.offset(),
                        hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ())))) continue;
                var delta = target.subtract(eye);
                float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90);
                float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z)));
                player.teleportTo(player.serverLevel(), eye.x, eye.y - player.getEyeHeight(), eye.z, yaw, pitch);
                viewFeet = new Vec3(eye.x, eye.y - player.getEyeHeight(), eye.z); viewYaw = yaw; viewPitch = pitch;
                return;
            }
        throw new IllegalStateException("No unobstructed selection view for " + layouts.get(index).id() + "/" + slot);
    }

    private static void finish(Minecraft mc, boolean success) {
        finished = true;
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("pedestal-selection-report.json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(report), StandardCharsets.UTF_8);
            Files.writeString(mc.gameDirectory.toPath().resolve("pedestal-selection-pass.txt"),
                    success ? "PEDESTAL_SELECTION PASS layouts=" + layouts.size() : "PEDESTAL_SELECTION FAIL", StandardCharsets.UTF_8);
        } catch (Exception error) { Gensokyou.LOGGER.error("Cannot save pedestal selection acceptance", error); }
        mc.stop();
    }

    private ModelRitualSelectionPreview() {}
}
