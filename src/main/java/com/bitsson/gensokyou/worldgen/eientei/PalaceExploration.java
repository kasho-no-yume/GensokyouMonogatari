package com.bitsson.gensokyou.worldgen.eientei;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.registry.LandmarkBlocks;
import com.bitsson.gensokyou.registry.MechanismBlocks;
import com.bitsson.gensokyou.spirit.grace.GraceService;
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

import static com.bitsson.gensokyou.worldgen.eientei.Eientei.*;
import static com.bitsson.gensokyou.worldgen.eientei.PalacePuzzle.*;

/** Per-visitor puzzle state. No blocks move when a visitor opens a seal or rewinds a trial. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class PalaceExploration {
    private static final String SAVE = "gensokyou:eientei";
    private static final Map<BlockPos, Key> KEYS = new HashMap<>();
    private static final Map<BlockPos, Gate> SEALS = new HashMap<>();
    private static final Map<ServerPlayer, PalacePassage.Run> RUNS = new WeakHashMap<>();

    static {
        for (Key k : PLAN.keys()) KEYS.put(ORIGIN.offset(k.x(), k.y(), k.z()), k);
        for (Gate g : PLAN.gates()) {
            for (int[] side : new int[][]{g.front(), g.back()}) {
                for (int h = 1; h <= 5; h++) {
                    int w = 2-Math.abs(3-h);
                    for (int x = -w; x <= w; x++) SEALS.put(world(side).offset(x, h, 0), g);
                }
            }
        }
    }

    private PalaceExploration() {}

    private static Component text(String id, Object... args) {
        return Component.translatable("message.gensokyou.eientei." + id, args);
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
        if (!inBounds(event.getLevel(), pos) || event.getEntity().isSpectator()) return;
        Key key = KEYS.get(pos);
        Gate gate = SEALS.get(pos);
        if (key == null && gate == null) return;
        var expected = key == null ? MechanismBlocks.EIENTEI_SEAL.get() : MechanismBlocks.eienteiKey(key.puzzle());
        if (!event.getLevel().getBlockState(pos).is(expected)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (key != null) {
            activate(player, pos, key);
            return;
        }
        boolean enter = player.getZ() > pos.getZ()+.5;
        BlockPos side = world(enter ? gate.front() : gate.back());
        if (side.getZ() != pos.getZ() || Math.abs(side.getX()-pos.getX()) > 2) return;
        var data = progress(player);
        PalacePuzzle puzzle = of(gate.requires());
        // The courtyard is reachable by flight; its north face isn't a shortcut into the trap hall.
        if (enter || gate.name().equals("courtyard")) {
            if (!admitted(player, gate.tier())) return;
            if (!puzzle.solved(data.getInt(puzzle.id))) {
                player.displayClientMessage(text("hint." + puzzle.id), false);
                return;
            }
        }
        BlockPos feet = enter ? world(gate.back()).north(3).above() : world(gate.front()).south(3).above();
        if (!move(player, feet, enter) || !enter) return;
        if (gate.name().equals("eirin")) data.putInt(EIRIN.id, 1);
        player.displayClientMessage(text("arrive." + gate.name()), false);
    }

    private static boolean move(ServerPlayer player, BlockPos pos, boolean north) {
        var level = player.serverLevel();
        level.getChunkAt(pos);
        if (!LandmarkBlocks.contains(level.getBlockState(pos.below())) || !level.getWorldBorder().isWithinBounds(pos)
                || !level.noCollision(new AABB(pos.getX()+.2, pos.getY(), pos.getZ()+.2,
                        pos.getX()+.8, pos.getY()+1.9, pos.getZ()+.8))) {
            player.displayClientMessage(text("blocked"), false);
            return false;
        }
        player.stopRiding();
        player.teleportTo(level, pos.getX()+.5, pos.getY(), pos.getZ()+.5, north ? 180 : 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        RUNS.remove(player);
        return true;
    }

    private static Component dials(PalacePuzzle puzzle, int state) {
        if (puzzle == MEDICINE) {
            return text("doses", puzzle.dial(state, 0), puzzle.dial(state, 1), puzzle.dial(state, 2),
                    puzzle.dial(state, 3), puzzle.dial(state, 4));
        }
        return text("phases", text("moon." + puzzle.dial(state, 0)), text("moon." + puzzle.dial(state, 1)),
                text("moon." + puzzle.dial(state, 2)));
    }

    private static void activate(ServerPlayer player, BlockPos pos, Key key) {
        var puzzle = of(key.puzzle());
        if (!admitted(player, puzzle.tier)) return;
        var data = progress(player);
        int old = data.getInt(puzzle.id);
        int next = puzzle.activate(old, key.value());
        if (puzzle.solved(next)) {
            player.displayClientMessage(text("clear." + puzzle.id), false);
        } else if (puzzle == STARS || puzzle == MEDICINE) {
            player.displayClientMessage(dials(puzzle, next), true);
        } else if (next == 0) {
            if (puzzle.tier == 5) {
                Gate entry = PLAN.gates().stream().filter(g -> g.name().equals(puzzle == BOWL ? "stillness" : puzzle.id))
                        .findFirst().orElseThrow();
                move(player, world(entry.back()).north(3).above(), true);
            }
            player.displayClientMessage(text("retry", text("hint." + puzzle.id)), false);
        } else {
            player.displayClientMessage(text("progress", puzzle.count(next), puzzle.total()), true);
        }
        data.putInt(puzzle.id, next);
        if (next != old && next != 0) {
            player.serverLevel().sendParticles(ParticleTypes.END_ROD, pos.getX()+.5, pos.getY()+1.25,
                    pos.getZ()+.5, 12, .4, .4, .4, .035);
        }
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var pos = player.blockPosition();
        if (!player.isAlive() || player.isSpectator() || !inBounds(player.level(), pos)) {
            RUNS.remove(player);
            return;
        }
        int x = Math.abs(pos.getX()-ORIGIN.getX()), z = pos.getZ()-ORIGIN.getZ(), y = pos.getY()-ORIGIN.getY();
        PalacePassage passage = null;
        if (x < 36 && z > 128 && z < 158 && y > 0 && y < 13) passage = PalacePassage.EARS;
        if (x < 30 && z > 30 && z < 90 && y > -32 && y < -6) passage = PalacePassage.ROBE;
        if (passage != null && protects(player.level(), pos)) {
            cross(player, passage);
        } else RUNS.remove(player);
        if (player.tickCount%40 == 0 && protects(player.level(), pos)) hint(player, player.blockPosition());
    }

    private static void cross(ServerPlayer player, PalacePassage passage) {
        var data = progress(player);
        var puzzle = passage == PalacePassage.EARS ? EARS : ROBE;
        if (puzzle.solved(data.getInt(puzzle.id))) return;
        var run = RUNS.get(player);
        if (run == null || run.passage != passage) {
            run = new PalacePassage.Run(passage);
            RUNS.put(player, run);
        }
        int stage = run.step(player.getX()-ORIGIN.getX(), player.getZ()-ORIGIN.getZ(),
                player.getBbWidth()/2, player.level().getGameTime());
        if (stage < 0) {
            move(player, ORIGIN.offset(0, puzzle == EARS ? 1 : -31, passage.start), true);
            player.displayClientMessage(text("retry", text("hint." + puzzle.id)), false);
        } else if (puzzle.solved(stage)) {
            data.putInt(puzzle.id, stage);
            RUNS.remove(player);
            player.displayClientMessage(text("clear." + puzzle.id), false);
        }
    }

    private static void hint(ServerPlayer player, BlockPos pos) {
        for (var entry : KEYS.entrySet()) {
            if (!entry.getKey().closerThan(pos, 6)) continue;
            Key key = entry.getValue();
            PalacePuzzle puzzle = of(key.puzzle());
            int state = progress(player).getInt(puzzle.id);
            Component hint = text("hint." + puzzle.id);
            if (puzzle == MEDICINE) hint = text("flask", text("element." + key.value()), dials(puzzle, state));
            if (puzzle == STARS) hint = dials(puzzle, state);
            player.displayClientMessage(puzzle.solved(state) ? text("clear." + puzzle.id) : text("use", hint), true);
            return;
        }
        for (Gate gate : PLAN.gates()) {
            BlockPos a = world(gate.front()), b = world(gate.back());
            if (pos.getZ() > a.getZ() && a.closerThan(pos, 9)) {
                player.displayClientMessage(text("seal", text("gate." + gate.name()), gate.tier()), true);
                return;
            }
            if (pos.getZ() < b.getZ() && b.closerThan(pos, 7)) {
                player.displayClientMessage(text("return"), true);
                return;
            }
        }
        if (SOUTH_GATE.closerThan(pos, 17)) player.displayClientMessage(text("hint.compass"), true);
    }
}
