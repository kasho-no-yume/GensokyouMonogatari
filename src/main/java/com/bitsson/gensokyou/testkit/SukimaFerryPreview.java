package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.client.screen.FerryScreen;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.behavior.SukimaFerryBehavior;
import com.bitsson.gensokyou.ritual.ferry.FerryData;
import com.bitsson.gensokyou.ritual.ferry.SukimaDimension;
import com.bitsson.gensokyou.ritual.migration.RitualMigration;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Isolated client trip through the actual menu, payloads, dimension transition and return gate. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class SukimaFerryPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.sukimaFerryPreview");
    private static final BlockPos A = new BlockPos(8, 100, 8), B = A.east(16), C = new BlockPos(24, 64, 8);
    private static int stage, ticks;
    private static CompletableFuture<?> work;
    private static boolean done;

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        work = CompletableFuture.runAsync(() -> action.accept(server.getPlayerList().getPlayer(id)), server);
    }

    private static RitualCoreBlockEntity core(ServerLevel level, BlockPos pos) {
        return (RitualCoreBlockEntity) level.getBlockEntity(pos);
    }

    private static void setup(ServerPlayer p) {
        ServerLevel world = p.serverLevel(), gap = world.getServer().getLevel(SukimaDimension.KEY);
        require(gap != null && gap.dimensionType().fixedTime().orElseThrow() == 6000
                && gap.getBlockState(SukimaDimension.EXIT).is(ModBlocks.SUKIMA.get()), "missing return gate");
        world.setDayTime(6000);
        for (BlockPos pos : BlockPos.betweenClosed(A.offset(-8,-1,-8), B.offset(8,-1,10))) {
            world.setBlock(pos, Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        }
        for (var at : new BlockPos[]{A, B, C}) {
            var level = at.equals(C) ? gap : world;
            var layout = ModelRitualLayout.byId(at.equals(A) ? "gensokyou:sukima_ferry" : "gensokyou:sukima_ferry_t4");
            if (level == world) {
                p.teleportTo(level, at.getX()+.5, 100, 11.5, 180, 20);
                p.setItemInHand(InteractionHand.MAIN_HAND, layout.coreStack());
                p.gameMode.useItemOn(p, level, p.getMainHandItem(), InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                RitualMigration.useFresh(p, at, (PackedRitualBlockEntity) level.getBlockEntity(at));
                p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            } else {
                layout = layout.facing(Direction.EAST);
                layout.targets(at).forEach((pos, state) -> level.setBlock(pos, state, 2 | 16 | 32));
                ModelRitualAssembly.bind(level, at, layout);
            }
            var core = core(level, at);
            RitualCoreBlockEntity.serverTick(level, at, core.getBlockState(), core);
            require(core.getCapacity() == (at.equals(A) ? 500000 : 4000000), "wrong buffer");
            if (!at.equals(A)) {
                SukimaFerryBehavior.rename(level, core, at.equals(B) ? "北岸灯塔" : "隙间工房");
                require(core.start(p) && core.getStored() == 0, "free opening failed");
            }
        }
        var core = core(world, A);
        ItemStack battery = new ItemStack(ModItems.SPIRIT_CORES.get(5).get());
        SpiritCoreItem.receive(battery, 1000000);
        core.setBatteryStack(battery);
        long socket = core.tickBatteryToCacheFill();
        require(socket > 0 && core.receiveRouted(500000) + socket == 40000 && core.tickBatteryToCacheFill() == 0,
                "socket and relay exceeded combined cap");
        core.setBatteryStack(ItemStack.EMPTY);
        p.teleportTo(world, 8.5, 100, 11.5, 180, 20);
        p.gameMode.useItemOn(p, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(A), Direction.UP, A, false));
    }

    private static Button button(Minecraft mc, String text) {
        return mc.screen.children().stream().filter(c -> c instanceof Button b && b.visible
                && b.getMessage().getString().equals(text)).map(Button.class::cast).findFirst().orElseThrow(
                () -> new IllegalStateException("Missing button " + text + " on " + mc.screen));
    }

    private static void enter(ServerPlayer player, BlockPos at) {
        player.teleportTo(player.serverLevel(), at.getX()+.5, at.getY()+.375, at.getZ()+.5, 180, 0);
    }

    private static void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (work != null) {
                if (!work.isDone()) return;
                work.join(); work = null; ticks = 0;
            }
            if (mc.getOverlay() != null) return;
            if (stage == 0 && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                if (!mc.getLanguageManager().getSelected().equals("zh_cn")) {
                    mc.options.languageCode = "zh_cn";
                    mc.getLanguageManager().setSelected("zh_cn");
                    work = mc.reloadResourcePacks(); return;
                }
                mc.options.pauseOnLostFocus = false;
                mc.options.guiScale().set(3); mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5);
                mc.options.save(); mc.resizeDisplay();
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("sukima-" + UUID.randomUUID(),
                        new LevelSettings("Ferry acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1709, false, false), registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                stage++; return;
            }
            if (mc.getSingleplayerServer() == null || mc.player == null || mc.level == null) return;
            if (++ticks < (stage == 4 || stage == 10 ? 55 : 24)) return;
            mc.getToasts().clear();
            switch (stage) {
                case 1 -> server(mc, SukimaFerryPreview::setup);
                case 2 -> {
                    require(mc.screen instanceof RitualCoreScreen, "missing core GUI");
                    button(mc, "改名").onPress();
                    mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow().setValue("南岸渡口");
                }
                case 3 -> {
                    button(mc, "保存").onPress(); button(mc, Component.translatable("gui.gensokyou.ritual.start").getString()).onPress();
                }
                case 4 -> {
                    capture(mc, "core"); mc.screen.onClose(); mc.options.hideGui = true;
                    server(mc, p -> p.teleportTo(p.serverLevel(), 8.5, 100, 14.5, 180, 0));
                }
                case 5 -> { capture(mc, "bell"); mc.options.hideGui = false; server(mc, p -> enter(p, A)); }
                case 6 -> {
                    require(mc.screen instanceof FerryScreen && mc.screen.children().size() == 2, "tier 3 filter");
                    button(mc, "北岸灯塔").onPress();
                }
                case 7 -> server(mc, p -> {
                    require(p.distanceToSqr(B.getCenter()) < 5 && core(p.serverLevel(), A).getStored() == 39600
                            && core(p.serverLevel(), B).getStored() == 0, "incorrect local trip");
                    enter(p, B);
                });
                case 8 -> {
                    require(!button(mc, "隙间工房").active && !button(mc, "南岸渡口").active, "unfunded routes");
                    capture(mc, "choices"); server(mc, p -> core(p.serverLevel(), B).receive(800000));
                }
                case 9 -> {
                    require(button(mc, "隙间工房").active, "balance refresh");
                    capture(mc, "charged"); button(mc, "隙间工房").onPress();
                }
                case 10 -> server(mc, p -> {
                    require(p.level().dimension().equals(SukimaDimension.KEY) && p.distanceToSqr(C.getCenter()) < 5
                            && core(p.serverLevel().getServer().overworld(), B).getStored() == 0, "cross-world trip");
                    enter(p, C);
                });
                case 11 -> { capture(mc, "inside"); button(mc, "返回原点").onPress(); }
                case 12 -> {
                    mc.options.hideGui = true;
                    server(mc, p -> {
                        require(p.distanceToSqr(SukimaDimension.EXIT.getCenter()) < 15, "origin arrival");
                        p.teleportTo(p.serverLevel(), .5, 64, 7.5, 180, -7);
                    });
                }
                case 13 -> { capture(mc, "sky"); server(mc, p -> enter(p, SukimaDimension.EXIT)); }
                case 14 -> server(mc, p -> {
                    require(p.level().dimension().equals(Level.OVERWORLD) && p.distanceToSqr(B.getCenter()) < 45, "paid return");
                    p.teleportTo(p.serverLevel(), 24.5, 100, 15.5, 180, -5);
                });
                case 15 -> { capture(mc, "lantern"); mc.options.hideGui = false; server(mc, p -> enter(p, A)); }
                case 16 -> button(mc, "隙间").onPress();
                case 17 -> server(mc, p -> {
                    require(p.level().dimension().equals(SukimaDimension.KEY)
                            && core(p.serverLevel().getServer().overworld(), A).getStored() == 39600, "free entry");
                    enter(p, SukimaDimension.EXIT);
                });
                case 18 -> server(mc, p -> {
                    var world = p.serverLevel();
                    require(world.dimension().equals(Level.OVERWORLD) && p.distanceToSqr(A.getCenter()) < 45
                            && FerryData.get(world).origin(p.getUUID()) == null, "free return");
                    var token = RitualMigration.pack(p, core(world, A), step -> {});
                    require(FerryData.get(world).station(GlobalPos.of(world.dimension(), A)) == null, "stale packed station");
                    world.setBlockAndUpdate(A, ModBlocks.PACKED_RITUAL.get().defaultBlockState());
                    ((PackedRitualBlockEntity) world.getBlockEntity(A)).setToken(token);
                    RitualMigration.use(p, A, token);
                    var restored = core(world, A);
                    require(!restored.isEnabled() && restored.getStored() == 39600 && restored.start(p)
                            && FerryData.get(world).station(GlobalPos.of(world.dimension(), A)).name().equals("南岸渡口"), "migration");
                });
                case 19 -> server(mc, p -> enter(p, A));
                case 20 -> server(mc, p -> core(p.serverLevel(), B).stop());
                case 21 -> button(mc, "北岸灯塔").onPress();
                case 22 -> server(mc, p -> {
                    require(p.blockPosition().equals(A) && core(p.serverLevel(), A).extract(Long.MAX_VALUE) == 39600,
                            "stale selection moved or charged player");
                    p.teleportTo(p.serverLevel(), 8.5, 100, 11.5, 180, 0);
                });
                case 23 -> server(mc, p -> enter(p, A));
                case 24 -> {
                    require(mc.screen instanceof FerryScreen && mc.screen.children().size() == 1, "stopped station visible");
                    mc.screen.onClose();
                }
                case 25 -> {
                    require(mc.screen == null, "closed selection reopened in place");
                    server(mc, p -> p.teleportTo(p.serverLevel(), 8.5, 100, 11.5, 180, 0));
                }
                case 26 -> server(mc, p -> enter(p, A));
                case 27 -> button(mc, "隙间").onPress();
                case 28 -> server(mc, p -> {
                    require(p.level().dimension().equals(SukimaDimension.KEY), "zero-balance entry");
                    var world = p.serverLevel().getServer().overworld();
                    var layout = ModelRitualLayout.at(world.getBlockState(A));
                    for (var offset : layout.cells().keySet()) world.setBlock(A.offset(offset), Blocks.AIR.defaultBlockState(), 2);
                    enter(p, SukimaDimension.EXIT);
                });
                case 29 -> server(mc, p -> require(p.level().dimension().equals(Level.OVERWORLD)
                        && p.distanceToSqr(A.getCenter()) < 45, "return after source removal"));
                case 30 -> { Gensokyou.LOGGER.info("[FERRY] PASS"); done = true; mc.stop(); }
            }
            Gensokyou.LOGGER.info("[FERRY] stage {}", stage);
            ticks = 0; stage++;
        } catch (Throwable error) {
            Gensokyou.LOGGER.error("[FERRY] FAIL stage {}", stage, error);
            done = true; mc.stop();
        }
    }
}
