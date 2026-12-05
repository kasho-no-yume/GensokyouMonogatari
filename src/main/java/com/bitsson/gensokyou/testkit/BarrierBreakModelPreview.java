package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.client.renderer.*;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.behavior.BarrierBreakBehavior;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.*;
import com.bitsson.gensokyou.testkit.scenario.BarrierBreakModelGameTests;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Opt-in acceptance in an isolated world, including the actual three-clip clock. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class BarrierBreakModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.barrierBreakModelPreview");
    private static final BlockPos AT = new BlockPos(0, 100, 0);
    private static final List<Map<String, Object>> REPORT = new ArrayList<>();
    private static boolean launched, verified, finished;
    private static int stage, age, selectionEvents;
    private static CompletableFuture<Void> action;

    private static ModelRitualLayout layout() { return BarrierBreakModelGameTests.layout(); }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void highlight(RenderHighlightEvent.Block event) {
        if (!ENABLED || finished || stage < 4 || stage > 5) return;
        var mc = Minecraft.getInstance(); if (mc.level == null) return;
        var hit = event.getTarget(); var link = ModelRitualAssembly.link(mc.level, hit.getBlockPos());
        if (event.isCanceled() && link != null && link.layout() == layout() && ModelRitualSelection.bounds(layout(), 0).equals(
                ModelRitualSelection.outline(layout(), link.offset(), hit.getLocation().subtract(Vec3.atLowerCornerOf(hit.getBlockPos())))))
            selectionEvents++;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || finished) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen) && mc.getOverlay() == null) {
                launched = true; mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(6); mc.options.simulationDistance().set(6);
                mc.options.fov().set(70); mc.options.guiScale().set(3);
                mc.options.enableVsync().set(false); mc.getWindow().updateVsync(false); mc.options.framerateLimit().set(60);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("barrier-model-" + UUID.randomUUID(),
                        new LevelSettings("Barrier model acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1703, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            var server = mc.getSingleplayerServer();
            if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
            if (!verified) { verifyItems(mc); verified = true; }
            if (action != null) { if (!action.isDone()) return; action.join(); action = null; age = 0; }
            int wait = stage == 8 ? 20 : stage == 9 ? 60 : stage == 10 ? 70 : stage == 11 ? 70 : 40;
            if (++age < wait && stage != 0) return;
            if (stage == 8 && mc.level.getBlockEntity(AT) instanceof RitualCoreBlockEntity core
                    && !core.renderState().enabled() && age < 240) return;
            if (stage == 13 && mc.level.getBlockState(AT.above(2)).is(ModBlocks.SUKIMA.get()) && age < 160) return;
            mc.getToasts().clear(); var uuid = mc.player.getUUID();
            switch (stage) {
                case 0 -> {
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var world = p.serverLevel();
                        p.closeContainer(); p.getInventory().clearContent(); p.setGameMode(GameType.CREATIVE);
                        p.getAbilities().flying = true; p.onUpdateAbilities(); p.setNoGravity(true);
                        world.setDayTime(6000); world.setWeatherParameters(0, 6000, false, false);
                        // World-generation latency is separate from animation acceptance.
                        // Prepare the actual destination before starting the measured opening.
                        var destination = BarrierBreakBehavior.gensokyoLevel(world);
                        if (destination != null) com.bitsson.gensokyou.landmark.HakureiShrineLandmark.ensurePlaced(destination);
                        for (var pos : layout().targets(AT).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                        for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) world.setBlock(AT.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2 | 16 | 32);
                        var tab = ModCreativeTabs.RITUAL_CORES_TAB.get(); tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
                        var stack = tab.getDisplayItems().stream().filter(s -> ModelRitualCoreItem.layout(s) == layout()).findFirst().orElseThrow().copy();
                        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        p.gameMode.useItemOn(p, world, stack, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(AT), Direction.UP, AT.below(), false));
                        if (!(world.getBlockEntity(AT) instanceof PackedRitualBlockEntity)) throw new IllegalStateException("Missing fresh preview");
                        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); overview(p, false);
                    }, server); mc.options.hideGui = true; stage = 1;
                }
                case 1 -> {
                    capture(mc, "preview");
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); near(p);
                        p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(AT), Direction.UP, AT, false));
                        if (!(p.serverLevel().getBlockEntity(AT) instanceof RitualCoreBlockEntity)) throw new IllegalStateException("Model failed to unfold");
                        overview(p, false);
                    }, server); stage = 2;
                }
                case 2 -> {
                    sample(mc, "idle"); capture(mc, "empty-idle");
                    action = CompletableFuture.runAsync(() -> {
                        var world = server.getPlayerList().getPlayer(uuid).serverLevel(); BarrierBreakModelGameTests.offerings(world, (RitualCoreBlockEntity) world.getBlockEntity(AT));
                    }, server); stage = 3;
                }
                case 3 -> {
                    sample(mc, "idle"); capture(mc, "full-idle"); mc.options.hideGui = false;
                    action = CompletableFuture.runAsync(() -> aim(server.getPlayerList().getPlayer(uuid)), server); selectionEvents = 0; stage = 4;
                }
                case 4 -> {
                    selection(mc, "full");
                    action = CompletableFuture.runAsync(() -> {
                        var world = server.getPlayerList().getPlayer(uuid).serverLevel(); ((RitualPedestalBlockEntity) world.getBlockEntity(layout().pedestalPositions(AT).getFirst())).setHeld(ItemStack.EMPTY);
                    }, server); selectionEvents = 0; stage = 5;
                }
                case 5 -> {
                    selection(mc, "empty");
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); BarrierBreakModelGameTests.offerings(p.serverLevel(), (RitualCoreBlockEntity) p.serverLevel().getBlockEntity(AT)); open(p);
                    }, server); stage = 6;
                }
                case 6 -> {
                    if (!(mc.screen instanceof RitualCoreScreen screen) || !screen.getMenu().coreSocketShown()) throw new IllegalStateException("Original GUI/socket absent");
                    capture(mc, "charged-offerings-gui");
                    action = CompletableFuture.runAsync(() -> { var p = server.getPlayerList().getPlayer(uuid); p.closeContainer(); overview(p, false); }, server);
                    mc.options.hideGui = true; stage = 7;
                }
                case 7 -> {
                    action = CompletableFuture.runAsync(() -> {
                        var world = server.getPlayerList().getPlayer(uuid).serverLevel(); var core = (RitualCoreBlockEntity) world.getBlockEntity(AT); core.receive(core.getCapacity());
                    }, server); stage = 8;
                }
                case 8, 9, 10 -> { sample(mc, "opening"); capture(mc, "opening-" + stage); stage++; age = 0; }
                case 11 -> {
                    sample(mc, "open_idle"); capture(mc, "open-idle"); mc.options.hideGui = false;
                    action = CompletableFuture.runAsync(() -> open(server.getPlayerList().getPlayer(uuid)), server); stage = 12;
                }
                case 12 -> {
                    capture(mc, "open-gui"); press(mc, "gui.gensokyou.migration.button"); stage = 13; age = 0;
                }
                case 13 -> {
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var world = p.serverLevel(); p.closeContainer();
                        if (!world.getBlockState(AT).isAir()) throw new IllegalStateException("GUI packing failed");
                        var record = MigrationLedger.get(world).records().stream().filter(r -> r.stage() == MigrationLedger.Stage.SEALED && r.data().getLong("Source") == AT.asLong()).reduce((a, b) -> b).orElseThrow();
                        p.setItemInHand(InteractionHand.MAIN_HAND, RitualMigration.voucher(record.token()));
                        p.gameMode.useItemOn(p, world, p.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(AT), Direction.UP, AT.below(), false));
                        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        p.gameMode.useItemOn(p, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(AT), Direction.UP, AT, false));
                        if (!(world.getBlockEntity(AT) instanceof RitualCoreBlockEntity core) || !core.isBarrierLatched() || record.stage() != MigrationLedger.Stage.COMPLETED)
                            throw new IllegalStateException("Latched migration failed: block=" + world.getBlockState(AT)
                                    + ", gate=" + world.getBlockState(AT.above(2)) + ", voucher=" + record.stage());
                        overview(p, false);
                    }, server); mc.options.hideGui = true; stage = 14;
                }
                case 14 -> {
                    sample(mc, "open_idle"); capture(mc, "restored-open-idle");
                    action = CompletableFuture.runAsync(() -> overview(server.getPlayerList().getPlayer(uuid), true), server); stage = 15;
                }
                case 15 -> {
                    capture(mc, "rear-open-idle"); mc.options.hideGui = false;
                    var selected = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab"); selected.setAccessible(true); selected.set(null, ModCreativeTabs.RITUAL_CORES_TAB.get());
                    var creative = new CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), true); mc.setScreen(creative); creative.mouseScrolled(0, 0, 0, -99); stage = 16; age = 0;
                }
                default -> { capture(mc, "creative-cores"); finish(mc, true); }
            }
        } catch (Exception error) { Gensokyou.LOGGER.error("[BARRIER-CLIENT] FAIL stage={}", stage, error); finish(mc, false); }
    }

    private static void verifyItems(Minecraft mc) {
        var stack = layout().coreStack(); var model = mc.getItemRenderer().getModel(stack, mc.level, null, 0);
        if (stack.getHoverName().getString().equals(stack.getDescriptionId())) throw new IllegalStateException("Missing core translation");
        var gui = model.applyTransform(ItemDisplayContext.GUI, new PoseStack(), false);
        var faces = gui.getQuads(null, null, net.minecraft.util.RandomSource.create(0));
        if (faces.size() != 2 || faces.stream().anyMatch(q -> !q.getSprite().contents().name().toString().equals("gensokyou:item/model_ritual_thumbnails/barrier_break_circle"))) throw new IllegalStateException("Missing two-face thumbnail");
        for (var context : ItemDisplayContext.values()) if (context != ItemDisplayContext.GUI && model.applyTransform(context, new PoseStack(), false).getQuads(null, null, net.minecraft.util.RandomSource.create(0)).size() <= 2) throw new IllegalStateException("Missing 3D item scene");
        var token = new MigrationToken(UUID.randomUUID(), layout().pattern(), 2); var packed = RitualMigration.voucher(token);
        if (!packed.getHoverName().equals(stack.getHoverName()) || mc.getItemRenderer().getModel(packed, mc.level, null, 0) != model || ModelRitualCoreItem.layout(packed) != null || !token.equals(packed.get(ModDataComponents.RITUAL_MIGRATION.get()))) throw new IllegalStateException("Migration display/credential mismatch");
        REPORT.add(Map.of("inventory", "PASS", "guiQuads", faces.size(), "nonGui", "3D", "tier", 2));
    }

    private static void sample(Minecraft mc, String expected) {
        if (!(mc.level.getBlockEntity(AT) instanceof RitualCoreBlockEntity core)) throw new IllegalStateException("Client core missing");
        var animation = ModelRitualAnimations.runtime(layout(), core, mc.level.getGameTime());
        if (animation.clip() != layout().clip(expected)) throw new IllegalStateException("Expected " + expected + ", got " + ModelRitualAnimations.barrierClip(core.renderState()));
        for (int slot = 0; slot < 8; slot++) animation.position(animation.locator(slot));
        REPORT.add(Map.of("clip", expected, "seconds", animation.seconds(), "stage", stage));
        Gensokyou.LOGGER.info("[BARRIER-CLIENT] {} seconds={} stage={}", expected, animation.seconds(), stage);
    }

    private static void selection(Minecraft mc, String state) {
        if (selectionEvents == 0) throw new IllegalStateException("Complete pedestal highlight did not render: " + mc.hitResult);
        REPORT.add(Map.of("pedestal", 0, "state", state, "selectionEvents", selectionEvents)); capture(mc, "selection-" + state);
    }

    private static void aim(ServerPlayer player) {
        var box = ModelRitualSelection.bounds(layout(), 0); var center = box.getCenter();
        var outward = new Vec3(center.x - .5, 0, center.z - .5).normalize();
        var target = center.add(AT.getX(), AT.getY(), AT.getZ()); var eye = target.add(outward.scale(2.5)).add(0, .9, 0);
        var delta = target.subtract(eye);
        player.teleportTo(player.serverLevel(), eye.x, eye.y - player.getEyeHeight(), eye.z,
                (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90), (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z))));
    }

    private static void near(ServerPlayer player) { player.teleportTo(player.serverLevel(), .5, 101, 2.5, 180, 15); }
    private static void overview(ServerPlayer player, boolean rear) { player.teleportTo(player.serverLevel(), rear ? -8 : 8, 106, rear ? -14 : 14, rear ? -30 : 150, 17); }
    private static void open(ServerPlayer player) {
        near(player); player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(AT), Direction.UP, AT, false));
        if (!(player.containerMenu instanceof com.bitsson.gensokyou.menu.RitualCoreMenu)) throw new IllegalStateException("Original core menu absent");
    }
    private static void press(Minecraft mc, String key) {
        if (!(mc.screen instanceof RitualCoreScreen screen)) throw new IllegalStateException("Core screen absent");
        String label = Component.translatable(key).getString();
        screen.children().stream().filter(c -> c instanceof Button b && b.visible && b.active && b.getMessage().getString().equals(label)).map(c -> (Button) c).findFirst().orElseThrow().onPress();
    }
    private static void capture(Minecraft mc, String name) { Screenshot.grab(mc.gameDirectory, "barrier-t2-" + name + ".png", mc.getMainRenderTarget(), r -> {}); }
    private static void finish(Minecraft mc, boolean success) {
        finished = true;
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("barrier-client-report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(REPORT), StandardCharsets.UTF_8);
            Files.writeString(mc.gameDirectory.toPath().resolve("barrier-client-pass.txt"), success ? "BARRIER_CLIENT PASS layouts=1 clips=3" : "BARRIER_CLIENT FAIL", StandardCharsets.UTF_8);
        } catch (Exception error) { Gensokyou.LOGGER.error("Cannot save barrier acceptance", error); }
        Gensokyou.LOGGER.info("[BARRIER-CLIENT] {} layouts=1 clips=3", success ? "PASS" : "FAIL"); mc.stop();
    }
    private BarrierBreakModelPreview() {}
}
