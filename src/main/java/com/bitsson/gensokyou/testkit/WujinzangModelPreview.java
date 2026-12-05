package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.client.renderer.*;
import com.bitsson.gensokyou.client.screen.WujinzangTerminalScreen;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.WujinzangTerminalMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.behavior.WujinzangStorage;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.*;
import com.bitsson.gensokyou.testkit.scenario.WujinzangModelGameTests;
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
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Opt-in disposable client world: actual GUI start/stop, four clips, crystal hosts and migration. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class WujinzangModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.wujinzangModelPreview");
    private static final List<Map<String, Object>> REPORT = new ArrayList<>();
    private static boolean launched, verified, finished;
    private static int tier, stage, age, selectionEvents;
    private static CompletableFuture<Void> action;
    private static ModelRitualLayout layout() { return WujinzangModelGameTests.layout(tier); }
    private static BlockPos anchor() { return new BlockPos(tier * 80, 110, 0); }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void highlight(RenderHighlightEvent.Block event) {
        if (!ENABLED || finished || stage != 3 && stage != 17) return;
        var mc = Minecraft.getInstance(); if (mc.level == null) return;
        var hit = event.getTarget(); var link = ModelRitualAssembly.link(mc.level, hit.getBlockPos());
        if (event.isCanceled() && link != null && link.layout() == layout()
                && ModelRitualSelection.bounds(layout(), 0).equals(ModelRitualSelection.outline(layout(),
                    link.offset(), hit.getLocation().subtract(Vec3.atLowerCornerOf(hit.getBlockPos()))))) selectionEvents++;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || finished) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen) && mc.getOverlay() == null) {
                launched = true; mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(7); mc.options.simulationDistance().set(6);
                mc.options.fov().set(70); mc.options.guiScale().set(3);
                mc.options.enableVsync().set(false); mc.getWindow().updateVsync(false); mc.options.framerateLimit().set(60);
                var rules = new GameRules(); rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null); rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("wujinzang-" + UUID.randomUUID(),
                        new LevelSettings("Wujinzang model acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1704, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            var server = mc.getSingleplayerServer();
            if (server == null || mc.level == null || mc.player == null || mc.getOverlay() != null) return;
            if (!verified) { verifyItems(mc); verified = true; }
            if (action != null) {
                if (!action.isDone()) return;
                action.join(); action = null; age = 0;
            }
            age++; if (stage != 0 && age < (stage == 6 || stage == 10 ? 6 : stage == 7 || stage == 11 ? 12 : 35)) return;
            var at = anchor(); int t = tier; var uuid = mc.player.getUUID(); mc.getToasts().clear();
            switch (stage) {
                case 0 -> {
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var l = layout();
                        p.closeContainer(); p.getInventory().clearContent(); p.setGameMode(GameType.CREATIVE);
                        p.getAbilities().flying = true; p.onUpdateAbilities(); p.setNoGravity(true);
                        w.setDayTime(6000); w.setWeatherParameters(0, 6000, false, false);
                        for (var pos : l.targets(at).keySet()) w.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                        w.setBlock(at.below(), Blocks.SMOOTH_STONE.defaultBlockState(), 2 | 16 | 32);
                        var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
                        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(w.enabledFeatures(), true, w.registryAccess()));
                        var stack = tab.getDisplayItems().stream().filter(s -> ModelRitualCoreItem.layout(s) == l).findFirst().orElseThrow().copy();
                        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        p.gameMode.useItemOn(p, w, stack, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        if (!(w.getBlockEntity(at) instanceof PackedRitualBlockEntity)) throw new IllegalStateException("Fresh package absent");
                        overview(p, at, t, false);
                    }, server); mc.options.hideGui = true; stage = 1;
                }
                case 1 -> {
                    capture(mc, "preview");
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); near(p, at);
                        p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                        if (!(p.serverLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity)) throw new IllegalStateException("Unfold failed");
                        overview(p, at, t, false);
                    }, server); stage = 2;
                }
                case 2 -> {
                    sample(mc, "idle"); capture(mc, "idle");
                    action = CompletableFuture.runAsync(() -> aim(server.getPlayerList().getPlayer(uuid), at), server);
                    mc.options.hideGui = false; selectionEvents = 0; stage = 3;
                }
                case 3 -> {
                    if (selectionEvents == 0) throw new IllegalStateException("Whole pedestal outline absent: " + mc.hitResult);
                    capture(mc, "selection"); REPORT.add(Map.of("tier", t, "outlineEvents", selectionEvents));
                    var hit = (BlockHitResult) mc.hitResult;
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel();
                        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.PAPER));
                        p.gameMode.useItemOn(p, w, p.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
                        var pedestal = (RitualPedestalBlockEntity) w.getBlockEntity(at.offset(layout().logicalSlotAt(0).cell()));
                        if (!pedestal.getHeld().is(Items.PAPER)) throw new IllegalStateException("Real pedestal click did not insert offering");
                        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    }, server); selectionEvents = 0; stage = 17;
                }
                case 17 -> {
                    if (selectionEvents == 0) throw new IllegalStateException("Full pedestal outline absent");
                    capture(mc, "selection-full"); REPORT.add(Map.of("tier", t, "fullOutlineEvents", selectionEvents));
                    var hit = (BlockHitResult) mc.hitResult;
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel();
                        p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
                        var pedestal = (RitualPedestalBlockEntity) w.getBlockEntity(at.offset(layout().logicalSlotAt(0).cell()));
                        if (!pedestal.getHeld().isEmpty()) throw new IllegalStateException("Real pedestal click did not return offering");
                        open(p, at);
                    }, server); stage = 4;
                }
                case 4 -> {
                    capture(mc, "terminal-idle");
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var core = (RitualCoreBlockEntity) p.serverLevel().getBlockEntity(at);
                        core.receive(core.getCapacity());
                    }, server); stage = 5;
                }
                case 5 -> { press(mc, "gui.gensokyou.ritual.start"); stage = 6; age = 0; }
                case 6 -> {
                    capture(mc, "terminal-active");
                    action = CompletableFuture.runAsync(() -> {
                         var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                         if (!core.isEnabled()) throw new IllegalStateException("Terminal start failed");
                         p.closeContainer(); overview(p, at, t, false);
                    }, server); mc.options.hideGui = true; stage = 7;
                }
                case 7 -> { sample(mc, "opening"); capture(mc, "opening"); stage = 8; age = 0; }
                case 8 -> {
                    var core = (RitualCoreBlockEntity) mc.level.getBlockEntity(at);
                    if (!ModelRitualAnimations.wujinzangPhase(core).equals("active")) { if (age > 150) throw new IllegalStateException("Opening did not settle"); return; }
                    sample(mc, "active"); capture(mc, "active");
                    for (var slot : layout().slots()) {
                        var pos = at.offset(slot.cell()).above();
                        if (!(mc.level.getBlockEntity(pos) instanceof CrystalBlockEntity crystal) || !crystal.hasOwner()
                                || !WujinzangCrystalAttachment.offset(mc.level, pos).equals(WujinzangCrystalAttachment.offset(slot)))
                            throw new IllegalStateException("Client crystal attachment absent " + slot.id());
                     }
                     action = CompletableFuture.runAsync(() -> open(server.getPlayerList().getPlayer(uuid), at), server);
                     mc.options.hideGui = false; stage = 18;
                }
                case 18 -> {
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid);
                        p.containerMenu.setCarried(new ItemStack(Items.DIAMOND, 37)); p.containerMenu.broadcastChanges();
                    }, server); stage = 19;
                }
                case 19 -> {
                    if (mc.player.containerMenu.getCarried().getCount() != 37) throw new IllegalStateException("Terminal cursor did not synchronize");
                    clickStorage(mc); stage = 20; age = 0;
                }
                case 20 -> {
                    capture(mc, "terminal-storage");
                    action = CompletableFuture.runAsync(() -> verifyStorage(server.getPlayerList().getPlayer(uuid), at, 37, 0), server);
                    stage = 21;
                }
                case 21 -> { clickStorage(mc); stage = 22; age = 0; }
                case 22 -> {
                    if (mc.player.containerMenu.getCarried().getCount() != 37) throw new IllegalStateException("Terminal withdrawal did not reach cursor");
                    action = CompletableFuture.runAsync(() -> verifyStorage(server.getPlayerList().getPlayer(uuid), at, 0, 37), server);
                    stage = 23;
                }
                case 23 -> { clickStorage(mc); stage = 24; age = 0; }
                case 24 -> {
                    action = CompletableFuture.runAsync(() -> verifyStorage(server.getPlayerList().getPlayer(uuid), at, 37, 0), server);
                    REPORT.add(Map.of("tier", t, "terminalDeposited", 37, "terminalWithdrawn", 37, "terminalRedeposited", 37)); stage = 9;
                }
                case 9 -> { press(mc, "gui.gensokyou.ritual.stop"); stage = 10; age = 0; }
                case 10 -> {
                    action = CompletableFuture.runAsync(() -> { var p = server.getPlayerList().getPlayer(uuid); p.closeContainer(); overview(p, at, t, false); }, server);
                    mc.options.hideGui = true; stage = 11;
                }
                case 11 -> { sample(mc, "closing"); capture(mc, "closing"); stage = 12; age = 0; }
                case 12 -> {
                    sample(mc, "idle"); capture(mc, "closed");
                    action = CompletableFuture.runAsync(() -> open(server.getPlayerList().getPlayer(uuid), at), server);
                    mc.options.hideGui = false; stage = 13;
                }
                case 13 -> { press(mc, "gui.gensokyou.migration.button"); stage = 14; age = 0; }
                case 14 -> {
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); p.closeContainer();
                        if (!w.getBlockState(at).isAir()) throw new IllegalStateException("GUI migration failed");
                        var record = MigrationLedger.get(w).records().stream().filter(r -> r.stage() == MigrationLedger.Stage.SEALED
                                && r.data().getLong("Source") == at.asLong()).reduce((a, b) -> b).orElseThrow();
                        p.setItemInHand(InteractionHand.MAIN_HAND, RitualMigration.voucher(record.token()));
                        p.gameMode.useItemOn(p, w, p.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                        if (!(w.getBlockEntity(at) instanceof RitualCoreBlockEntity restored)
                                || record.stage() != MigrationLedger.Stage.COMPLETED || restored.isEnabled()
                                || WujinzangStorage.aggregate(w, restored.activeMatch()).stream().mapToLong(WujinzangStorage.Agg::count).sum() != 37)
                            throw new IllegalStateException("Migration storage conservation failed");
                        overview(p, at, t, true);
                    }, server); mc.options.hideGui = true; stage = 15;
                }
                case 15 -> {
                    capture(mc, "restored-rear"); Gensokyou.LOGGER.info("[WUJINZANG-CLIENT] T{} four-clips/real-crystals/GUI-migration PASS", t);
                    if (++tier <= 5) { stage = 0; age = 0; }
                    else {
                        tier = 5; mc.options.hideGui = false;
                        var selected = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab"); selected.setAccessible(true); selected.set(null, ModCreativeTabs.RITUAL_CORES_TAB.get());
                        var creative = new CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), true); mc.setScreen(creative); creative.mouseScrolled(0, 0, 0, -99); stage = 16; age = 0;
                    }
                }
                default -> { capture(mc, "creative-cores"); finish(mc, true); }
            }
        } catch (Exception failure) { Gensokyou.LOGGER.error("[WUJINZANG-CLIENT] FAIL tier={} stage={}", tier, stage, failure); finish(mc, false); }
    }

    private static void verifyItems(Minecraft mc) {
        for (int t = 0; t <= 5; t++) {
            var l = WujinzangModelGameTests.layout(t); var model = mc.getItemRenderer().getModel(l.coreStack(), mc.level, null, 0);
            var gui = model.applyTransform(ItemDisplayContext.GUI, new PoseStack(), false);
            var faces = gui.getQuads(null, null, net.minecraft.util.RandomSource.create(0));
            if (faces.size() != 2 || faces.stream().anyMatch(q -> !q.getSprite().contents().name().toString()
                    .equals("gensokyou:item/model_ritual_thumbnails/" + l.id().getPath()))) throw new IllegalStateException("Missing thumbnail " + l.id());
            for (var context : ItemDisplayContext.values()) if (context != ItemDisplayContext.GUI && model.applyTransform(context,
                    new PoseStack(), false).getQuads(null, null, net.minecraft.util.RandomSource.create(0)).size() <= 2) throw new IllegalStateException("Missing 3D item");
            var token = new MigrationToken(UUID.randomUUID(), l.pattern(), t); var voucher = RitualMigration.voucher(token);
            if (!voucher.getHoverName().equals(l.coreStack().getHoverName()) || ModelRitualCoreItem.layout(voucher) != null
                    || !token.equals(voucher.get(ModDataComponents.RITUAL_MIGRATION.get())) || mc.getItemRenderer().getModel(voucher, mc.level, null, 0) != model)
                throw new IllegalStateException("Migration display/credential mismatch");
        }
    }
    private static void sample(Minecraft mc, String phase) {
        var core = (RitualCoreBlockEntity) mc.level.getBlockEntity(anchor());
        var animation = ModelRitualAnimations.runtime(layout(), core, mc.level.getGameTime());
        if (!ModelRitualAnimations.wujinzangPhase(core).equals(phase)) throw new IllegalStateException("Expected " + phase + ", got " + ModelRitualAnimations.wujinzangPhase(core));
        REPORT.add(Map.of("tier", tier, "clip", phase, "seconds", animation.seconds()));
    }
    private static void near(ServerPlayer p, BlockPos at) { p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY() + 1, at.getZ() + 2.5, 180, 15); }
    private static void overview(ServerPlayer p, BlockPos at, int t, boolean rear) {
        double distance = 13 + t * 5.5, height = 5 + t * 3;
        p.teleportTo(p.serverLevel(), at.getX() + (rear ? -.65 : .65) * distance, at.getY() + height,
                at.getZ() + (rear ? -distance : distance), rear ? -33 : 147, 16);
    }
    private static void aim(ServerPlayer p, BlockPos at) {
        var center = ModelRitualSelection.bounds(layout(), 0).getCenter();
        var target = center.add(at.getX(), at.getY(), at.getZ());
        // Higher floors have actual railings. Find a real unobstructed sightline
        // rather than assuming the low-tier radial camera works on every tier.
        for (double distance : new double[]{2.2, 1.4, .9}) for (int angle = 0; angle < 24; angle++) {
            double radians = angle * Math.PI / 12;
            var eye = target.add(Math.cos(radians) * distance, .9, Math.sin(radians) * distance);
            var hit = p.serverLevel().clip(new net.minecraft.world.level.ClipContext(eye, target,
                    net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
            var link = ModelRitualAssembly.link(p.serverLevel(), hit.getBlockPos());
            if (link == null || link.layout() != layout()) continue;
            var local = hit.getLocation().subtract(Vec3.atLowerCornerOf(hit.getBlockPos()));
            if (layout().cells().get(link.offset()).slotAt(local.x, local.y, local.z) != 0) continue;
            var delta = target.subtract(eye);
            p.teleportTo(p.serverLevel(), eye.x, eye.y - p.getEyeHeight(), eye.z,
                    (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90),
                    (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z))));
            return;
        }
        throw new IllegalStateException("No unobstructed pedestal sightline T" + tier);
    }
    private static void open(ServerPlayer p, BlockPos at) {
        near(p, at); p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
        if (!(p.containerMenu instanceof WujinzangTerminalMenu)) throw new IllegalStateException("Original storage terminal absent");
    }
    private static void press(Minecraft mc, String key) {
        if (!(mc.screen instanceof WujinzangTerminalScreen screen)) throw new IllegalStateException("Terminal screen absent");
        String label = Component.translatable(key).getString();
        screen.children().stream().filter(c -> c instanceof Button b && b.visible && b.active && b.getMessage().getString().equals(label)).map(c -> (Button) c).findFirst().orElseThrow().onPress();
    }
    private static void clickStorage(Minecraft mc) {
        if (!(mc.screen instanceof WujinzangTerminalScreen screen)) throw new IllegalStateException("Terminal screen absent");
        screen.mouseClicked((screen.width - WujinzangTerminalMenu.WIDTH) / 2 + WujinzangTerminalMenu.GRID_X + 8,
                (screen.height - WujinzangTerminalMenu.HEIGHT) / 2 + WujinzangTerminalMenu.GRID_Y + 8, 0);
    }
    private static void verifyStorage(ServerPlayer p, BlockPos at, int stored, int carried) {
        var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
        long count = WujinzangStorage.aggregate(w, core.activeMatch()).stream().mapToLong(WujinzangStorage.Agg::count).sum();
        if (count != stored || p.containerMenu.getCarried().getCount() != carried) throw new IllegalStateException("Terminal storage/cursor conservation failed");
    }
    private static void capture(Minecraft mc, String name) { Screenshot.grab(mc.gameDirectory, "wujinzang-t" + tier + "-" + name + ".png", mc.getMainRenderTarget(), r -> {}); }
    private static void finish(Minecraft mc, boolean success) {
        finished = true;
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("wujinzang-client-report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(REPORT), StandardCharsets.UTF_8);
            Files.writeString(mc.gameDirectory.toPath().resolve("wujinzang-client-pass.txt"), success ? "WUJINZANG_CLIENT PASS layouts=6 clips=4" : "WUJINZANG_CLIENT FAIL", StandardCharsets.UTF_8);
        } catch (Exception error) { Gensokyou.LOGGER.error("Cannot save vault acceptance", error); }
        Gensokyou.LOGGER.info("[WUJINZANG-CLIENT] {} layouts=6 clips=4", success ? "PASS" : "FAIL"); mc.stop();
    }
    private WujinzangModelPreview() {}
}
