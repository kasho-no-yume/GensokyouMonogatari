package com.bitsson.gensokyou.worldgen.scarlet;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.registry.LandmarkBlocks;
import com.bitsson.gensokyou.registry.MechanismBlocks;
import com.bitsson.gensokyou.spirit.grace.GraceService;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeBeamTrial.Point;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

import static com.bitsson.gensokyou.worldgen.scarlet.ScarletMansion.*;

/** No moving parts in the shell. A seal transfers just the player who used its lit face. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class ScarletExploration {
    private static final String SAVE = "gensokyou:scarlet_mansion";
    private static final Map<BlockPos, Key> KEYS = new HashMap<>();
    private static final Map<BlockPos, Gate> SEALS = new HashMap<>();
    private static final Map<ServerPlayer, ScarletRays.Run> RUNS = new WeakHashMap<>();
    static {
        for (Key k : PLAN.keys()) KEYS.put(ORIGIN.offset(k.x(), k.y(), k.z()), k);
        for (Gate g : PLAN.gates()) {
            for (int[] side : new int[][]{g.front(), g.back()}) {
                for (int h = 1; h <= 6; h++) {
                    int width = h == 3 ? 2 : h < 5 ? 1 : 0;
                    for (int x = -width; x <= width; x++) SEALS.put(world(side).offset(x, h, 0), g);
                }
            }
        }
    }

    private ScarletExploration() {}

    private static Component text(String key, Object... args) {
        return Component.translatable("message.gensokyou.scarlet." + key, args);
    }

    private static CompoundTag progress(ServerPlayer player) {
        var data = player.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG)) data.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        if (!saved.contains(SAVE)) saved.put(SAVE, new CompoundTag());
        return saved.getCompound(SAVE);
    }

    private static boolean admitted(ServerPlayer player, int tier) {
        if (player.hasInfiniteMaterials() || GraceService.tierOf(player) >= tier) return true;
        player.displayClientMessage(text("tier." + tier), false);
        return false;
    }

    @SubscribeEvent
    public static void interact(PlayerInteractEvent.RightClickBlock event) {
        BlockPos pos = event.getPos();
        var level = event.getLevel();
        if (!inBounds(level, pos) || event.getEntity().isSpectator()) return;
        Key k = KEYS.get(pos);
        Gate gate = SEALS.get(pos);
        if (k == null && gate == null) return;
        var expected = k == null ? MechanismBlocks.SCARLET_SEAL.get() : MechanismBlocks.scarletKey(k.puzzle());
        if (!level.getBlockState(pos).is(expected)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (k != null) {
            activate(player, pos, k);
            return;
        }
        boolean enter = player.getZ() > pos.getZ() + .5;
        if (pos.getZ() != world(enter ? gate.front() : gate.back()).getZ()) return;
        if (enter) {
            if (!admitted(player, gate.tier())) return;
            if (!gate.requires().isEmpty()) {
                var puzzle = ScarletPuzzle.of(gate.requires());
                if (!puzzle.solved(progress(player).getInt(puzzle.id))) {
                    player.displayClientMessage(text("hint." + puzzle.id), false);
                    return;
                }
            }
        }
        BlockPos feet = enter ? world(gate.back()).north(3).above() : world(gate.front()).south(3).above();
        if (move(player, feet, enter) && enter) player.displayClientMessage(text("arrive." + gate.name()), false);
    }

    private static boolean move(ServerPlayer player, BlockPos feet, boolean north) {
        var level = player.serverLevel();
        // The stopped-clock lift can end several chunks away. Check the actual destination, also in mixed saves.
        level.getChunkAt(feet);
        if (!LandmarkBlocks.contains(level.getBlockState(feet.below())) || !level.getWorldBorder().isWithinBounds(feet)
                || !level.noCollision(new AABB(feet.getX()+.2, feet.getY(), feet.getZ()+.2,
                        feet.getX()+.8, feet.getY()+1.9, feet.getZ()+.8))) {
            player.displayClientMessage(text("blocked"), false);
            return false;
        }
        player.stopRiding();
        player.teleportTo(level, feet.getX()+.5, feet.getY(), feet.getZ()+.5, north ? 180 : 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        RUNS.remove(player);
        return true;
    }

    private static void activate(ServerPlayer player, BlockPos pos, Key key) {
        var puzzle = ScarletPuzzle.of(key.puzzle());
        if (!admitted(player, puzzle.tier)) return;
        if (puzzle == ScarletPuzzle.GEAR && !player.onGround()) {
            player.displayClientMessage(text("hint.gear"), true);
            return;
        }
        var data = progress(player);
        int old = data.getInt(puzzle.id);
        int next = puzzle.activate(old, key.value());
        data.putInt(puzzle.id, next);
        if (puzzle.solved(next)) {
            player.displayClientMessage(text("clear." + puzzle.id), false);
        } else if (next == 0 || next < old) {
            player.displayClientMessage(text("retry", text("hint." + puzzle.id)), false);
        } else {
            player.displayClientMessage(text("progress", puzzle.count(next), puzzle.total()), true);
        }
        if (next > old) player.serverLevel().sendParticles(ParticleTypes.END_ROD, pos.getX()+.5, pos.getY()+1.15,
                pos.getZ()+.5, 12, .35, .35, .35, .035);
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        BlockPos pos = player.blockPosition();
        if (!player.isAlive() || player.isSpectator() || !inBounds(player.level(), pos)) {
            RUNS.remove(player);
            return;
        }
        BlockPos p = pos.subtract(ORIGIN);
        if (Math.abs(p.getX()) < 10 && p.getZ() > -17 && p.getZ() < 23 && p.getY() >= -79 && p.getY() < -72
                && protects(player.level(), pos)) {
            rays(player);
        } else RUNS.remove(player);
        if (player.tickCount % 40 == 0 && protects(player.level(), pos)) hint(player, pos);
    }

    private static void hint(ServerPlayer player, BlockPos pos) {
        for (var entry : KEYS.entrySet()) {
            if (!entry.getKey().closerThan(pos, 6)) continue;
            var key = entry.getValue();
            String label = key.puzzle().equals("elements") ? "element." + key.value() : "hint." + key.puzzle();
            player.displayClientMessage(text("use", text(label)), true);
            return;
        }
        for (var gate : PLAN.gates()) {
            boolean front = pos.getZ() > world(gate.front()).getZ() && world(gate.front()).closerThan(pos, 10);
            boolean back = pos.getZ() < world(gate.back()).getZ() && world(gate.back()).closerThan(pos, 10);
            if (!front && !back) continue;
            player.displayClientMessage(front ? text("gate", text("gate." + gate.name()), gate.tier()) : text("return"), true);
            return;
        }
    }

    private static void rays(ServerPlayer player) {
        var data = progress(player);
        if (data.getInt("beam") == 1) return;
        Point feet = new Point(player.getX()-ORIGIN.getX(), player.getY()-ORIGIN.getY(), player.getZ()-ORIGIN.getZ());
        var run = RUNS.computeIfAbsent(player, ignored -> new ScarletRays.Run());
        switch (run.step(feet, player.getBbWidth()/2, player.getBbHeight())) {
            case RETRY -> {
                move(player, ORIGIN.offset(0, -79, 20), true);
                player.displayClientMessage(text("hint.beam"), true);
            }
            case CLEAR -> {
                data.putInt("beam", 1);
                RUNS.remove(player);
                player.displayClientMessage(text("clear.beam"), false);
            }
            case MOVING -> {}
        }
    }
}
