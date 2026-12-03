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

import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Opt-in acceptance in an isolated new world, including original GUI production and packing. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class TsukumogamiModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.tsukumogamiModelPreview");
    private static boolean launched, modelsVerified;
    private static int index, stage, age;
    private static CompletableFuture<Void> action;

    private static ModelRitualLayout layout(int index) {
        return ModelRitualLayout.byId("gensokyou:tsukumogami_mound" + (index == 0 ? "" : "_t" + index));
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || index >= 3) return;
        var mc = Minecraft.getInstance();
        if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen) && mc.getOverlay() == null) {
            launched = true; mc.options.pauseOnLostFocus = false;
            mc.options.renderDistance().set(8); mc.options.simulationDistance().set(8);
            mc.options.fov().set(70); mc.options.guiScale().set(3);
            var rules = new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("tsukumogami-models-" + UUID.randomUUID(),
                    new LevelSettings("Tsukumogami model acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(1701, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            return;
        }
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
        if (!modelsVerified) {
            modelsVerified = true; Set<List<String>> variants = new HashSet<>();
            for (int i = 0; i < 3; i++) {
                var model = mc.getItemRenderer().getModel(layout(i).coreStack(), mc.level, null, 0);
                var quads = model.getQuads(null, null, net.minecraft.util.RandomSource.create(0)).stream()
                        .map(q -> q.getSprite().contents().name() + ":" + Arrays.toString(q.getVertices())).toList();
                if (quads.size() < 100 || !variants.add(quads)) throw new IllegalStateException("Missing/duplicate core model: " + layout(i).id());
                Gensokyou.LOGGER.info("[TSUKUMOGAMI-CLIENT] {} item/model/name PASS: {}", layout(i).id(), layout(i).coreStack().getHoverName().getString());
            }
        }
        if (action != null) {
            if (!action.isDone()) return;
            try { action.join(); }
            catch (RuntimeException error) { Gensokyou.LOGGER.error("[TSUKUMOGAMI-CLIENT] FAIL index={} stage={}", index, stage, error); index = 3; mc.stop(); return; }
            action = null; age = 0;
        }
        if (++age < 60 && stage != 0) return;
        int i = index; var at = new BlockPos(i * 48, 100, 0); var uuid = mc.player.getUUID();
        if (stage == 0) {
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var l = layout(i);
                p.closeContainer(); p.setGameMode(GameType.CREATIVE); p.getAbilities().flying = true; p.onUpdateAbilities(); p.setNoGravity(true);
                // Inspect every tier in daylight in this isolated acceptance world.
                w.setDayTime(6000); w.setWeatherParameters(0, 6000, false, false);
                for (var pos : l.targets(at).keySet()) w.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                w.setBlockAndUpdate(at.below(), Blocks.SMOOTH_STONE.defaultBlockState());
                var tab = ModCreativeTabs.RITUAL_CORES_TAB.get(); tab.buildContents(new CreativeModeTab.ItemDisplayParameters(w.enabledFeatures(), true, w.registryAccess()));
                var stack = tab.getDisplayItems().stream().filter(s -> com.bitsson.gensokyou.item.ModelRitualCoreItem.layout(s) == l).findFirst().orElseThrow().copy();
                p.setItemInHand(InteractionHand.MAIN_HAND, stack);
                p.gameMode.useItemOn(p, w, stack, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                if (!(w.getBlockEntity(at) instanceof PackedRitualBlockEntity)) throw new IllegalStateException("Preview absent");
                overview(p, at, l);
            }, server); stage = 1;
        } else if (stage == 1) {
            capture(mc, "preview"); mc.options.hideGui = true;
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); near(p, at);
                p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                if (!(w.getBlockEntity(at) instanceof RitualCoreBlockEntity)) throw new IllegalStateException("Expansion failed");
                overview(p, at, layout(i));
            }, server); stage = 2;
        } else if (stage == 2) {
            capture(mc, "empty-idle");
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                Item[] items = {Items.ARCHER_POTTERY_SHERD, Items.MUSIC_DISC_13};
                for (int n = 0; n < core.pedestalPositions().size(); n++) ((RitualPedestalBlockEntity) w.getBlockEntity(core.pedestalPositions().get(n))).setHeld(new ItemStack(items[n % items.length]));
            }, server); stage = 3;
        } else if (stage == 3) {
            capture(mc, "full-idle"); mc.options.hideGui = false;
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                w.setDayTime(6000);
                core.setBatteryStack(new ItemStack(ModItems.SPIRIT_CORES.getFirst().get())); near(p, at);
                p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                if (!(p.containerMenu instanceof RitualCoreMenu) || !p.containerMenu.clickMenuButton(p, RitualCoreMenu.BUTTON_START)) throw new IllegalStateException("Original GUI start failed");
            }, server); stage = 4;
        } else if (stage == 4) {
            if (!(mc.screen instanceof com.bitsson.gensokyou.client.screen.RitualCoreScreen)) { Gensokyou.LOGGER.error("[TSUKUMOGAMI-CLIENT] Original screen absent {}", layout(i).id()); index = 3; mc.stop(); return; }
            capture(mc, "business-gui");
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                if (SpiritCoreItem.getStored(core.batteryStack()) <= 0 || !(core.behaviorState() instanceof com.bitsson.gensokyou.ritual.TsukumogamiState burn) || burn.slots().size() != 1) throw new IllegalStateException("Actual serial fuel generation failed");
                Gensokyou.LOGGER.info("[TSUKUMOGAMI-CLIENT] {} original GUI/production PASS", layout(i).id());
                p.closeContainer(); overview(p, at, layout(i));
            }, server); mc.options.hideGui = true; stage = 40;
        } else if (stage == 40) {
            capture(mc, "burning");
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel(); var core = (RitualCoreBlockEntity) w.getBlockEntity(at);
                near(p, at);
                p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                p.containerMenu.clickMenuButton(p, RitualCoreMenu.BUTTON_STOP); core.setBatteryStack(ItemStack.EMPTY); core.extract(Long.MAX_VALUE); core.receive(77);
                if (!p.containerMenu.clickMenuButton(p, RitualMigration.BUTTON_MIGRATE)) throw new IllegalStateException("GUI migration failed");
            }, server); stage = 5;
        } else if (stage == 5) {
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); var w = p.serverLevel();
                if (!w.getBlockState(at).isAir()) throw new IllegalStateException("Model not removed");
                var record = MigrationLedger.get(w).records().stream().filter(r -> r.stage() == MigrationLedger.Stage.SEALED && r.data().getLong("Source") == at.asLong()).reduce((a, b) -> b).orElseThrow();
                p.setItemInHand(InteractionHand.MAIN_HAND, RitualMigration.voucher(record.token()));
                p.gameMode.useItemOn(p, w, p.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false)); p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                p.gameMode.useItemOn(p, w, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                if (record.stage() != MigrationLedger.Stage.COMPLETED || ((RitualCoreBlockEntity) w.getBlockEntity(at)).getStored() != 77) throw new IllegalStateException("Voucher replay/cache failed");
                w.setDayTime(6000); overview(p, at, layout(i));
                Gensokyou.LOGGER.info("[TSUKUMOGAMI-CLIENT] {} GUI migration/replay PASS", layout(i).id());
            }, server); mc.options.hideGui = true; stage = 6;
        } else if (stage == 6) {
            capture(mc, "restored");
            action = CompletableFuture.runAsync(() -> {
                var p = server.getPlayerList().getPlayer(uuid); double d = Math.max(8, layout(i).bounds().getXsize() * 1.5);
                p.teleportTo(p.serverLevel(), at.getX() - d * .6, at.getY() + layout(i).bounds().maxY * .7 + 1, at.getZ() - d, -30, 12);
            }, server); stage = 7;
        } else {
            capture(mc, "rear");
            if (++index >= 3) { Gensokyou.LOGGER.info("[TSUKUMOGAMI-CLIENT] Three-tier acceptance PASS"); mc.stop(); }
            else { stage = 0; age = 0; }
        }
    }
    private static void near(net.minecraft.server.level.ServerPlayer player, BlockPos at) {
        player.teleportTo(player.serverLevel(), at.getX() + .5, at.getY() + 1, at.getZ() + 3, 180, 10);
    }
    private static void overview(net.minecraft.server.level.ServerPlayer player, BlockPos at, ModelRitualLayout layout) {
        double height = layout.bounds().maxY, d = Math.max(8, Math.max(height * 1.8, layout.bounds().getXsize() * 1.4));
        player.teleportTo(player.serverLevel(), at.getX() + d * .58, at.getY() + height * .7 + 1, at.getZ() + d, 150, 12);
    }
    private static void capture(Minecraft mc, String phase) {
        Screenshot.grab(mc.gameDirectory, "tsukumogami-t" + index + "-" + phase + ".png", mc.getMainRenderTarget(), r -> {});
    }
    private TsukumogamiModelPreview() {}
}
