package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.client.renderer.ModelRitualAnimations;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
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
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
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

/** Opt-in visual and menu acceptance; all world writes stay in a separate preview directory. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class SairEnergyModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.sairEnergyModelPreview");
    private static final BlockPos AT = new BlockPos(0, 100, 0);
    private static final List<Map<String, Object>> REPORT = new ArrayList<>();
    private static boolean launched, verified, finished;
    private static int stage, age;
    private static long started;
    private static CompletableFuture<Void> action;

    private static ModelRitualLayout layout() { return ModelRitualLayout.byId("gensokyou:sair_energy"); }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || finished) return;
        var mc = Minecraft.getInstance();
        try {
            if (started == 0) started = System.nanoTime();
            if ((System.nanoTime() - started) / 1_000_000_000L > 300) throw new IllegalStateException("Sair preview timed out");
            if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen) && mc.getOverlay() == null) {
                launched = true; mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(6); mc.options.simulationDistance().set(6);
                mc.options.fov().set(65); mc.options.guiScale().set(3);
                mc.options.enableVsync().set(false); mc.getWindow().updateVsync(false); mc.options.framerateLimit().set(60);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("sair-model-" + UUID.randomUUID(),
                        new LevelSettings("Sair model acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1703, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            var server = mc.getSingleplayerServer();
            if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
            if (!verified) { verifyItems(mc); verified = true; }
            if (action != null) { if (!action.isDone()) return; action.join(); action = null; age = 0; }
            if (++age < 40 && stage != 0) return;
            mc.getToasts().clear(); var uuid = mc.player.getUUID();
            switch (stage) {
                case 0 -> {
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var world = p.serverLevel();
                        p.closeContainer(); p.getInventory().clearContent(); p.setGameMode(GameType.CREATIVE);
                        p.getAbilities().flying = true; p.onUpdateAbilities(); p.setNoGravity(true);
                        world.setDayTime(6000); world.setWeatherParameters(0, 6000, false, false);
                        for (var pos : layout().targets(AT).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++)
                            world.setBlock(AT.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2 | 16 | 32);
                        var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
                        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
                        var stack = tab.getDisplayItems().stream().filter(s -> ModelRitualCoreItem.layout(s) == layout()).findFirst().orElseThrow().copy();
                        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        p.gameMode.useItemOn(p, world, stack, InteractionHand.MAIN_HAND,
                                new BlockHitResult(Vec3.atBottomCenterOf(AT), Direction.UP, AT.below(), false));
                        if (!(world.getBlockEntity(AT) instanceof PackedRitualBlockEntity)) throw new IllegalStateException("Missing fresh preview");
                        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); overview(p, false);
                    }, server); mc.options.hideGui = true; stage = 1;
                }
                case 1 -> {
                    capture(mc, "preview");
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); near(p);
                        p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                                new BlockHitResult(Vec3.atCenterOf(AT), Direction.UP, AT, false));
                        if (!(p.serverLevel().getBlockEntity(AT) instanceof RitualCoreBlockEntity)) throw new IllegalStateException("Model failed to unfold");
                        overview(p, false);
                    }, server); stage = 2;
                }
                case 2 -> { sample(mc); capture(mc, "idle-a"); stage = 3; age = 0; }
                case 3 -> {
                    sample(mc); capture(mc, "idle-b");
                    action = CompletableFuture.runAsync(() -> overview(server.getPlayerList().getPlayer(uuid), true), server); stage = 4;
                }
                case 4 -> {
                    capture(mc, "rear"); mc.options.hideGui = false;
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var core = (RitualCoreBlockEntity) p.serverLevel().getBlockEntity(AT);
                        if (core.isEnabled() || core.getStored() != core.getCapacity()) throw new IllegalStateException("Passive source did not fill");
                        core.setBatteryStack(new ItemStack(ModItems.SPIRIT_CORES.getFirst().get())); open(p);
                    }, server); stage = 5;
                }
                case 5 -> {
                    if (!(mc.screen instanceof RitualCoreScreen screen) || !screen.getMenu().coreSocketShown()) throw new IllegalStateException("Original GUI/socket absent");
                    capture(mc, "gui");
                    action = CompletableFuture.runAsync(() -> {
                        var core = (RitualCoreBlockEntity) server.getPlayerList().getPlayer(uuid).serverLevel().getBlockEntity(AT);
                        long charged = SpiritCoreItem.getStored(core.batteryStack());
                        if (charged <= 0) throw new IllegalStateException("Real socket core did not charge");
                        REPORT.add(Map.of("business", "PASS", "capacity", core.getCapacity(), "batteryCharged", charged, "enabled", core.isEnabled()));
                    }, server); stage = 6;
                }
                case 6 -> { pressMigration(mc); stage = 7; age = 0; }
                case 7 -> {
                    action = CompletableFuture.runAsync(() -> {
                        var p = server.getPlayerList().getPlayer(uuid); var world = p.serverLevel(); p.closeContainer();
                        if (!world.getBlockState(AT).isAir()) throw new IllegalStateException("GUI packing failed");
                        var record = MigrationLedger.get(world).records().stream()
                                .filter(r -> r.stage() == MigrationLedger.Stage.SEALED && r.data().getLong("Source") == AT.asLong())
                                .reduce((a, b) -> b).orElseThrow();
                        near(p); p.setItemInHand(InteractionHand.MAIN_HAND, RitualMigration.voucher(record.token()));
                        p.gameMode.useItemOn(p, world, p.getMainHandItem(), InteractionHand.MAIN_HAND,
                                new BlockHitResult(Vec3.atBottomCenterOf(AT), Direction.UP, AT.below(), false));
                        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        p.gameMode.useItemOn(p, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                                new BlockHitResult(Vec3.atCenterOf(AT), Direction.UP, AT, false));
                        if (!(world.getBlockEntity(AT) instanceof RitualCoreBlockEntity core) || record.stage() != MigrationLedger.Stage.COMPLETED
                                || !core.batteryStack().isEmpty()) throw new IllegalStateException("Migration replay failed");
                        REPORT.add(Map.of("guiMigration", "PASS", "voucher", record.stage().name()));
                        overview(p, false);
                    }, server); mc.options.hideGui = true; stage = 8;
                }
                case 8 -> {
                    sample(mc); capture(mc, "restored"); mc.options.hideGui = false;
                    var selected = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab");
                    selected.setAccessible(true); selected.set(null, ModCreativeTabs.RITUAL_CORES_TAB.get());
                    mc.setScreen(new CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), true));
                    stage = 9; age = 0;
                }
                default -> { capture(mc, "creative-cores"); finish(mc, true); }
            }
        } catch (Exception error) { Gensokyou.LOGGER.error("[SAIR-CLIENT] FAIL stage={}", stage, error); finish(mc, false); }
    }

    private static void verifyItems(Minecraft mc) {
        var stack = layout().coreStack(); var model = mc.getItemRenderer().getModel(stack, mc.level, null, 0);
        if (stack.getHoverName().getString().equals(stack.getDescriptionId())) throw new IllegalStateException("Missing core translation");
        var gui = model.applyTransform(ItemDisplayContext.GUI, new PoseStack(), false);
        var faces = gui.getQuads(null, null, net.minecraft.util.RandomSource.create(0));
        if (faces.size() != 2 || faces.stream().anyMatch(q -> !q.getSprite().contents().name().toString()
                .equals("gensokyou:item/model_ritual_thumbnails/sair_energy"))) throw new IllegalStateException("Missing two-face thumbnail");
        for (var context : ItemDisplayContext.values()) if (context != ItemDisplayContext.GUI
                && model.applyTransform(context, new PoseStack(), false).getQuads(null, null, net.minecraft.util.RandomSource.create(0)).size() <= 2)
            throw new IllegalStateException("Missing 3D item scene");
        var token = new MigrationToken(UUID.randomUUID(), layout().pattern(), 0); var packed = RitualMigration.voucher(token);
        if (!packed.getHoverName().equals(stack.getHoverName()) || mc.getItemRenderer().getModel(packed, mc.level, null, 0) != model
                || ModelRitualCoreItem.layout(packed) != null || !token.equals(packed.get(ModDataComponents.RITUAL_MIGRATION.get())))
            throw new IllegalStateException("Migration display/credential mismatch");
        REPORT.add(Map.of("inventory", "PASS", "guiQuads", faces.size(), "nonGui", "3D", "tier", 0));
    }

    private static void sample(Minecraft mc) {
        if (!(mc.level.getBlockEntity(AT) instanceof RitualCoreBlockEntity core)) throw new IllegalStateException("Client core missing");
        var animation = ModelRitualAnimations.runtime(layout(), core, mc.level.getGameTime());
        if (animation.clip() != layout().clip("idle")) throw new IllegalStateException("Missing idle");
        var crystal = layout().bones().stream().filter(b -> b.name().equals("energy_core")).findFirst().orElseThrow();
        REPORT.add(Map.of("clip", "idle", "seconds", animation.seconds(), "crystalY", crystal.sample("position", animation.seconds())[1], "stage", stage));
    }

    private static void near(ServerPlayer player) { player.teleportTo(player.serverLevel(), .5, 100.5, 2.5, 180, 20); }
    private static void overview(ServerPlayer player, boolean rear) {
        var eye = new Vec3(rear ? -4.5 : 4.5, 104.5, rear ? -6 : 6.5);
        var delta = new Vec3(.5, 101.1, .5).subtract(eye);
        player.teleportTo(player.serverLevel(), eye.x, eye.y - player.getEyeHeight(), eye.z,
                (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90),
                (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z))));
    }
    private static void open(ServerPlayer player) {
        near(player); player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(AT), Direction.UP, AT, false));
        if (!(player.containerMenu instanceof RitualCoreMenu)) throw new IllegalStateException("Original core menu absent");
    }
    private static void pressMigration(Minecraft mc) {
        if (!(mc.screen instanceof RitualCoreScreen screen)) throw new IllegalStateException("Core screen absent");
        String label = Component.translatable("gui.gensokyou.migration.button").getString();
        screen.children().stream().filter(c -> c instanceof Button b && b.visible && b.active && b.getMessage().getString().equals(label))
                .map(c -> (Button) c).findFirst().orElseThrow().onPress();
    }
    private static void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, "sair-t0-" + name + ".png", mc.getMainRenderTarget(), r -> {});
    }
    private static void finish(Minecraft mc, boolean success) {
        finished = true;
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("sair-client-report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(REPORT), StandardCharsets.UTF_8);
            Files.writeString(mc.gameDirectory.toPath().resolve("sair-client-pass.txt"), success ? "SAIR_CLIENT PASS layouts=1" : "SAIR_CLIENT FAIL", StandardCharsets.UTF_8);
        } catch (Exception error) { Gensokyou.LOGGER.error("Cannot save Sair acceptance", error); }
        Gensokyou.LOGGER.info("[SAIR-CLIENT] {} layouts=1", success ? "PASS" : "FAIL"); mc.stop();
    }
    private SairEnergyModelPreview() {}
}
