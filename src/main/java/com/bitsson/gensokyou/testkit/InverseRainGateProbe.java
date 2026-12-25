package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.ClientForestColors;
import com.bitsson.gensokyou.client.ClientInverseRain;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.registry.LandmarkBlocks;
import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import com.bitsson.gensokyou.worldgen.forest.InverseRainGates;
import com.bitsson.gensokyou.worldgen.forest.InverseRainProgress.Water;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Drive normal client interactions in survival, including blocked turns, item use and shift-reset. */
final class InverseRainGateProbe {
    private record Step(int gate, boolean reset, boolean held, Water result, int flash) {}
    private static final List<Step> STEPS = List.of(
            new Step(2, false, false, Water.INITIAL, 2), // empty C
            new Step(0, false, true, new Water(1, 2, 0), -1),
            new Step(0, false, false, new Water(1, 2, 0), 1), // full B
            new Step(0, true, true, Water.INITIAL, -1),
            new Step(1, false, false, new Water(2, 0, 1), -1),
            new Step(0, false, true, new Water(1, 1, 1), -1),
            new Step(1, false, false, Water.TARGET, -1),
            new Step(2, false, false, Water.TARGET, -1),
            new Step(2, true, true, Water.TARGET, -1));
    private static CompletableFuture<Void> move;
    private static int step, age;
    private static boolean clicked, flashed;

    private InverseRainGateProbe() {}

    static boolean tick(Minecraft mc, BlockPos origin) {
        var view = ClientInverseRain.view().orElseThrow();
        var gates = view.gates();
        var action = STEPS.get(step);
        var wheel = origin.offset(gates.wheel(action.gate));
        if (move == null) {
            var id = mc.player.getUUID();
            var server = mc.getSingleplayerServer();
            move = CompletableFuture.runAsync(() -> {
                var level = server.getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION);
                var player = server.getPlayerList().getPlayer(id);
                var feet = origin.offset(ForestSites.inverseRainAnchors(level).orElseThrow().feet().get("gate_" + action.gate));
                player.setGameMode(GameType.SURVIVAL);
                player.teleportTo(level, feet.getX() + .5, feet.getY(), feet.getZ() + .5, 90, 4);
                player.setItemInHand(InteractionHand.MAIN_HAND, action.held ? new ItemStack(Items.STONE, 3) : ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TORCH));
                player.inventoryMenu.broadcastChanges();
            }, server);
            return false;
        }
        if (!move.isDone()) return false;
        move.join();
        if (!clicked) {
            if (++age < 10 || !(mc.hitResult instanceof BlockHitResult hit) || !hit.getBlockPos().equals(wheel)
                    || mc.player.getMainHandItem().isEmpty() == action.held) return false;
            if (step == 0) {
                mc.getToasts().clear();
                verify(mc.level, origin, gates, Water.INITIAL);
                Screenshot.grab(mc.gameDirectory, "inverse-rain-wheel.png", mc.getMainRenderTarget(), message -> {});
            }
            if (action.reset) mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player,
                    ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY));
            if (!mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit).consumesAction())
                throw new AssertionError("Unhandled wheel " + action);
            if (action.reset) mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player,
                    ServerboundPlayerCommandPacket.Action.RELEASE_SHIFT_KEY));
            clicked = true;
            age = 0;
            return false;
        }
        if (action.flash >= 0 && tint(origin.offset(gates.indicator(action.flash, action.result)), "landmark_tile") == 0xFFFF5346)
            flashed = true;
        if (++age < 22) return false;
        if (!action.result.equals(view.shared().water()) || action.flash >= 0 && !flashed
                || mc.player.getMainHandItem().getCount() != (action.held ? 3 : 0) || !mc.level.getBlockState(wheel.east()).isAir())
            throw new AssertionError("Unexpected result " + action + " view=" + view + " flash=" + flashed);
        verify(mc.level, origin, gates, action.result);
        if (step == 6) Screenshot.grab(mc.gameDirectory, "inverse-rain-blue.png", mc.getMainRenderTarget(), message -> {});
        Gensokyou.LOGGER.info("INVERSE_RAIN_GATE step={} {}", step, action);
        clicked = flashed = false;
        move = null;
        age = 0;
        return ++step == STEPS.size();
    }

    static void verify(Level level, BlockPos origin, InverseRainGates gates, Water water) {
        for (int i = 0; i < 3; i++) {
            for (int h = 0; h < 3; h++) {
                var pos = origin.offset(gates.slot(i, h));
                var expected = h == water.level(i) ? LandmarkBlocks.TILE.get() : Blocks.WAXED_WEATHERED_CUT_COPPER;
                if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(expected)) throw new AssertionError("Bad float at " + pos);
                if (level.isClientSide && h == water.level(i) && tint(pos, "landmark_tile") != 0xFFE6AA50)
                    throw new AssertionError("Lost brass tint at " + pos);
            }
            var target = origin.offset(gates.indicator(i, Water.TARGET)).north(2);
            if (!level.getBlockState(target).is(LandmarkBlocks.LAMP.get())) throw new AssertionError("Moved mark " + target);
        }
        if (level.isClientSide && tint(origin.offset(-21, -6, 2), "landmark_lamp") != (water.equals(Water.TARGET) ? 0xFFADFFF8 : 0xFF427887))
            throw new AssertionError("Gills did not reflect blue");
    }

    private static int tint(BlockPos pos, String block) {
        return ClientForestColors.colorAt(pos.getX(), pos.getY(), pos.getZ(), Gensokyou.id(block));
    }
}
