package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.behavior.SunakoScaling;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.testkit.scenario.SunakoModelGameTests;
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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Opt-in isolated client acceptance, including actual client brewing button packets. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class SunakoModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.sunakoModelPreview");
    private static boolean launched, verified, finished;
    private static int tier = 1, stage, age;
    private static long fullBatchBefore;
    private static CompletableFuture<Void> action;

    private static ModelRitualLayout layout(int tier) { return SunakoModelGameTests.layout(tier); }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || finished) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen) && mc.getOverlay() == null) {
                launched = true; mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(8); mc.options.simulationDistance().set(8);
                mc.options.fov().set(70); mc.options.guiScale().set(3);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("sunako-" + UUID.randomUUID(),
                        new LevelSettings("Sunako model acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1702, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            var server = mc.getSingleplayerServer();
            if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
            if (!verified) {
                for (int t = 1; t <= 3; t++) {
                    var l = layout(t); var model = mc.getItemRenderer().getModel(l.coreStack(), mc.level, null, 0);
                    var gui = model.applyTransform(ItemDisplayContext.GUI, new PoseStack(), false);
                    var faces = gui.getQuads(null, null, net.minecraft.util.RandomSource.create(0));
                    if (faces.size() != 2 || faces.stream().anyMatch(q -> !q.getSprite().contents().name().toString()
                            .equals("gensokyou:item/model_ritual_thumbnails/" + l.id().getPath()))) throw new IllegalStateException("Missing thumbnail " + l.id());
                    for (var context : ItemDisplayContext.values()) if (context != ItemDisplayContext.GUI
                            && model.applyTransform(context, new PoseStack(), false).getQuads(null, null, net.minecraft.util.RandomSource.create(0)).size() <= 2)
                        throw new IllegalStateException("Missing 3D item " + l.id() + " " + context);
                    var token = new MigrationToken(UUID.randomUUID(), l.pattern(), t);
                    var packed = RitualMigration.voucher(token);
                    if (!packed.getHoverName().equals(l.coreStack().getHoverName()) || ModelRitualCoreItem.layout(packed) != null
                            || !Objects.equals(token, packed.get(ModDataComponents.RITUAL_MIGRATION.get()))
                            || mc.getItemRenderer().getModel(packed, mc.level, null, 0) != model)
                        throw new IllegalStateException("Migration appearance/credential mismatch " + l.id());
                    if (l.coreStack().getHoverName().getString().startsWith("item.gensokyou.")) throw new IllegalStateException("Missing core name");
                }
                verified = true;
            }
            if (action != null) {
                if (!action.isDone()) return;
                action.join(); action = null; age = 0;
            }
            if (++age < 45 && stage != 0) return;
            int t = tier; var at = new BlockPos((t - 1) * 64, 100, 0); var uuid = mc.player.getUUID();
            mc.getToasts().clear();
            if (stage == 0) {
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var l = layout(t);
                    p.closeContainer(); p.getInventory().clearContent(); p.setGameMode(GameType.CREATIVE);
                    p.getAbilities().flying = true; p.onUpdateAbilities(); p.setNoGravity(true);
                    w.setDayTime(6000); w.setWeatherParameters(0, 6000, false, false);
                    for (var pos : l.targets(at).keySet()) w.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                    for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) w.setBlock(at.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2 | 16 | 32);
                    var tab = ModCreativeTabs.RITUAL_CORES_TAB.get(); tab.buildContents(new CreativeModeTab.ItemDisplayParameters(w.enabledFeatures(), true, w.registryAccess()));
                    var stack = tab.getDisplayItems().stream().filter(s -> ModelRitualCoreItem.layout(s) == l).findFirst().orElseThrow().copy();
                    p.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    p.gameMode.useItemOn(p, w, stack, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                    p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    if (!(w.getBlockEntity(at) instanceof PackedRitualBlockEntity)) throw new IllegalStateException("Fresh preview absent");
                    overview(p, at, t, false);
                }, server); mc.options.hideGui = true; stage = 1;
            } else if (stage == 1) {
                capture(mc, "preview");
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); near(p, at);
                    p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                    if (!(p.serverLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity)) throw new IllegalStateException("Unfold failed");
                    overview(p, at, t, false);
                }, server); stage = 2;
            } else if (stage == 2) {
                capture(mc, "empty-idle");
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                    for (var pos : core.pedestalPositions()) ((RitualPedestalBlockEntity) w.getBlockEntity(pos)).setHeld(new ItemStack(ModItems.SANZU_FLASK.get()));
                    core.receive(2 * SunakoScaling.unitCostOf(t) + SunakoScaling.unitCostOf(t) / 2); core.setExtraSlot(0, new ItemStack(Items.SUGAR));
                }, server); stage = 3;
            } else if (stage == 3) {
                capture(mc, "full-idle"); mc.options.hideGui = false;
                action = CompletableFuture.runAsync(() -> open(server.getPlayerList().getPlayer(uuid), at), server); stage = 4;
            } else if (stage == 4) {
                var screen = brewingScreen(mc); if (!screen.getMenu().getSlot(1).getItem().is(Items.SUGAR)) throw new IllegalStateException("Reagent did not sync");
                capture(mc, "ready-gui"); press(screen, "gui.gensokyou.ritual.sunako.start"); stage = 5; age = 0;
            } else if (stage == 5) {
                capture(mc, "partial-gui"); mc.options.hideGui = true;
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                    long bottles = core.pedestalPositions().stream().filter(pos -> ((RitualPedestalBlockEntity) w.getBlockEntity(pos)).getHeld().is(Items.POTION)).count();
                    if (bottles != 2 || !core.extraSlot(0).isEmpty() || core.getStored() != SunakoScaling.unitCostOf(t) / 2) throw new IllegalStateException("Partial batch mismatch");
                    p.closeContainer(); overview(p, at, t, false);
                }, server); stage = 6;
            } else if (stage == 6) {
                capture(mc, "partial-batch"); mc.options.hideGui = false;
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                    for (var pos : core.pedestalPositions()) ((RitualPedestalBlockEntity) w.getBlockEntity(pos)).setHeld(new ItemStack(ModItems.SANZU_FLASK.get()));
                    core.receive(Long.MAX_VALUE); fullBatchBefore = core.getStored(); core.setExtraSlot(0, new ItemStack(Items.SUGAR)); open(p, at);
                }, server); stage = 7;
            } else if (stage == 7) {
                press(brewingScreen(mc), "gui.gensokyou.ritual.sunako.start"); stage = 8; age = 0;
            } else if (stage == 8) {
                capture(mc, "settled-gui"); mc.options.hideGui = true;
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                    if (core.pedestalPositions().stream().anyMatch(pos -> !((RitualPedestalBlockEntity) w.getBlockEntity(pos)).getHeld().is(Items.POTION))
                            || !core.extraSlot(0).isEmpty() || core.getStored() != fullBatchBefore - layout(t).slots().size() * SunakoScaling.unitCostOf(t))
                        throw new IllegalStateException("Full batch mismatch");
                    core.extract(Long.MAX_VALUE); core.receive(77); p.closeContainer(); overview(p, at, t, false);
                    Gensokyou.LOGGER.info("[SUNAKO-CLIENT] T{} partial=2 full={} GUI packets/settlement PASS", t, layout(t).slots().size());
                }, server); stage = 9;
            } else if (stage == 9) {
                capture(mc, "settled"); mc.options.hideGui = false;
                action = CompletableFuture.runAsync(() -> open(server.getPlayerList().getPlayer(uuid), at), server); stage = 10;
            } else if (stage == 10) {
                press(brewingScreen(mc), "gui.gensokyou.migration.button"); stage = 11; age = 0;
            } else if (stage == 11) {
                mc.options.hideGui = true;
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); p.closeContainer();
                    if (!w.getBlockState(at).isAir()) throw new IllegalStateException("GUI migration did not remove model");
                    var record = MigrationLedger.get(w).records().stream().filter(r -> r.stage() == MigrationLedger.Stage.SEALED && r.data().getLong("Source") == at.asLong()).reduce((a, b) -> b).orElseThrow();
                    p.setItemInHand(InteractionHand.MAIN_HAND, RitualMigration.voucher(record.token()));
                    p.gameMode.useItemOn(p, w, p.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                    p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                    if (!(w.getBlockEntity(at) instanceof RitualCoreBlockEntity core) || record.stage() != MigrationLedger.Stage.COMPLETED
                            || core.getStored() != 77 || core.pedestalPositions().stream().anyMatch(pos -> !((RitualPedestalBlockEntity) w.getBlockEntity(pos)).getHeld().isEmpty()))
                        throw new IllegalStateException("Migration restore mismatch");
                    overview(p, at, t, false);
                }, server); stage = 12;
            } else if (stage == 12) {
                capture(mc, "restored"); action = CompletableFuture.runAsync(() -> overview(server.getPlayerList().getPlayer(uuid), at, t, true), server); stage = 13;
            } else if (stage == 13) {
                capture(mc, "rear");
                if (++tier <= 3) { stage = 0; age = 0; }
                else {
                    tier = 3; mc.options.hideGui = false;
                    var selected = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab"); selected.setAccessible(true); selected.set(null, ModCreativeTabs.RITUAL_CORES_TAB.get());
                    var creative = new CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), true);
                    mc.setScreen(creative); creative.mouseScrolled(0, 0, 0, -99); stage = 14; age = 0;
                }
            } else { capture(mc, "creative-cores"); finish(mc, true); }
        } catch (Exception error) { Gensokyou.LOGGER.error("[SUNAKO-CLIENT] FAIL tier={} stage={}", tier, stage, error); finish(mc, false); }
    }

    private static RitualCoreScreen brewingScreen(Minecraft mc) {
        if (!(mc.screen instanceof RitualCoreScreen screen) || screen.getMenu().extraSlotsShown() != 1) throw new IllegalStateException("Original brewing GUI/reagent slot absent");
        return screen;
    }
    private static void press(RitualCoreScreen screen, String key) {
        var label = Component.translatable(key).getString();
        var button = screen.children().stream().filter(c -> c instanceof Button b && b.visible && b.active && b.getMessage().getString().equals(label))
                .map(c -> (Button) c).findFirst().orElseThrow(() -> new IllegalStateException("Missing GUI action " + key));
        button.onPress();
    }
    private static void open(ServerPlayer p, BlockPos at) {
        near(p, at);
        p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
        if (!(p.containerMenu instanceof RitualCoreMenu)) throw new IllegalStateException("Core click did not open the original menu");
    }
    private static void near(ServerPlayer p, BlockPos at) { p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY() + 1, at.getZ() + 2.5, 180, 10); }
    private static void overview(ServerPlayer p, BlockPos at, int t, boolean rear) {
        double distance = new double[]{0, 7.5, 11.5, 16}[t], height = new double[]{0, 3.1, 4.8, 7.4}[t];
        p.teleportTo(p.serverLevel(), at.getX() + (rear ? -.58 : .58) * distance, at.getY() + height,
                at.getZ() + (rear ? -distance : distance), rear ? -30 : 150, 22);
    }
    private static void capture(Minecraft mc, String phase) { Screenshot.grab(mc.gameDirectory, "sunako-t" + tier + "-" + phase + ".png", mc.getMainRenderTarget(), r -> {}); }
    private static void finish(Minecraft mc, boolean success) {
        finished = true;
        try { Files.writeString(mc.gameDirectory.toPath().resolve("sunako-client-pass.txt"), success ? "SUNAKO_CLIENT PASS layouts=3" : "SUNAKO_CLIENT FAIL", StandardCharsets.UTF_8); }
        catch (Exception error) { Gensokyou.LOGGER.error("Cannot write Sunako acceptance marker", error); }
        Gensokyou.LOGGER.info("[SUNAKO-CLIENT] {} layouts=3", success ? "PASS" : "FAIL"); mc.stop();
    }
    private SunakoModelPreview() {}
}
