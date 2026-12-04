package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.behavior.OmoikaneScaling;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.testkit.scenario.ShikenModelGameTests;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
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

/** Disposable client world: real forging button packets, model items and GUI migration. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ShikenModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.shikenModelPreview");
    private static boolean launched, verified, finished;
    private static int tier = 1, stage, age;
    private static CompletableFuture<Void> action;

    private static ModelRitualLayout layout(int tier) { return ShikenModelGameTests.layout(tier); }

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
                mc.createWorldOpenFlows().createFreshLevel("shiken-" + UUID.randomUUID(),
                        new LevelSettings("Shiken model acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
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
                    var token = new MigrationToken(UUID.randomUUID(), l.pattern(), t); var packed = RitualMigration.voucher(token);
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
                    for (var pos : core.pedestalPositions()) ((RitualPedestalBlockEntity) w.getBlockEntity(pos)).setHeld(ShikenModelGameTests.enchanted(w, Enchantments.SHARPNESS, 1));
                    core.receive(OmoikaneScaling.unitCostOf(t)); core.setExtraSlot(0, new ItemStack(Items.DIAMOND_SWORD));
                }, server); stage = 3;
            } else if (stage == 3) {
                capture(mc, "full-idle"); mc.options.hideGui = false;
                action = CompletableFuture.runAsync(() -> open(server.getPlayerList().getPlayer(uuid), at), server); stage = 4;
            } else if (stage == 4) {
                var screen = forgingScreen(mc); if (!screen.getMenu().getSlot(1).getItem().is(Items.DIAMOND_SWORD)) throw new IllegalStateException("Equipment did not sync");
                capture(mc, "gear-ready-gui"); press(screen, "gui.gensokyou.ritual.omoikane.start"); stage = 5; age = 0;
            } else if (stage == 5) {
                capture(mc, "gear-forged-gui");
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                    var sharpness = w.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS);
                    if (core.extraSlot(0).get(DataComponents.ENCHANTMENTS).getLevel(sharpness) != (t == 3 ? 6 : 2) || core.getStored() != 0
                            || core.pedestalPositions().stream().anyMatch(pos -> ((RitualPedestalBlockEntity) w.getBlockEntity(pos)).getHeld().isEmpty() != (t == 1)))
                        throw new IllegalStateException("Equipment settlement mismatch");
                    for (var pos : core.pedestalPositions()) ((RitualPedestalBlockEntity) w.getBlockEntity(pos)).setHeld(new ItemStack(Items.LAPIS_BLOCK));
                    core.setExtraSlot(0, new ItemStack(Items.BOOK)); core.receive(OmoikaneScaling.batchCost(4, t));
                }, server); stage = 6;
            } else if (stage == 6) {
                capture(mc, "book-ready-gui"); press(forgingScreen(mc), "gui.gensokyou.ritual.omoikane.start"); stage = 7; age = 0;
            } else if (stage == 7) {
                capture(mc, "book-forged-gui"); mc.options.hideGui = true;
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                    if (!core.extraSlot(0).is(Items.ENCHANTED_BOOK) || core.extraSlot(0).get(DataComponents.STORED_ENCHANTMENTS).size() != 4
                            || core.getStored() != 0 || core.pedestalPositions().stream().anyMatch(pos -> !((RitualPedestalBlockEntity) w.getBlockEntity(pos)).getHeld().isEmpty()))
                        throw new IllegalStateException("Random-book settlement mismatch");
                    core.receive(77); p.closeContainer(); overview(p, at, t, false);
                    Gensokyou.LOGGER.info("[SHIKEN-CLIENT] T{} gear/book GUI packets and exact settlement PASS", t);
                }, server); stage = 8;
            } else if (stage == 8) {
                capture(mc, "settled"); mc.options.hideGui = false;
                action = CompletableFuture.runAsync(() -> open(server.getPlayerList().getPlayer(uuid), at), server); stage = 9;
            } else if (stage == 9) {
                press(forgingScreen(mc), "gui.gensokyou.migration.button"); stage = 10; age = 0;
            } else if (stage == 10) {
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
                            || core.getStored() != 77 || !core.extraSlot(0).isEmpty()
                            || core.pedestalPositions().stream().anyMatch(pos -> !((RitualPedestalBlockEntity) w.getBlockEntity(pos)).getHeld().isEmpty()))
                        throw new IllegalStateException("Migration restore mismatch");
                    overview(p, at, t, false);
                }, server); stage = 11;
            } else if (stage == 11) {
                capture(mc, "restored"); action = CompletableFuture.runAsync(() -> overview(server.getPlayerList().getPlayer(uuid), at, t, true), server); stage = 12;
            } else if (stage == 12) {
                capture(mc, "rear");
                if (++tier <= 3) { stage = 0; age = 0; }
                else {
                    tier = 3; mc.options.hideGui = false;
                    var selected = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab"); selected.setAccessible(true); selected.set(null, ModCreativeTabs.RITUAL_CORES_TAB.get());
                    var creative = new CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), true);
                    mc.setScreen(creative); creative.mouseScrolled(0, 0, 0, -99); stage = 13; age = 0;
                }
            } else { capture(mc, "creative-cores"); finish(mc, true); }
        } catch (Exception error) { Gensokyou.LOGGER.error("[SHIKEN-CLIENT] FAIL tier={} stage={}", tier, stage, error); finish(mc, false); }
    }

    private static RitualCoreScreen forgingScreen(Minecraft mc) {
        if (!(mc.screen instanceof RitualCoreScreen screen) || screen.getMenu().extraSlotsShown() != 1) throw new IllegalStateException("Original forging GUI/soul-seal slot absent");
        return screen;
    }
    private static void press(RitualCoreScreen screen, String key) {
        var label = Component.translatable(key).getString();
        if (label.equals(key)) throw new IllegalStateException("Missing GUI translation " + key);
        var button = screen.children().stream().filter(c -> c instanceof Button b && b.visible && b.active && b.getMessage().getString().equals(label))
                .map(c -> (Button) c).findFirst().orElseThrow(() -> new IllegalStateException("Missing GUI action " + key));
        button.onPress();
    }
    private static void open(ServerPlayer p, BlockPos at) {
        near(p, at);
        p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
        if (!(p.containerMenu instanceof com.bitsson.gensokyou.menu.RitualCoreMenu)) throw new IllegalStateException("Core click did not open original menu");
    }
    private static void near(ServerPlayer p, BlockPos at) { p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY() + 1, at.getZ() + 2.5, 180, 10); }
    private static void overview(ServerPlayer p, BlockPos at, int t, boolean rear) {
        double distance = new double[]{0, 7.5, 12, 16.5}[t], height = new double[]{0, 3.8, 6, 8.5}[t];
        p.teleportTo(p.serverLevel(), at.getX() + (rear ? -.58 : .58) * distance, at.getY() + height,
                at.getZ() + (rear ? -distance : distance), rear ? -30 : 150, 22);
    }
    private static void capture(Minecraft mc, String phase) { Screenshot.grab(mc.gameDirectory, "shiken-t" + tier + "-" + phase + ".png", mc.getMainRenderTarget(), r -> {}); }
    private static void finish(Minecraft mc, boolean success) {
        finished = true;
        try { Files.writeString(mc.gameDirectory.toPath().resolve("shiken-client-pass.txt"), success ? "SHIKEN_CLIENT PASS layouts=3" : "SHIKEN_CLIENT FAIL", StandardCharsets.UTF_8); }
        catch (Exception error) { Gensokyou.LOGGER.error("Cannot write Shiken acceptance marker", error); }
        Gensokyou.LOGGER.info("[SHIKEN-CLIENT] {} layouts=3", success ? "PASS" : "FAIL"); mc.stop();
    }
    private ShikenModelPreview() {}
}
