package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.behavior.HoujounoTeihouBehavior;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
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

/** Opt-in disposable-world acceptance: real core items, walking, GUI harvests and repacking. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class HoujounoModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.houjounoModelPreview");
    private static boolean launched, modelsVerified, finished;
    private static int tier, stage, age;
    private static CompletableFuture<Void> action;

    private static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:houjouno_teihou" + (tier == 0 ? "" : "_t" + tier));
    }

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
                mc.createWorldOpenFlows().createFreshLevel("houjouno-models-" + UUID.randomUUID(),
                        new LevelSettings("Houjouno model acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1701, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            var server = mc.getSingleplayerServer();
            if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
            if (!modelsVerified) {
                var variants = new HashSet<List<String>>();
                for (int t = 0; t <= 2; t++) {
                    var quads = mc.getItemRenderer().getModel(layout(t).coreStack(), mc.level, null, 0)
                            .getQuads(null, null, net.minecraft.util.RandomSource.create(0));
                    var signature = quads.stream().map(q -> q.getSprite().contents().name() + ":" + Arrays.toString(q.getVertices())).toList();
                    if (quads.size() < 100 || !variants.add(signature)
                            || quads.stream().anyMatch(q -> q.getSprite().contents().name().getPath().equals("missingno")))
                        throw new IllegalStateException("Missing/duplicate inventory model " + layout(t).id());
                    if (layout(t).coreStack().getHoverName().getString().startsWith("item.gensokyou."))
                        throw new IllegalStateException("Missing localized core name " + layout(t).id());
                    Gensokyou.LOGGER.info("[HOUJOUNO-CLIENT] {} inventory/model/name PASS", layout(t).id());
                }
                modelsVerified = true;
            }
            if (action != null) {
                if (!action.isDone()) return;
                action.join(); action = null; age = 0;
            }
            ++age;
            if (stage == 5 && age == 30) mc.getToasts().clear();
            if (stage == 3) {
                mc.options.keyUp.setDown(age < 35);
                if (age < 45) return;
            } else if (stage == 7) {
                if (age < 10) return;
            } else if (stage != 0 && age < 60) return;
            int t = tier; var at = new BlockPos(t * 64, 100, 0); var uuid = mc.player.getUUID();
            if (stage == 0) {
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var l = layout(t);
                    p.closeContainer(); p.getInventory().clearContent(); fly(p); w.setDayTime(6000); w.setWeatherParameters(0, 6000, false, false);
                    for (var pos : l.targets(at).keySet()) w.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                    for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++)
                        w.setBlock(at.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2 | 16 | 32);
                    var tab = ModCreativeTabs.RITUAL_CORES_TAB.get(); tab.buildContents(new CreativeModeTab.ItemDisplayParameters(w.enabledFeatures(), true, w.registryAccess()));
                    var stack = tab.getDisplayItems().stream().filter(s -> ModelRitualCoreItem.layout(s) == l).findFirst().orElseThrow().copy();
                    p.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    p.gameMode.useItemOn(p, w, stack, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                    p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    if (!(w.getBlockEntity(at) instanceof PackedRitualBlockEntity)) throw new IllegalStateException("Preview absent");
                    overview(p, at, t, false);
                }, server); mc.options.hideGui = true; stage = 1;
            } else if (stage == 1) {
                capture(mc, "preview");
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); near(p, at);
                    p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                    if (!(w.getBlockEntity(at) instanceof RitualCoreBlockEntity)) throw new IllegalStateException("Expansion failed");
                    overview(p, at, t, false);
                }, server); stage = 2;
            } else if (stage == 2) {
                capture(mc, "empty-idle");
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid);
                    p.getAbilities().flying = false; p.onUpdateAbilities(); p.setNoGravity(false);
                    p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY(), at.getZ() + new double[]{3.7, 4.9, 6.6}[t], 180, 5);
                }, server); stage = 3;
            } else if (stage == 3) {
                mc.options.keyUp.setDown(false);
                capture(mc, "walk-in");
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                    if (p.getZ() > at.getZ() + 3.4 || p.getY() < at.getY() + new double[]{.3, .7, .9}[t])
                        throw new IllegalStateException("Front ramp walking failed T" + t + " pos=" + p.position());
                    fly(p);
                    for (int i = 0; i < core.pedestalPositions().size(); i++)
                        ((RitualPedestalBlockEntity) w.getBlockEntity(core.pedestalPositions().get(i))).setHeld(new ItemStack(i % 2 == 0 ? Items.MELON_SEEDS : Items.PUMPKIN_SEEDS));
                    overview(p, at, t, false);
                    Gensokyou.LOGGER.info("[HOUJOUNO-CLIENT] T{} walking entrance PASS", t);
                }, server); stage = 4;
            } else if (stage == 4) {
                capture(mc, "full-idle"); mc.options.hideGui = false;
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                    var battery = new ItemStack(ModItems.SPIRIT_CORES.get(2).get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE); core.setBatteryStack(battery);
                    near(p, at);
                    p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                    if (!(p.containerMenu instanceof RitualCoreMenu) || !p.containerMenu.clickMenuButton(p, RitualCoreMenu.BUTTON_START))
                        throw new IllegalStateException("Original GUI start failed");
                }, server); stage = 5;
            } else if (stage == 5) {
                if (!(mc.screen instanceof RitualCoreScreen)) throw new IllegalStateException("Original client screen absent");
                mc.getToasts().clear(); capture(mc, "business-gui");
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                    long count = w.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(8)).stream().map(ItemEntity::getItem)
                            .filter(s -> s.is(Items.MELON) || s.is(Items.PUMPKIN)).mapToLong(ItemStack::getCount).sum();
                    // Opening the real menu places the player beside the drop
                    // disk. Count produce they naturally picked up as well.
                    for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                        var stack = p.getInventory().getItem(i);
                        if (stack.is(Items.MELON) || stack.is(Items.PUMPKIN)) count += stack.getCount();
                    }
                    if (count != HoujounoTeihouBehavior.totalSamples(t, core.pedestalPositions().size()) || core.actionCooldown() <= 0)
                        throw new IllegalStateException("Actual harvest output/cooldown mismatch " + count);
                    for (int i = 0; i < core.pedestalPositions().size(); i++) {
                        var seed = ((RitualPedestalBlockEntity) w.getBlockEntity(core.pedestalPositions().get(i))).getHeld();
                        if (seed.getCount() != 1 || !seed.is(i % 2 == 0 ? Items.MELON_SEEDS : Items.PUMPKIN_SEEDS))
                            throw new IllegalStateException("Mother seed consumed at " + i);
                    }
                    core.setBatteryStack(ItemStack.EMPTY); p.closeContainer(); overview(p, at, t, false);
                    Gensokyou.LOGGER.info("[HOUJOUNO-CLIENT] T{} GUI/harvest/mother-seeds PASS outputs={}", t, count);
                }, server); mc.options.hideGui = true; stage = 6;
            } else if (stage == 6) {
                capture(mc, "harvested");
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var core = (RitualCoreBlockEntity) p.serverLevel().getBlockEntity(at);
                    core.receive(Long.MAX_VALUE); core.setActionCooldown(0);
                }, server); stage = 7;
            } else if (stage == 7) {
                capture(mc, "harvest-burst");
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                    near(p, at); p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                    if (!(p.containerMenu instanceof RitualCoreMenu) || !p.containerMenu.clickMenuButton(p, RitualCoreMenu.BUTTON_STOP)) throw new IllegalStateException("GUI stop failed");
                    core.extract(Long.MAX_VALUE); core.receive(77);
                    if (!p.containerMenu.clickMenuButton(p, RitualMigration.BUTTON_MIGRATE)) throw new IllegalStateException("GUI migration failed");
                    p.closeContainer();
                }, server); stage = 8;
            } else if (stage == 8) {
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel();
                    if (!w.getBlockState(at).isAir()) throw new IllegalStateException("Old model not removed");
                    var record = MigrationLedger.get(w).records().stream().filter(r -> r.stage() == MigrationLedger.Stage.SEALED && r.data().getLong("Source") == at.asLong()).reduce((a, b) -> b).orElseThrow();
                    p.setItemInHand(InteractionHand.MAIN_HAND, RitualMigration.voucher(record.token()));
                    p.gameMode.useItemOn(p, w, p.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false)); p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                    if (!(w.getBlockEntity(at) instanceof RitualCoreBlockEntity core) || record.stage() != MigrationLedger.Stage.COMPLETED || core.getStored() != 77 || core.isEnabled())
                        throw new IllegalStateException("Voucher replay/buffer mismatch");
                    overview(p, at, t, false);
                    Gensokyou.LOGGER.info("[HOUJOUNO-CLIENT] T{} GUI migration/replay PASS", t);
                }, server); stage = 9;
            } else if (stage == 9) {
                capture(mc, "restored");
                action = CompletableFuture.runAsync(() -> overview(server.getPlayerList().getPlayer(uuid), at, t, true), server); stage = 10;
            } else if (stage == 10) {
                capture(mc, "rear");
                if (t == 2) {
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid);
                        p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY() + .9, at.getZ() + .5, 180, -90);
                    }, server); stage = 11;
                } else { stage = 13; age = 0; }
            } else if (stage == 11) {
                capture(mc, "halo-below");
                action = CompletableFuture.runAsync(() -> {
                    var p = server.getPlayerList().getPlayer(uuid);
                    p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY() + 5.3, at.getZ() + .5, 180, 90);
                }, server); stage = 12;
            } else if (stage == 12) {
                capture(mc, "halo-above"); stage = 13; age = 0;
            } else if (++tier > 2) {
                finish(mc, true);
            } else { stage = 0; age = 0; }
        } catch (Exception error) {
            Gensokyou.LOGGER.error("[HOUJOUNO-CLIENT] FAIL tier={} stage={}", tier, stage, error);
            finish(mc, false);
        }
    }

    private static void fly(ServerPlayer p) {
        p.setGameMode(GameType.CREATIVE); p.getAbilities().flying = true; p.onUpdateAbilities(); p.setNoGravity(true);
    }
    private static void near(ServerPlayer p, BlockPos at) {
        p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY() + 1, at.getZ() + 2.5, 180, 10);
    }
    private static void overview(ServerPlayer p, BlockPos at, int tier, boolean rear) {
        // Render bounds include a 48m work pillar; frame the actual model here.
        double height = new double[]{3.1, 5.7, 8.6}[tier], distance = new double[]{6.5, 10, 14}[tier];
        p.teleportTo(p.serverLevel(), at.getX() + (rear ? -.58 : .58) * distance,
                at.getY() + height * .7 + 1, at.getZ() + (rear ? -distance : distance), rear ? -30 : 150, new float[]{25, 22, 20}[tier]);
    }
    private static void capture(Minecraft mc, String phase) {
        Screenshot.grab(mc.gameDirectory, "houjouno-t" + tier + "-" + phase + ".png", mc.getMainRenderTarget(), r -> {});
    }
    private static void finish(Minecraft mc, boolean success) {
        finished = true; mc.options.keyUp.setDown(false);
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("houjouno-client-pass.txt"),
                    success ? "HOUJOUNO_CLIENT PASS layouts=3" : "HOUJOUNO_CLIENT FAIL", StandardCharsets.UTF_8);
        } catch (Exception error) { Gensokyou.LOGGER.error("Cannot write Houjouno acceptance marker", error); }
        Gensokyou.LOGGER.info("[HOUJOUNO-CLIENT] {} layouts=3", success ? "PASS" : "FAIL"); mc.stop();
    }
    private HoujounoModelPreview() {}
}
