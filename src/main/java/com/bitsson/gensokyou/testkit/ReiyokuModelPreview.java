package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.behavior.ReiyokuBehavior;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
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

/** Opt-in real-client acceptance; all five tiers use a disposable world and the original GUI. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ReiyokuModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.reiyokuModelPreview");
    private static boolean launched, modelsVerified, finished;
    private static int tier = 1, stage, age;
    private static float spiritBefore;
    private static long batteryBefore;
    private static CompletableFuture<Void> action;

    private static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:reiyoku_circle" + (tier == 1 ? "" : "_t" + tier));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || finished) return;
        var mc = Minecraft.getInstance();
        if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen) && mc.getOverlay() == null) {
            launched = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.renderDistance().set(8); mc.options.simulationDistance().set(8);
            mc.options.fov().set(70); mc.options.guiScale().set(3);
            var rules = new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("reiyoku-models-" + UUID.randomUUID(),
                    new LevelSettings("Reiyoku model acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(1701, false, false),
                    registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            return;
        }
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
        try {
            if (!modelsVerified) {
                Set<List<String>> variants = new HashSet<>();
                for (int t = 1; t <= 5; t++) {
                    var model = mc.getItemRenderer().getModel(layout(t).coreStack(), mc.level, null, 0);
                    var quads = model.getQuads(null, null, net.minecraft.util.RandomSource.create(0)).stream()
                            .map(quad -> quad.getSprite().contents().name() + ":" + Arrays.toString(quad.getVertices())).toList();
                    if (quads.size() < 100 || !variants.add(quads)) throw new IllegalStateException("Missing/duplicate item model " + layout(t).id());
                    if (layout(t).coreStack().getHoverName().getString().startsWith("item.gensokyou."))
                        throw new IllegalStateException("Missing localized core name " + layout(t).id());
                    Gensokyou.LOGGER.info("[REIYOKU-CLIENT] {} item/model/name PASS: {}", layout(t).id(), layout(t).coreStack().getHoverName().getString());
                }
                for (var suffix : List.of("bathing", "bathing.tip", "buffer", "buffer.tip", "charging", "charging.tip", "not_started", "stalled", "tier_denied", "tier_denied.tip")) {
                    var key = "gui.gensokyou.ritual.reiyoku." + suffix;
                    if (net.minecraft.network.chat.Component.translatable(key).getString().equals(key))
                        throw new IllegalStateException("Missing localized GUI line " + key);
                }
                modelsVerified = true;
            }
            if (action != null) {
                if (!action.isDone()) return;
                action.join(); action = null; age = 0;
            }
            ++age;
            if (stage == 4 && age == 30) {
                mc.getToasts().clear();
                org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 10, 10);
            }
            // Real client movement checks the delivered +Z entrance and collision floor.
            if (stage == 3) {
                mc.options.keyUp.setDown(age < 19);
                if (age < 30) return;
            } else if (stage != 0 && age < 60) return;
            int t = tier;
            var at = new BlockPos((t - 1) * 64, 100, 0);
            var uuid = mc.player.getUUID();
            if (stage == 0) {
                mc.options.hideGui = false;
                action = CompletableFuture.runAsync(() -> {
                    var player = server.getPlayerList().getPlayer(uuid); var level = player.serverLevel(); var layout = layout(t);
                    player.closeContainer(); fly(player);
                    level.setDayTime(6000); level.setWeatherParameters(0, 6000, false, false);
                    for (var pos : layout.targets(at).keySet()) level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                    level.setBlockAndUpdate(at.below(), Blocks.SMOOTH_STONE.defaultBlockState());
                    var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
                    tab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), true, level.registryAccess()));
                    var stack = tab.getDisplayItems().stream().filter(item -> ModelRitualCoreItem.layout(item) == layout).findFirst().orElseThrow().copy();
                    player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    if (!(level.getBlockEntity(at) instanceof PackedRitualBlockEntity)) throw new IllegalStateException("Preview absent");
                    overview(player, at, layout, false);
                }, server); stage = 1;
            } else if (stage == 1) {
                capture(mc, "preview"); mc.options.hideGui = true;
                action = CompletableFuture.runAsync(() -> {
                    var player = server.getPlayerList().getPlayer(uuid); var level = player.serverLevel();
                    player.teleportTo(level, at.getX() + .5, at.getY() + 1, at.getZ() + 3, 180, 10);
                    interact(player, at);
                    if (!(level.getBlockEntity(at) instanceof RitualCoreBlockEntity)) throw new IllegalStateException("Expansion failed");
                    overview(player, at, layout(t), false);
                }, server); stage = 2;
            } else if (stage == 2) {
                capture(mc, "idle-front");
                action = CompletableFuture.runAsync(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    player.closeContainer(); player.getAbilities().flying = false; player.onUpdateAbilities(); player.setNoGravity(false);
                    ModAttachments.set(player, new SpiritPowerData(0F, (float) ReiyokuBehavior.standardMaxSpirit(t), t, 0F, 0F, List.of(), 0F, true));
                    player.teleportTo(player.serverLevel(), at.getX() + .5, at.getY() + 1, at.getZ() + 4.5, 180, 10);
                }, server); stage = 3;
            } else if (stage == 3) {
                capture(mc, "bath-entry"); mc.options.hideGui = false;
                action = CompletableFuture.runAsync(() -> {
                    var player = server.getPlayerList().getPlayer(uuid); var core = (RitualCoreBlockEntity) player.serverLevel().getBlockEntity(at);
                    if (!ReiyokuBehavior.insideBath(player.blockPosition(), at) || !player.onGround() || player.isInWater())
                        throw new IllegalStateException("Bath entrance/floor failed at " + player.position());
                    var battery = new ItemStack(ModItems.SPIRIT_CORES.getLast().get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE);
                    core.setBatteryStack(battery); batteryBefore = SpiritCoreItem.getStored(battery); spiritBefore = ModAttachments.get(player).current();
                    interact(player, at);
                    if (!(player.containerMenu instanceof RitualCoreMenu) || !player.containerMenu.clickMenuButton(player, RitualCoreMenu.BUTTON_START))
                        throw new IllegalStateException("Original GUI start failed");
                    Gensokyou.LOGGER.info("[REIYOKU-CLIENT] T{} real movement/bath floor/core interaction PASS at {}", t, player.position());
                }, server); stage = 4;
            } else if (stage == 4) {
                if (!(mc.screen instanceof RitualCoreScreen)) throw new IllegalStateException("Original ritual screen absent");
                capture(mc, "charging-gui");
                action = CompletableFuture.runAsync(() -> {
                    var player = server.getPlayerList().getPlayer(uuid); var core = (RitualCoreBlockEntity) player.serverLevel().getBlockEntity(at);
                    if (ModAttachments.get(player).current() <= spiritBefore || SpiritCoreItem.getStored(core.batteryStack()) >= batteryBefore)
                        throw new IllegalStateException("Actual socket-fed player charging failed");
                    if (!player.containerMenu.clickMenuButton(player, RitualCoreMenu.BUTTON_STOP)) throw new IllegalStateException("GUI stop failed");
                    core.setBatteryStack(ItemStack.EMPTY); core.extract(Long.MAX_VALUE); core.receive(77);
                    player.closeContainer(); fly(player); overview(player, at, layout(t), true);
                    Gensokyou.LOGGER.info("[REIYOKU-CLIENT] T{} original GUI/socket/player charging PASS", t);
                }, server); mc.options.hideGui = true; stage = 5;
            } else if (stage == 5) {
                capture(mc, "idle-rear");
                action = CompletableFuture.runAsync(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    player.teleportTo(player.serverLevel(), at.getX() + .5, at.getY() + .125, at.getZ() + 2.5, 180, 10);
                    interact(player, at);
                    if (!(player.containerMenu instanceof RitualCoreMenu) || !player.containerMenu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE))
                        throw new IllegalStateException("GUI migration failed");
                }, server); stage = 6;
            } else if (stage == 6) {
                action = CompletableFuture.runAsync(() -> {
                    var player = server.getPlayerList().getPlayer(uuid); var level = player.serverLevel();
                    if (!level.getBlockState(at).isAir()) throw new IllegalStateException("Packed model remains in world");
                    var record = MigrationLedger.get(level).records().stream()
                            .filter(entry -> entry.stage() == MigrationLedger.Stage.SEALED && entry.data().getLong("Source") == at.asLong()).reduce((a, b) -> b).orElseThrow();
                    player.setItemInHand(InteractionHand.MAIN_HAND, RitualMigration.voucher(record.token()));
                    player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); interact(player, at);
                    if (record.stage() != MigrationLedger.Stage.COMPLETED || ((RitualCoreBlockEntity) level.getBlockEntity(at)).getStored() != 77)
                        throw new IllegalStateException("Voucher replay/cache failed");
                    overview(player, at, layout(t), false);
                    Gensokyou.LOGGER.info("[REIYOKU-CLIENT] T{} GUI migration/replay PASS", t);
                }, server); stage = 7;
            } else if (stage == 7) {
                capture(mc, "restored"); age = 0; stage = 8;
            } else if (tier < 5) {
                tier++; stage = 0; age = 0;
            } else {
                Files.writeString(mc.gameDirectory.toPath().resolve("reiyoku-client-pass.txt"), "REIYOKU_CLIENT PASS layouts=5\n", StandardCharsets.UTF_8);
                Gensokyou.LOGGER.info("[REIYOKU-CLIENT] Five-tier acceptance PASS"); finished = true; mc.stop();
            }
        } catch (Exception error) {
            mc.options.keyUp.setDown(false);
            Gensokyou.LOGGER.error("[REIYOKU-CLIENT] FAIL tier={} stage={}", tier, stage, error);
            finished = true; mc.stop();
        }
    }

    private static void interact(ServerPlayer player, BlockPos at) {
        player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
    }

    private static void fly(ServerPlayer player) {
        player.setGameMode(GameType.CREATIVE); player.getAbilities().flying = true; player.onUpdateAbilities(); player.setNoGravity(true);
    }

    private static void overview(ServerPlayer player, BlockPos at, ModelRitualLayout layout, boolean rear) {
        double height = layout.bounds().maxY, distance = Math.max(8, Math.max(height * 1.8, layout.bounds().getXsize() * 1.4));
        player.teleportTo(player.serverLevel(), at.getX() + distance * (rear ? -.58 : .58), at.getY() + height * .7 + 1,
                at.getZ() + distance * (rear ? -1 : 1), rear ? -30 : 150, 12);
    }

    private static void capture(Minecraft mc, String phase) {
        Screenshot.grab(mc.gameDirectory, "reiyoku-t" + tier + "-" + phase + ".png", mc.getMainRenderTarget(), result -> {});
    }

    private ReiyokuModelPreview() {}
}
