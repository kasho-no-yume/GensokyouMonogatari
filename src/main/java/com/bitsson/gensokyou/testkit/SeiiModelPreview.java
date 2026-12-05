package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.config.GensokyouServerConfig;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.item.weapon.RuneAffix;
import com.bitsson.gensokyou.item.weapon.SeiiNumbers;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.SeiiSession;
import com.bitsson.gensokyou.ritual.behavior.SeiiService;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.testkit.scenario.SeiiModelGameTests;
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

/** Isolated client acceptance through actual wash/decision/migration packets. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class SeiiModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.seiiModelPreview");
    private static final int[] TIERS = {1, 3, 5};
    private static boolean launched, verified, finished;
    private static int index, stage, age;
    private static List<RuneAffix> accepted;
    private static CompletableFuture<Void> action;
    private static ModelRitualLayout layout(int tier) { return SeiiModelGameTests.layout(tier); }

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
                mc.createWorldOpenFlows().createFreshLevel("seii-" + UUID.randomUUID(),
                        new LevelSettings("Seii model acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1703, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            var server = mc.getSingleplayerServer();
            if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
            if (!verified) {
                for (int tier : TIERS) {
                    var l = layout(tier); var stack = l.coreStack();
                    if (stack.getHoverName().getString().equals(stack.getDescriptionId()))
                        throw new IllegalStateException("Missing core name translation " + stack.getDescriptionId());
                    var model = mc.getItemRenderer().getModel(stack, mc.level, null, 0);
                    var gui = model.applyTransform(ItemDisplayContext.GUI, new PoseStack(), false);
                    var faces = gui.getQuads(null, null, net.minecraft.util.RandomSource.create(0));
                    if (faces.size() != 2 || faces.stream().anyMatch(q -> !q.getSprite().contents().name().toString()
                            .equals("gensokyou:item/model_ritual_thumbnails/" + l.id().getPath()))) throw new IllegalStateException("Missing thumbnail " + l.id());
                    for (var context : ItemDisplayContext.values()) if (context != ItemDisplayContext.GUI
                            && model.applyTransform(context, new PoseStack(), false).getQuads(null, null, net.minecraft.util.RandomSource.create(0)).size() <= 2)
                        throw new IllegalStateException("Missing 3D item " + l.id());
                    var token = new MigrationToken(UUID.randomUUID(), l.pattern(), tier); var packed = RitualMigration.voucher(token);
                    if (!packed.getHoverName().equals(l.coreStack().getHoverName()) || ModelRitualCoreItem.layout(packed) != null
                            || !Objects.equals(token, packed.get(ModDataComponents.RITUAL_MIGRATION.get()))
                            || mc.getItemRenderer().getModel(packed, mc.level, null, 0) != model)
                        throw new IllegalStateException("Migration display/credential mismatch " + l.id());
                }
                verified = true;
            }
            if (action != null) { if (!action.isDone()) return; action.join(); action = null; age = 0; }
            int wait = stage == 5 ? 12 : stage == 10 ? Math.max(100, GensokyouServerConfig.SEII_PERFORM_TICKS.get() + 20) : 45;
            if (++age < wait && stage != 0) return;
            int tier = TIERS[index]; var at = new BlockPos(index * 64, 100, 0); var uuid = mc.player.getUUID();
            mc.getToasts().clear();
            if (stage == 0) {
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var l = layout(tier);
                    p.closeContainer(); p.getInventory().clearContent(); p.setGameMode(GameType.CREATIVE);
                    p.getAbilities().flying = true; p.onUpdateAbilities(); p.setNoGravity(true);
                    w.setDayTime(6000); w.setWeatherParameters(0, 6000, false, false);
                    for (var pos : l.targets(at).keySet()) w.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                    for (int x = -11; x <= 11; x++) for (int z = -11; z <= 11; z++) w.setBlock(at.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2 | 16 | 32);
                    var tab = ModCreativeTabs.RITUAL_CORES_TAB.get(); tab.buildContents(new CreativeModeTab.ItemDisplayParameters(w.enabledFeatures(), true, w.registryAccess()));
                    var stack = tab.getDisplayItems().stream().filter(s -> ModelRitualCoreItem.layout(s) == l).findFirst().orElseThrow().copy();
                    p.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    p.gameMode.useItemOn(p, w, stack, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                    p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    if (!(w.getBlockEntity(at) instanceof PackedRitualBlockEntity)) throw new IllegalStateException("Preview absent");
                    overview(p, at, tier, false);
                }, server); mc.options.hideGui = true; stage = 1;
            } else if (stage == 1) {
                capture(mc, "preview");
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); near(p, at);
                    p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                    if (!(p.serverLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity)) throw new IllegalStateException("Unfold failed");
                    overview(p, at, tier, false);
                }, server); stage = 2;
            } else if (stage == 2) {
                capture(mc, "empty-idle");
                action = CompletableFuture.runAsync(() -> {
                    var w = server.getPlayerList().getPlayer(uuid).serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                    SeiiModelGameTests.catalysts(w, core); core.setExtraSlot(0, new ItemStack(ModItems.AMP_CORE_T1.get())); core.receive(SeiiNumbers.spCost(1));
                }, server); stage = 3;
            } else if (stage == 3) {
                capture(mc, "full-idle"); mc.options.hideGui = false;
                action = CompletableFuture.runAsync(() -> open(server.getPlayerList().getPlayer(uuid), at), server); stage = 4;
            } else if (stage == 4) {
                if (!screen(mc).getMenu().getSlot(1).getItem().is(ModItems.AMP_CORE_T1.get())) throw new IllegalStateException("Target slot did not sync");
                capture(mc, "ready-gui"); press(screen(mc), "gui.gensokyou.ritual.seii.start"); stage = 5; age = 0;
            } else if (stage == 5) {
                capture(mc, "perform-gui"); mc.options.hideGui = true;
                action = CompletableFuture.runAsync(() -> { var p = server.getPlayerList().getPlayer(uuid); p.closeContainer(); overview(p, at, tier, false); }, server); stage = 6;
            } else if (stage == 6) {
                capture(mc, "perform-world"); mc.options.hideGui = false;
                action = CompletableFuture.runAsync(() -> open(server.getPlayerList().getPlayer(uuid), at), server); stage = 7;
            } else if (stage == 7) {
                capture(mc, "review-accept-gui"); clickDecision(screen(mc), SeiiService.ACTION_ACCEPT); stage = 8; age = 0;
            } else if (stage == 8) {
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                    if (((SeiiSession) core.behaviorState()).phase() != SeiiSession.Phase.IDLE || core.getStored() != 0
                            || core.extraSlot(0).getOrDefault(ModDataComponents.CORE_RULE_VERSION.get(), -1) != SeiiNumbers.RULE_VERSION)
                        throw new IllegalStateException("Accept/payment failed");
                    accepted = List.copyOf(core.extraSlot(0).get(ModDataComponents.RUNE_AFFIXES.get()));
                    if (accepted.size() != SeiiNumbers.affixCount(1)) throw new IllegalStateException("Affix count mismatch");
                    SeiiModelGameTests.catalysts(w, core); core.receive(SeiiNumbers.spCost(1));
                }, server); stage = 9;
            } else if (stage == 9) {
                press(screen(mc), "gui.gensokyou.ritual.seii.start"); stage = 10; age = 0;
            } else if (stage == 10) {
                capture(mc, "review-keep-gui"); clickDecision(screen(mc), SeiiService.ACTION_KEEP); stage = 11; age = 0;
            } else if (stage == 11) {
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var core = (RitualCoreBlockEntity) p.serverLevel().getBlockEntity(at);
                    if (core.getStored() != 0 || !accepted.equals(core.extraSlot(0).get(ModDataComponents.RUNE_AFFIXES.get()))
                            || ((SeiiSession) core.behaviorState()).phase() != SeiiSession.Phase.IDLE) throw new IllegalStateException("Keep/payment failed");
                    core.receive(77); p.closeContainer(); overview(p, at, tier, false);
                    Gensokyou.LOGGER.info("[SEII-CLIENT] T{} accept/keep packets, target and exact catalyst/payment settlement PASS", tier);
                }, server); mc.options.hideGui = true; stage = 12;
            } else if (stage == 12) {
                capture(mc, "settled"); mc.options.hideGui = false;
                action = CompletableFuture.runAsync(() -> open(server.getPlayerList().getPlayer(uuid), at), server); stage = 13;
            } else if (stage == 13) {
                press(screen(mc), "gui.gensokyou.migration.button"); stage = 14; age = 0;
            } else if (stage == 14) {
                mc.options.hideGui = true;
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); p.closeContainer();
                    if (!w.getBlockState(at).isAir()) throw new IllegalStateException("GUI packing failed");
                    var record = MigrationLedger.get(w).records().stream().filter(r -> r.stage() == MigrationLedger.Stage.SEALED && r.data().getLong("Source") == at.asLong()).reduce((a, b) -> b).orElseThrow();
                    p.setItemInHand(InteractionHand.MAIN_HAND, RitualMigration.voucher(record.token()));
                    p.gameMode.useItemOn(p, w, p.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                    p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                    if (!(w.getBlockEntity(at) instanceof RitualCoreBlockEntity core) || record.stage() != MigrationLedger.Stage.COMPLETED
                            || core.getStored() != 77 || !core.extraSlot(0).isEmpty() || core.pedestalPositions().stream()
                            .anyMatch(pos -> !((RitualPedestalBlockEntity) w.getBlockEntity(pos)).getHeld().isEmpty())) throw new IllegalStateException("Restore settlement mismatch");
                    overview(p, at, tier, false);
                }, server); stage = 15;
            } else if (stage == 15) {
                capture(mc, "restored"); action = CompletableFuture.runAsync(() -> overview(server.getPlayerList().getPlayer(uuid), at, tier, true), server); stage = 16;
            } else if (stage == 16) {
                capture(mc, "rear");
                if (++index < TIERS.length) { stage = 0; age = 0; }
                else {
                    index = TIERS.length - 1; mc.options.hideGui = false;
                    var selected = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab"); selected.setAccessible(true); selected.set(null, ModCreativeTabs.RITUAL_CORES_TAB.get());
                    var creative = new CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), true);
                    mc.setScreen(creative); creative.mouseScrolled(0, 0, 0, -99); stage = 17; age = 0;
                }
            } else { capture(mc, "creative-cores"); finish(mc, true); }
        } catch (Exception error) { Gensokyou.LOGGER.error("[SEII-CLIENT] FAIL tier={} stage={}", TIERS[index], stage, error); finish(mc, false); }
    }

    private static RitualCoreScreen screen(Minecraft mc) {
        if (!(mc.screen instanceof RitualCoreScreen screen) || screen.getMenu().extraSlotsShown() != 1) throw new IllegalStateException("Original wash GUI absent"); return screen;
    }
    private static void press(RitualCoreScreen screen, String key) {
        var label = Component.translatable(key).getString();
        screen.children().stream().filter(c -> c instanceof Button b && b.visible && b.active && b.getMessage().getString().equals(label))
                .map(c -> (Button) c).findFirst().orElseThrow(() -> new IllegalStateException("Missing GUI action " + key)).onPress();
    }
    @SuppressWarnings("unchecked")
    private static void clickDecision(RitualCoreScreen screen, int action) throws ReflectiveOperationException {
        var field = RitualCoreScreen.class.getDeclaredField("interactiveRowHits"); field.setAccessible(true);
        var hit = ((List<int[]>) field.get(screen)).stream().filter(row -> row[4] == action).findFirst()
                .orElseThrow(() -> new IllegalStateException("Review decision is not visible " + action));
        if (!screen.mouseClicked(hit[0] + hit[2] / 2.0, hit[1] + hit[3] / 2.0, 0)) throw new IllegalStateException("Review click was ignored");
    }
    private static void open(ServerPlayer p, BlockPos at) {
        near(p, at); p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
        if (!(p.containerMenu instanceof com.bitsson.gensokyou.menu.RitualCoreMenu)) throw new IllegalStateException("Core did not open original menu");
    }
    private static void near(ServerPlayer p, BlockPos at) { p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY() + 1, at.getZ() + 2.5, 180, 10); }
    private static void overview(ServerPlayer p, BlockPos at, int tier, boolean rear) {
        double distance = tier == 1 ? 8 : tier == 3 ? 13 : 18, height = tier == 1 ? 5 : tier == 3 ? 7 : 10;
        p.teleportTo(p.serverLevel(), at.getX() + (rear ? -.58 : .58) * distance, at.getY() + height,
                at.getZ() + (rear ? -distance : distance), rear ? -30 : 150, 22);
    }
    private static void capture(Minecraft mc, String phase) { Screenshot.grab(mc.gameDirectory, "seii-t" + TIERS[index] + "-" + phase + ".png", mc.getMainRenderTarget(), r -> {}); }
    private static void finish(Minecraft mc, boolean success) {
        finished = true;
        try { Files.writeString(mc.gameDirectory.toPath().resolve("seii-client-pass.txt"), success ? "SEII_CLIENT PASS layouts=3" : "SEII_CLIENT FAIL", StandardCharsets.UTF_8); }
        catch (Exception error) { Gensokyou.LOGGER.error("Cannot write Seii acceptance marker", error); }
        Gensokyou.LOGGER.info("[SEII-CLIENT] {} layouts=3", success ? "PASS" : "FAIL"); mc.stop();
    }
    private SeiiModelPreview() {}
}
