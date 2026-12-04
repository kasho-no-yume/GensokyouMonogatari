package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.behavior.KanayamahikoSmelting;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.bitsson.gensokyou.testkit.scenario.KanayamahikoModelGameTests;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.item.ItemEntity;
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

/** Opt-in isolated client acceptance; never opens or edits a player's existing save. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class KanayamahikoModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.kanayamahikoModelPreview");
    private static boolean launched, verified, finished;
    private static int tier, stage, age;
    private static CompletableFuture<Void> action;

    private static ModelRitualLayout layout(int tier) { return KanayamahikoModelGameTests.layout(tier); }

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
                mc.createWorldOpenFlows().createFreshLevel("kanayamahiko-" + UUID.randomUUID(),
                        new LevelSettings("Kanayamahiko model acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1701, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            var server = mc.getSingleplayerServer();
            if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
            if (!verified) {
                for (int t = 0; t <= 2; t++) {
                    var l = layout(t); var model = mc.getItemRenderer().getModel(l.coreStack(), mc.level, null, 0);
                    var gui = model.applyTransform(ItemDisplayContext.GUI, new PoseStack(), false);
                    var faces = gui.getQuads(null, null, net.minecraft.util.RandomSource.create(0));
                    if (faces.size() != 2 || faces.stream().anyMatch(q -> !q.getSprite().contents().name().toString()
                            .equals("gensokyou:item/model_ritual_thumbnails/" + l.id().getPath()))) throw new IllegalStateException("Missing two-sided thumbnail " + l.id());
                    for (var context : ItemDisplayContext.values()) if (context != ItemDisplayContext.GUI
                            && model.applyTransform(context, new PoseStack(), false).getQuads(null, null, net.minecraft.util.RandomSource.create(0)).size() <= 2)
                        throw new IllegalStateException("Missing 3D item " + l.id() + " " + context);
                    if (l.coreStack().getHoverName().getString().startsWith("item.gensokyou.")) throw new IllegalStateException("Missing core name");
                }
                verified = true;
            }
            if (action != null) {
                if (!action.isDone()) return;
                action.join(); action = null; age = 0;
            }
            ++age;
            int delay = stage == 4 || stage == 5 ? 8 : stage == 6 ? KanayamahikoSmelting.durationTicks(tier) + 30 : 45;
            if (stage != 0 && age < delay) return;
            int t = tier; var at = new BlockPos(t * 64, 100, 0); var uuid = mc.player.getUUID();
            mc.getToasts().clear();
            if (stage == 0) {
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var l = layout(t);
                    p.closeContainer(); p.getInventory().clearContent(); fly(p); w.setDayTime(6000); w.setWeatherParameters(0, 6000, false, false);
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
                    for (var pos : core.pedestalPositions()) ((RitualPedestalBlockEntity) w.getBlockEntity(pos)).setHeld(new ItemStack(Items.COBBLESTONE));
                }, server); stage = 3;
            } else if (stage == 3) {
                capture(mc, "full-idle");
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var core = (RitualCoreBlockEntity) p.serverLevel().getBlockEntity(at);
                    var battery = new ItemStack(ModItems.SPIRIT_CORES.get(4).get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE); core.setBatteryStack(battery); core.receive(Long.MAX_VALUE);
                    near(p, at); p.containerMenu = new RitualCoreMenu(1, p.getInventory(), at);
                    if (!p.containerMenu.clickMenuButton(p, RitualCoreMenu.BUTTON_START)) throw new IllegalStateException("Menu start failed");
                    p.closeContainer(); overview(p, at, t, false);
                }, server); stage = 4;
            } else if (stage == 4) {
                if (!(mc.level.getBlockEntity(at) instanceof RitualCoreBlockEntity shown)
                        || !shown.renderState().forgePedestalBurning(layout(t).slots().size() - 1))
                    throw new IllegalStateException("Last tray burning channel did not reach the client");
                capture(mc, "active"); mc.options.hideGui = false;
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var core = (RitualCoreBlockEntity) p.serverLevel().getBlockEntity(at);
                    if (core.kanayamahikoSession().jobs().size() != layout(t).slots().size()) throw new IllegalStateException("Real burning jobs absent");
                    near(p, at); p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                }, server); stage = 5;
            } else if (stage == 5) {
                if (!(mc.screen instanceof RitualCoreScreen)) throw new IllegalStateException("Original client GUI absent");
                capture(mc, "business-gui"); mc.options.hideGui = true;
                action = CompletableFuture.runAsync(() -> { var p = server.getPlayerList().getPlayer(uuid); p.closeContainer(); overview(p, at, t, false); }, server); stage = 6;
            } else if (stage == 6) {
                capture(mc, "settled");
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                    long output = w.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(10)).stream().map(ItemEntity::getItem).filter(s -> s.is(Items.STONE)).mapToLong(ItemStack::getCount).sum();
                    for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(Items.STONE)) output += p.getInventory().getItem(i).getCount();
                    if (output != layout(t).slots().size() || !core.kanayamahikoSession().jobs().isEmpty()) throw new IllegalStateException("Settlement mismatch " + output);
                    near(p, at); p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                    if (!p.containerMenu.clickMenuButton(p, RitualCoreMenu.BUTTON_STOP)) throw new IllegalStateException("Menu stop failed");
                    core.setBatteryStack(ItemStack.EMPTY); core.extract(Long.MAX_VALUE); core.receive(77);
                    if (!p.containerMenu.clickMenuButton(p, RitualMigration.BUTTON_MIGRATE)) throw new IllegalStateException("GUI migration failed");
                    p.closeContainer(); Gensokyou.LOGGER.info("[KANAYAMAHIKO-CLIENT] T{} outputs={} GUI/settlement PASS", t, output);
                }, server); stage = 7;
            } else if (stage == 7) {
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel();
                    if (!w.getBlockState(at).isAir()) throw new IllegalStateException("Old model remained");
                    var record = MigrationLedger.get(w).records().stream().filter(r -> r.stage() == MigrationLedger.Stage.SEALED && r.data().getLong("Source") == at.asLong()).reduce((a, b) -> b).orElseThrow();
                    p.setItemInHand(InteractionHand.MAIN_HAND, RitualMigration.voucher(record.token()));
                    p.gameMode.useItemOn(p, w, p.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                    p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                    if (!(w.getBlockEntity(at) instanceof RitualCoreBlockEntity core) || record.stage() != MigrationLedger.Stage.COMPLETED || core.getStored() != 77 || core.isEnabled()) throw new IllegalStateException("Migration restore mismatch");
                    overview(p, at, t, false);
                }, server); stage = 8;
            } else if (stage == 8) {
                capture(mc, "restored"); action = CompletableFuture.runAsync(() -> overview(server.getPlayerList().getPlayer(uuid), at, t, true), server); stage = 9;
            } else if (stage == 9) {
                capture(mc, "rear");
                if (++tier <= 2) { stage = 0; age = 0; }
                else {
                    tier = 2; mc.options.hideGui = false;
                    var selected = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab"); selected.setAccessible(true); selected.set(null, ModCreativeTabs.RITUAL_CORES_TAB.get());
                    var creative = new CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), true) {
                        @Override public void render(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                            super.render(graphics, -100, -100, partialTick);
                        }
                    };
                    mc.setScreen(creative);
                    if (!creative.mouseScrolled(0, 0, 0, -99)) throw new IllegalStateException("Cannot scroll to the forge cores");
                    stage = 10; age = 0;
                }
            } else { capture(mc, "creative-cores"); finish(mc, true); }
        } catch (Exception error) { Gensokyou.LOGGER.error("[KANAYAMAHIKO-CLIENT] FAIL tier={} stage={}", tier, stage, error); finish(mc, false); }
    }

    private static void fly(ServerPlayer p) { p.setGameMode(GameType.CREATIVE); p.getAbilities().flying = true; p.onUpdateAbilities(); p.setNoGravity(true); }
    private static void near(ServerPlayer p, BlockPos at) { p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY() + 1, at.getZ() + 2.5, 180, 10); }
    private static void overview(ServerPlayer p, BlockPos at, int t, boolean rear) {
        double distance = new double[]{6.8, 10.5, 15}[t], height = new double[]{2.7, 4.7, 7}[t];
        p.teleportTo(p.serverLevel(), at.getX() + (rear ? -.58 : .58) * distance, at.getY() + height,
                at.getZ() + (rear ? -distance : distance), rear ? -30 : 150, 22);
    }
    private static void capture(Minecraft mc, String phase) { Screenshot.grab(mc.gameDirectory, "kanayamahiko-t" + tier + "-" + phase + ".png", mc.getMainRenderTarget(), r -> {}); }
    private static void finish(Minecraft mc, boolean success) {
        finished = true;
        try { Files.writeString(mc.gameDirectory.toPath().resolve("kanayamahiko-client-pass.txt"), success ? "KANAYAMAHIKO_CLIENT PASS layouts=3" : "KANAYAMAHIKO_CLIENT FAIL", StandardCharsets.UTF_8); }
        catch (Exception error) { Gensokyou.LOGGER.error("Cannot write forge acceptance marker", error); }
        Gensokyou.LOGGER.info("[KANAYAMAHIKO-CLIENT] {} layouts=3", success ? "PASS" : "FAIL"); mc.stop();
    }
    private KanayamahikoModelPreview() {}
}
