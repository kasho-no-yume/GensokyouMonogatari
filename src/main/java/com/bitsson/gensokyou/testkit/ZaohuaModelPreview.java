package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.ZaohuaCraftingService;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.bitsson.gensokyou.testkit.scenario.ZaohuaModelGameTests;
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

import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Opt-in six-tier acceptance in a disposable world, never a player save. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ZaohuaModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.zaohuaModelPreview");
    private static boolean launched, verified;
    private static int tier, stage, age;
    private static CompletableFuture<Void> action;

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || tier >= 6) return;
        var mc = Minecraft.getInstance();
        if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen) && mc.getOverlay() == null) {
            launched = true; mc.options.pauseOnLostFocus = false;
            mc.options.renderDistance().set(8); mc.options.simulationDistance().set(8); mc.options.fov().set(70); mc.options.guiScale().set(3);
            var rules = new GameRules(); rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null); rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("zaohua-models-" + UUID.randomUUID(),
                    new LevelSettings("Zaohua model acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(1701, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            return;
        }
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
        if (!verified) {
            verified = true; Set<List<String>> variants = new HashSet<>();
            for (int t = 0; t < 6; t++) {
                var layout = ZaohuaModelGameTests.layout(t);
                var quads = mc.getItemRenderer().getModel(layout.coreStack(), mc.level, null, 0)
                        .getQuads(null, null, net.minecraft.util.RandomSource.create(0)).stream()
                        .map(q -> q.getSprite().contents().name() + ":" + Arrays.toString(q.getVertices())).toList();
                if (quads.size() < 100 || !variants.add(quads)) throw new IllegalStateException("Missing or duplicate inventory model: " + layout.id());
                Gensokyou.LOGGER.info("[ZAOHUA-CLIENT] {} inventory/name PASS: {}", layout.id(), layout.coreStack().getHoverName().getString());
            }
        }
        if (action != null) {
            if (!action.isDone()) return;
            try { action.join(); }
            catch (RuntimeException exception) { Gensokyou.LOGGER.error("[ZAOHUA-CLIENT] FAIL T{} stage={}", tier, stage, exception); tier = 6; mc.stop(); return; }
            action = null; age = 0;
        }
        if (++age < 60 && stage != 0) return;
        int t = tier; var at = new BlockPos(t * 64, 100, 0); var uuid = mc.player.getUUID();
        if (stage == 0) {
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); var world = p.serverLevel(); var layout = ZaohuaModelGameTests.layout(t);
                p.closeContainer(); p.setGameMode(GameType.CREATIVE); p.getAbilities().flying = true; p.onUpdateAbilities(); p.setNoGravity(true);
                world.setDayTime(1000); world.setWeatherParameters(0, 6000, false, false);
                for (var pos : layout.targets(at).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                world.setBlockAndUpdate(at.below(), Blocks.SMOOTH_STONE.defaultBlockState());
                var tab = ModCreativeTabs.RITUAL_CORES_TAB.get(); tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
                var stack = tab.getDisplayItems().stream().filter(s -> com.bitsson.gensokyou.item.ModelRitualCoreItem.layout(s) == layout).findFirst().orElseThrow().copy();
                p.setItemInHand(InteractionHand.MAIN_HAND, stack);
                p.gameMode.useItemOn(p, world, stack, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                if (!(world.getBlockEntity(at) instanceof PackedRitualBlockEntity)) throw new IllegalStateException("Preview absent");
                overview(p, at, layout);
            }, server); stage = 1;
        } else if (stage == 1) {
            capture(mc, "preview"); mc.options.hideGui = true;
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); near(p, at);
                p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                if (!(p.serverLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity)) throw new IllegalStateException("Expansion failed");
                overview(p, at, ZaohuaModelGameTests.layout(t));
            }, server); stage = 2;
        } else if (stage == 2) {
            capture(mc, "empty-idle");
            action = CompletableFuture.runAsync(() -> {
                var w = server.getPlayerList().getPlayer(uuid).serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                Item[] tokens = {Items.DIAMOND, Items.AMETHYST_SHARD, ModItems.SPELLCARD_STAR.get(), ModItems.SPIRIT_IRON.get()};
                for (int i = 0; i < core.pedestalPositions().size(); i++) ((RitualPedestalBlockEntity) w.getBlockEntity(core.pedestalPositions().get(i))).setHeld(new ItemStack(tokens[i % tokens.length]));
            }, server); stage = 3;
        } else if (stage == 3) {
            capture(mc, "full-idle"); mc.options.hideGui = false;
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                for (var pos : core.pedestalPositions()) ((RitualPedestalBlockEntity) w.getBlockEntity(pos)).setHeld(ItemStack.EMPTY);
                ZaohuaModelGameTests.ingredients(w, core, ZaohuaModelGameTests.recipe(t)); near(p, at);
                p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                if (!(p.containerMenu instanceof RitualCoreMenu) || !p.containerMenu.clickMenuButton(p, RitualCoreMenu.BUTTON_ACTION_BASE + ZaohuaCraftingService.ACTION_CRAFT)) throw new IllegalStateException("Original GUI action failed");
            }, server); stage = 4;
        } else if (stage == 4) {
            if (!(mc.screen instanceof com.bitsson.gensokyou.client.screen.RitualCoreScreen)) { Gensokyou.LOGGER.error("[ZAOHUA-CLIENT] Original screen absent T{}", t); tier = 6; mc.stop(); return; }
            capture(mc, "paying-gui"); mc.options.hideGui = true;
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); var core = (RitualCoreBlockEntity) p.serverLevel().getBlockEntity(at);
                if (((CraftSession) core.behaviorState()).phase() != CraftPhase.PAYING) throw new IllegalStateException("Waiting payment phase absent");
                var battery = new ItemStack(ModItems.SPIRIT_CORES.getLast().get()); SpiritCoreItem.receive(battery, ZaohuaModelGameTests.recipe(t).spCost() + 77); core.setBatteryStack(battery);
                p.closeContainer(); overview(p, at, ZaohuaModelGameTests.layout(t));
            }, server); stage = 5;
        } else if (stage == 5) {
            capture(mc, "flight"); stage = 6; age = 0;
        } else if (stage == 6) {
            capture(mc, "settled");
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at); var recipe = ZaohuaModelGameTests.recipe(t);
                int outputs = w.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(16)).stream().filter(e -> e.getItem().is(recipe.result().item())).mapToInt(e -> e.getItem().getCount()).sum();
                if (((CraftSession) core.behaviorState()).phase() != CraftPhase.IDLE || outputs != recipe.result().count() || SpiritCoreItem.getStored(core.batteryStack()) != 77) throw new IllegalStateException("Actual recipe/debit/output mismatch");
                Gensokyou.LOGGER.info("[ZAOHUA-CLIENT] T{} original GUI/recipe/flight/debit PASS", t); near(p, at);
                p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                if (!p.containerMenu.clickMenuButton(p, RitualMigration.BUTTON_MIGRATE)) throw new IllegalStateException("GUI migration failed");
            }, server); stage = 7;
        } else if (stage == 7) {
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel();
                if (!w.getBlockState(at).isAir()) throw new IllegalStateException("Model not removed");
                var record = MigrationLedger.get(w).records().stream().filter(r -> r.stage() == MigrationLedger.Stage.SEALED && r.data().getLong("Source") == at.asLong()).reduce((a, b) -> b).orElseThrow();
                p.setItemInHand(InteractionHand.MAIN_HAND, RitualMigration.voucher(record.token()));
                p.gameMode.useItemOn(p, w, p.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                if (record.stage() != MigrationLedger.Stage.COMPLETED) throw new IllegalStateException("Migration replay failed");
                Gensokyou.LOGGER.info("[ZAOHUA-CLIENT] T{} GUI migration/replay PASS", t); overview(p, at, ZaohuaModelGameTests.layout(t));
            }, server); stage = 8;
        } else {
            capture(mc, "restored");
            if (++tier >= 6) { Gensokyou.LOGGER.info("[ZAOHUA-CLIENT] Six-tier acceptance PASS"); mc.stop(); }
            else { stage = 0; age = 0; }
        }
    }
    private static void near(ServerPlayer p, BlockPos at) { p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY() + 1, at.getZ() + 2, 180, 10); }
    private static void overview(ServerPlayer p, BlockPos at, ModelRitualLayout layout) {
        double height = layout.bounds().maxY, distance = Math.max(8, Math.max(height * 1.6, layout.bounds().getXsize() * 1.3));
        p.teleportTo(p.serverLevel(), at.getX() + .5 + distance * .58, at.getY() + height * .65 + 2, at.getZ() + .5 + distance, 150, 15);
    }
    private static void capture(Minecraft mc, String phase) { Screenshot.grab(mc.gameDirectory, "zaohua-t" + tier + "-" + phase + ".png", mc.getMainRenderTarget(), r -> {}); }
    private ZaohuaModelPreview() {}
}
