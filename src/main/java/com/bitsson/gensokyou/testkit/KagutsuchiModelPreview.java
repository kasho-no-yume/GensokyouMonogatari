package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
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

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Explicitly opt-in, disposable save: real item, original GUI, fuel/socket and migration screenshots. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class KagutsuchiModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.kagutsuchiModelPreview");
    private static boolean launched;
    private static boolean coreModelsVerified;
    private static int tier, stage, age;
    private static CompletableFuture<Void> action;
    private static BlockPos anchor() { return new BlockPos(tier * 48, 100, 0); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || tier > 3) return;
        var mc = Minecraft.getInstance();
        if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen) && mc.getOverlay() == null) {
            launched = true; mc.options.pauseOnLostFocus = false;
            mc.options.renderDistance().set(8); mc.options.simulationDistance().set(8);
            mc.options.fov().set(70); mc.options.guiScale().set(3);
            var rules = new GameRules(); rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null); rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("flame-" + UUID.randomUUID(),
                    new LevelSettings("Kagutsuchi model acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL,
                            true, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(1701, false, false),
                    registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            return;
        }
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
        if (!coreModelsVerified) {
            coreModelsVerified = true;
            var rendered = new java.util.HashSet<java.util.List<String>>();
            for (var layout : ModelRitualLayout.all()) {
                var actual = mc.getItemRenderer().getModel(layout.coreStack(), mc.level, null, 0);
                var geometry = modelGeometry(actual);
                if (geometry.isEmpty()) throw new IllegalStateException("Missing shared core inventory model: " + layout.id());
                // New families have no historical per-tier item; never compare their model to air.
                if (net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(layout.id())) {
                    var legacy = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(layout.id()));
                    var expectedGeometry = modelGeometry(mc.getItemRenderer().getModel(legacy, mc.level, null, 0));
                    if (!geometry.equals(expectedGeometry))
                        throw new IllegalStateException("Shared core inventory model disagrees: " + layout.id()
                                + " actual=" + geometry.size() + "/" + geometry.hashCode()
                                + " expected=" + expectedGeometry.size() + "/" + expectedGeometry.hashCode());
                }
                rendered.add(geometry);
                Gensokyou.LOGGER.info("[KAGUTSUCHI-CLIENT] shared core item model/name PASS: {} {}", layout.id(), layout.coreStack().getHoverName().getString());
            }
            if (rendered.size() != ModelRitualLayout.all().size()) throw new IllegalStateException("Shared core variants collapsed into the same model");
        }
        if (action != null) {
            if (!action.isDone()) return;
            try { action.join(); }
            catch (RuntimeException failure) { Gensokyou.LOGGER.error("[KAGUTSUCHI-CLIENT] failed tier={} stage={}", tier, stage, failure); tier = 4; mc.stop(); return; }
            action = null; age = 0;
        }
        if (++age < 60 && stage != 0) return;
        BlockPos at = anchor(); int t = tier; var uuid = mc.player.getUUID();
        if (stage == 0) {
            action = CompletableFuture.runAsync(() -> {
                var player = server.getPlayerList().getPlayer(uuid); var world = player.serverLevel(); var layout = ModelRitualLayout.kagutsuchi(t);
                player.closeContainer(); player.setGameMode(GameType.CREATIVE); player.getAbilities().flying = true; player.onUpdateAbilities(); player.setNoGravity(true);
                world.setDayTime(1000); world.setWeatherParameters(0, 6000, false, false);
                for (BlockPos pos : layout.targets(at).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                world.setBlockAndUpdate(at.below(), Blocks.SMOOTH_STONE.defaultBlockState());
                var tab = ModCreativeTabs.RITUAL_CORES_TAB.get(); tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
                ItemStack core = tab.getDisplayItems().stream().filter(s -> com.bitsson.gensokyou.item.ModelRitualCoreItem.layout(s) == layout).findFirst().orElseThrow().copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, core);
                player.gameMode.useItemOn(player, world, core, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); overview(player, at, layout);
                if (!(world.getBlockEntity(at) instanceof PackedRitualBlockEntity)) throw new IllegalStateException("Creative core did not place preview");
            }, server);
            stage = 1;
        } else if (stage == 1) {
            capture(mc, "preview");
            action = CompletableFuture.runAsync(() -> {
                var player = server.getPlayerList().getPlayer(uuid); var world = player.serverLevel();
                player.teleportTo(world, at.getX() + .5, at.getY() + 1, at.getZ() + 3, 180, 10);
                player.gameMode.useItemOn(player, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                if (!(world.getBlockEntity(at) instanceof RitualCoreBlockEntity core) || core.activeMatch() == null) throw new IllegalStateException("Model did not form");
                Item[] items = {Items.DIAMOND, Items.EMERALD, Items.AMETHYST_SHARD, Items.IRON_INGOT};
                for (int i = 0; i < 4; i++) ((RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().get(i))).setHeld(new ItemStack(items[i]));
                overview(player, at, ModelRitualLayout.kagutsuchi(t));
            }, server);
            mc.options.hideGui = true; stage = 2;
        } else if (stage == 2) {
            capture(mc, "idle"); mc.options.hideGui = false;
            action = CompletableFuture.runAsync(() -> {
                var player = server.getPlayerList().getPlayer(uuid); var world = player.serverLevel();
                player.teleportTo(world, at.getX() + .5, at.getY() + 1, at.getZ() + 4, 180, 10);
                player.gameMode.useItemOn(player, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.SOUTH, at, false));
                if (!(player.containerMenu instanceof RitualCoreMenu)) throw new IllegalStateException("Original menu did not open");
                var core = (RitualCoreBlockEntity) world.getBlockEntity(at);
                ((RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().getFirst())).setHeld(new ItemStack(Items.COAL));
                core.setBatteryStack(new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()));
                if (!player.containerMenu.clickMenuButton(player, RitualCoreMenu.BUTTON_START)) throw new IllegalStateException("Original GUI failed to start");
            }, server);
            stage = 3;
        } else if (stage == 3) {
            if (!(mc.screen instanceof com.bitsson.gensokyou.client.screen.RitualCoreScreen)) { Gensokyou.LOGGER.error("[KAGUTSUCHI-CLIENT] original screen absent T{}", tier); tier = 4; mc.stop(); return; }
            capture(mc, "burning-gui");
            action = CompletableFuture.runAsync(() -> {
                var player = server.getPlayerList().getPlayer(uuid); var world = player.serverLevel(); var core = (RitualCoreBlockEntity) world.getBlockEntity(at);
                if (!core.isBurning() || SpiritCoreItem.getStored(core.batteryStack()) <= 0 || !((RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().getFirst())).getHeld().isEmpty())
                    throw new IllegalStateException("Actual fuel/socket business did not run");
                Gensokyou.LOGGER.info("[KAGUTSUCHI-CLIENT] T{} original GUI fuel/socket PASS: battery={} cache={}", t, SpiritCoreItem.getStored(core.batteryStack()), core.getStored());
                player.closeContainer(); overview(player, at, ModelRitualLayout.kagutsuchi(t));
            }, server);
            mc.options.hideGui = true; stage = 4;
        } else if (stage == 4) {
            capture(mc, "burning"); mc.options.hideGui = false;
            action = CompletableFuture.runAsync(() -> {
                var player = server.getPlayerList().getPlayer(uuid); var world = player.serverLevel(); var core = (RitualCoreBlockEntity) world.getBlockEntity(at);
                player.teleportTo(world, at.getX() + .5, at.getY() + 1, at.getZ() + 4, 180, 10);
                player.gameMode.useItemOn(player, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.SOUTH, at, false));
                if (!player.containerMenu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE)) throw new IllegalStateException("GUI migration request failed");
            }, server);
            stage = 5;
        } else if (stage == 5) {
            if (!(mc.screen instanceof ConfirmScreen)) { Gensokyou.LOGGER.error("[KAGUTSUCHI-CLIENT] active-batch confirmation absent T{}", tier); tier = 4; mc.stop(); return; }
            capture(mc, "migration-confirm");
            mc.screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
                    .map(net.minecraft.client.gui.components.Button.class::cast)
                    .filter(b -> b.getMessage().getString().equals(net.minecraft.network.chat.Component.translatable("gui.gensokyou.migration.force").getString()))
                    .findFirst().orElseThrow().onPress();
            stage = 6; age = 0;
        } else if (stage == 6) {
            action = CompletableFuture.runAsync(() -> {
                var player = server.getPlayerList().getPlayer(uuid); var world = player.serverLevel();
                if (!world.getBlockState(at).isAir()) throw new IllegalStateException("Confirmed GUI migration failed");
                var record = MigrationLedger.get(world).records().stream().filter(r -> r.stage() == MigrationLedger.Stage.SEALED && r.data().getLong("Source") == at.asLong()).reduce((a, b) -> b).orElseThrow();
                player.setItemInHand(InteractionHand.MAIN_HAND, RitualMigration.voucher(record.token()));
                player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.gameMode.useItemOn(player, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                if (record.stage() != MigrationLedger.Stage.COMPLETED) throw new IllegalStateException("Voucher replay failed");
                Gensokyou.LOGGER.info("[KAGUTSUCHI-CLIENT] T{} original GUI migration/replay PASS", t);
                overview(player, at, ModelRitualLayout.kagutsuchi(t));
            }, server);
            stage = 7;
        } else {
            capture(mc, "restored");
            if (++tier > 3) { Gensokyou.LOGGER.info("[KAGUTSUCHI-CLIENT] Four-tier acceptance complete"); mc.stop(); }
            else { stage = 0; age = 0; }
        }
    }
    private static void overview(net.minecraft.server.level.ServerPlayer player, BlockPos at, ModelRitualLayout layout) {
        double height = layout.bounds().maxY;
        double distance = Math.max(8, Math.max(height * 1.8, layout.bounds().getXsize() * 1.4));
        player.teleportTo(player.serverLevel(), at.getX() + distance * .58, at.getY() + height * .7 + 1,
                at.getZ() + distance, 150, 12);
    }
    private static void capture(Minecraft mc, String stage) { Screenshot.grab(mc.gameDirectory, "kagutsuchi-t" + tier + "-" + stage + ".png", mc.getMainRenderTarget(), result -> {}); }
    private static java.util.List<String> modelGeometry(net.minecraft.client.resources.model.BakedModel model) {
        return model.getQuads(null, null, net.minecraft.util.RandomSource.create(0)).stream()
                .map(quad -> quad.getSprite().contents().name() + ":" + java.util.Arrays.toString(quad.getVertices())).toList();
    }
    private KagutsuchiModelPreview() {}
}
