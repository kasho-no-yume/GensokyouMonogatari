package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.client.renderer.ModelRitualSelection;
import com.bitsson.gensokyou.entity.AbstractTouhouBoss;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.*;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.bitsson.gensokyou.testkit.scenario.HyakkiYagyoModelGameTests;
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
import net.minecraft.world.level.ClipContext;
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

/** Disposable opt-in client acceptance: real summon packet, charge, arrival and GUI migration. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class HyakkiYagyoModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.hyakkiModelPreview");
    private static final List<Map<String, Object>> REPORT = new ArrayList<>();
    private static boolean launched, verified, finished;
    private static int tier = 1, stage, age, selectionEvents;
    private static CompletableFuture<Void> action;

    private static ModelRitualLayout layout(int tier) { return HyakkiYagyoModelGameTests.layout(tier); }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void highlight(RenderHighlightEvent.Block event) {
        if (!ENABLED || finished || stage < 3 || stage > 4) return;
        var mc = Minecraft.getInstance(); if (mc.level == null) return;
        var hit = event.getTarget(); var link = ModelRitualAssembly.link(mc.level, hit.getBlockPos());
        if (event.isCanceled() && link != null && link.layout() == layout(tier)
                && ModelRitualSelection.bounds(layout(tier), 0).equals(ModelRitualSelection.outline(
                        layout(tier), link.offset(), hit.getLocation().subtract(Vec3.atLowerCornerOf(hit.getBlockPos())))))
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
                mc.createWorldOpenFlows().createFreshLevel("hyakki-" + UUID.randomUUID(),
                        new LevelSettings("Hyakki model acceptance", GameType.CREATIVE, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1703, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            var server = mc.getSingleplayerServer();
            if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
            if (!verified) { verifyItems(mc); verified = true; }
            if (action != null) {
                if (!action.isDone()) return;
                action.join(); action = null; age = 0;
            }
            age++;
            int wait = stage == 8 || stage == 9 ? 1 : stage == 10 ? 70 : 35;
            if (age < wait && stage != 0) return;
            int t = tier; var at = new BlockPos((t - 1) * 64, 100, 0); var uuid = mc.player.getUUID();
            mc.getToasts().clear();
            switch (stage) {
                case 0 -> {
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var l = layout(t);
                        p.closeContainer(); p.getInventory().clearContent(); p.setGameMode(GameType.CREATIVE);
                        p.getAbilities().flying = true; p.onUpdateAbilities(); p.setNoGravity(true);
                        w.setDayTime(6000); w.setWeatherParameters(0, 6000, false, false);
                        for (var pos : l.targets(at).keySet()) w.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                        for (int x = -11; x <= 11; x++) for (int z = -11; z <= 11; z++)
                            w.setBlock(at.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2 | 16 | 32);
                        var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
                        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(w.enabledFeatures(), true, w.registryAccess()));
                        var stack = tab.getDisplayItems().stream().filter(s -> ModelRitualCoreItem.layout(s) == l).findFirst().orElseThrow().copy();
                        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        p.gameMode.useItemOn(p, w, stack, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        if (!(w.getBlockEntity(at) instanceof PackedRitualBlockEntity)) throw new IllegalStateException("Fresh preview absent");
                        overview(p, at, t, false);
                    }, server); mc.options.hideGui = true; stage = 1;
                }
                case 1 -> {
                    capture(mc, "preview");
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); near(p, at);
                        p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                        if (!(p.serverLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity)) throw new IllegalStateException("Unfold failed");
                        overview(p, at, t, false);
                    }, server); stage = 2;
                }
                case 2 -> {
                    capture(mc, "empty-idle");
                    action = CompletableFuture.runAsync(() -> aim(server.getPlayerList().getPlayer(uuid), at, t), server);
                    mc.options.hideGui = false; selectionEvents = 0; stage = 3;
                }
                case 3 -> {
                    selection(mc, "empty");
                    action = CompletableFuture.runAsync(() -> {
                        var w = server.getPlayerList().getPlayer(uuid).serverLevel();
                        HyakkiYagyoModelGameTests.offerings(w, (RitualCoreBlockEntity) w.getBlockEntity(at));
                    }, server); selectionEvents = 0; stage = 4;
                }
                case 4 -> {
                    selection(mc, "full");
                    action = CompletableFuture.runAsync(() -> overview(server.getPlayerList().getPlayer(uuid), at, t, false), server);
                    mc.options.hideGui = true; stage = 5;
                }
                case 5 -> {
                    capture(mc, "full-idle"); mc.options.hideGui = false;
                    action = CompletableFuture.runAsync(() -> open(server.getPlayerList().getPlayer(uuid), at), server); stage = 6;
                }
                case 6 -> { capture(mc, "ready-gui"); press(mc, "gui.gensokyou.ritual.hyakki.summon"); stage = 7; age = 0; }
                case 7 -> {
                    capture(mc, "charging-gui"); mc.options.hideGui = true;
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                        if (core.summonPhase() != SummonPhase.CHARGING || core.getStored() != 0 || core.getCapacity() != cost(t)
                                || core.pedestalPositions().stream().anyMatch(pos -> !((RitualPedestalBlockEntity) w.getBlockEntity(pos)).getHeld().isEmpty()))
                            throw new IllegalStateException("GUI summon did not consume the exact recipe without an admission fee");
                        var battery = new ItemStack(ModItems.SPIRIT_CORES.getLast().get()); SpiritCoreItem.receive(battery, cost(t) + 123);
                        core.setBatteryStack(battery); p.closeContainer(); overview(p, at, t, false);
                    }, server); stage = 8;
                }
                case 8 -> {
                    if (age == 30) capture(mc, "charging");
                    var core = (RitualCoreBlockEntity) mc.level.getBlockEntity(at);
                    if (core.renderState().movingMask() != SummonPhase.BURST.ordinal()) {
                        if (age > 600) throw new IllegalStateException("Socket charging did not reach burst");
                        return;
                    }
                    capture(mc, "burst"); REPORT.add(Map.of("tier", t, "phase", "burst", "socketCost", cost(t)));
                    stage = 9; age = 0;
                }
                case 9 -> {
                    var core = (RitualCoreBlockEntity) mc.level.getBlockEntity(at);
                    if (core.renderState().movingMask() != SummonPhase.PILLAR.ordinal()
                            || mc.level.getGameTime() - core.renderState().minY() < 26) {
                        if (age > 150) throw new IllegalStateException("Golden arrival pillar absent");
                        return;
                    }
                    capture(mc, "pillar"); stage = 10; age = 0;
                }
                case 10 -> {
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                        if (core.summonPhase() != SummonPhase.IDLE) throw new IllegalStateException("Performance did not settle");
                        var bosses = w.getEntitiesOfClass(AbstractTouhouBoss.class, new AABB(at).inflate(24));
                        if (bosses.size() != 1 || core.getStored() != 0 || SpiritCoreItem.getStored(core.batteryStack()) != 123)
                            throw new IllegalStateException("Boss or exact charge settlement mismatch: " + bosses.size());
                        bosses.forEach(AbstractTouhouBoss::discard); open(p, at);
                    }, server); mc.options.hideGui = false; stage = 11;
                }
                case 11 -> { capture(mc, "settled-gui"); press(mc, "gui.gensokyou.migration.button"); stage = 12; age = 0; }
                case 12 -> {
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); p.closeContainer();
                        if (!w.getBlockState(at).isAir()) throw new IllegalStateException("GUI migration did not remove model");
                        var record = MigrationLedger.get(w).records().stream().filter(r -> r.stage() == MigrationLedger.Stage.SEALED
                                && r.data().getLong("Source") == at.asLong()).reduce((a, b) -> b).orElseThrow();
                        p.setItemInHand(InteractionHand.MAIN_HAND, RitualMigration.voucher(record.token()));
                        p.gameMode.useItemOn(p, w, p.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                        if (!(w.getBlockEntity(at) instanceof RitualCoreBlockEntity core) || record.stage() != MigrationLedger.Stage.COMPLETED
                                || core.summonActive() || core.getStored() != 0 || !core.batteryStack().isEmpty())
                            throw new IllegalStateException("Migration replayed paid work or cloned inventory");
                        overview(p, at, t, false);
                    }, server); mc.options.hideGui = true; stage = 13;
                }
                case 13 -> {
                    capture(mc, "restored");
                    action = CompletableFuture.runAsync(() -> overview(server.getPlayerList().getPlayer(uuid), at, t, true), server); stage = 14;
                }
                case 14 -> {
                    capture(mc, "rear"); Gensokyou.LOGGER.info("[HYAKKI-CLIENT] T{} summon/socket/boss/GUI-migration PASS", t);
                    if (++tier <= 3) { stage = 0; age = 0; }
                    else {
                        tier = 3; mc.options.hideGui = false;
                        var selected = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab"); selected.setAccessible(true);
                        selected.set(null, ModCreativeTabs.RITUAL_CORES_TAB.get());
                        var creative = new CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), true);
                        mc.setScreen(creative); creative.mouseScrolled(0, 0, 0, -99); stage = 15; age = 0;
                    }
                }
                default -> { capture(mc, "creative-cores"); finish(mc, true); }
            }
        } catch (Exception error) { Gensokyou.LOGGER.error("[HYAKKI-CLIENT] FAIL tier={} stage={}", tier, stage, error); finish(mc, false); }
    }

    private static long cost(int tier) { return tier == 1 ? 100_000 : 1_000_000; }

    private static void verifyItems(Minecraft mc) {
        for (int tier = 1; tier <= 3; tier++) {
            var layout = layout(tier); var model = mc.getItemRenderer().getModel(layout.coreStack(), mc.level, null, 0);
            var gui = model.applyTransform(ItemDisplayContext.GUI, new PoseStack(), false);
            var faces = gui.getQuads(null, null, net.minecraft.util.RandomSource.create(0));
            if (faces.size() != 2 || faces.stream().anyMatch(q -> !q.getSprite().contents().name().toString()
                    .equals("gensokyou:item/model_ritual_thumbnails/" + layout.id().getPath()))) throw new IllegalStateException("Missing thumbnail " + layout.id());
            for (var context : ItemDisplayContext.values()) if (context != ItemDisplayContext.GUI && model.applyTransform(context,
                    new PoseStack(), false).getQuads(null, null, net.minecraft.util.RandomSource.create(0)).size() <= 2)
                throw new IllegalStateException("Missing 3D item " + layout.id() + " " + context);
            var token = new MigrationToken(UUID.randomUUID(), layout.pattern(), tier); var voucher = RitualMigration.voucher(token);
            if (!voucher.getHoverName().equals(layout.coreStack().getHoverName()) || ModelRitualCoreItem.layout(voucher) != null
                    || !Objects.equals(token, voucher.get(ModDataComponents.RITUAL_MIGRATION.get()))
                    || mc.getItemRenderer().getModel(voucher, mc.level, null, 0) != model)
                throw new IllegalStateException("Migrated display/credential mismatch " + layout.id());
            if (layout.coreStack().getHoverName().getString().startsWith("item.gensokyou.")) throw new IllegalStateException("Missing core name");
        }
    }

    private static void selection(Minecraft mc, String state) {
        if (selectionEvents == 0) throw new IllegalStateException("Whole pedestal highlight did not render: " + mc.hitResult);
        REPORT.add(Map.of("tier", tier, "pedestal", 0, "state", state, "selectionEvents", selectionEvents)); capture(mc, "selection-" + state);
    }
    private static void aim(ServerPlayer p, BlockPos at, int tier) {
        var center = ModelRitualSelection.bounds(layout(tier), 0).getCenter();
        var outward = new Vec3(center.x - .5, 0, center.z - .5).normalize();
        var target = center.add(at.getX(), at.getY(), at.getZ()); var eye = target.add(outward.scale(2.5)).add(0, .9, 0); var delta = target.subtract(eye);
        p.teleportTo(p.serverLevel(), eye.x, eye.y - p.getEyeHeight(), eye.z,
                (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90),
                (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z))));
    }
    private static void near(ServerPlayer p, BlockPos at) { p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY() + 1, at.getZ() + 2.5, 180, 10); }
    private static void overview(ServerPlayer p, BlockPos at, int tier, boolean rear) {
        double distance = new double[]{0, 10, 14, 18}[tier], height = new double[]{0, 6, 8, 10}[tier];
        p.teleportTo(p.serverLevel(), at.getX() + (rear ? -.58 : .58) * distance, at.getY() + height,
                at.getZ() + (rear ? -distance : distance), rear ? -30 : 150, 22);
    }
    private static void open(ServerPlayer p, BlockPos at) {
        near(p, at);
        var hit = p.serverLevel().clip(new ClipContext(p.getEyePosition(), Vec3.atLowerCornerOf(at).add(.5, .9, .5),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        if (!hit.getBlockPos().equals(at)) throw new IllegalStateException("Crystal is not reachable through its real hit shape: " + hit);
        p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
        if (!(p.containerMenu instanceof com.bitsson.gensokyou.menu.RitualCoreMenu)) throw new IllegalStateException("Original core menu absent");
    }
    private static void press(Minecraft mc, String key) {
        if (!(mc.screen instanceof RitualCoreScreen screen)) throw new IllegalStateException("Core screen absent");
        String label = Component.translatable(key).getString();
        screen.children().stream().filter(c -> c instanceof Button b && b.visible && b.active && b.getMessage().getString().equals(label))
                .map(c -> (Button) c).findFirst().orElseThrow().onPress();
    }
    private static void capture(Minecraft mc, String name) { Screenshot.grab(mc.gameDirectory, "hyakki-t" + tier + "-" + name + ".png", mc.getMainRenderTarget(), r -> {}); }
    private static void finish(Minecraft mc, boolean success) {
        finished = true;
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("hyakki-client-report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(REPORT), StandardCharsets.UTF_8);
            Files.writeString(mc.gameDirectory.toPath().resolve("hyakki-client-pass.txt"), success ? "HYAKKI_CLIENT PASS layouts=3" : "HYAKKI_CLIENT FAIL", StandardCharsets.UTF_8);
        } catch (Exception error) { Gensokyou.LOGGER.error("Cannot save Hyakki acceptance", error); }
        Gensokyou.LOGGER.info("[HYAKKI-CLIENT] {} layouts=3", success ? "PASS" : "FAIL"); mc.stop();
    }
    private HyakkiYagyoModelPreview() {}
}
