package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.ClientForestColors;
import com.bitsson.gensokyou.client.ClientInverseRain;
import com.bitsson.gensokyou.client.SpiritPowerClientState;
import com.bitsson.gensokyou.spirit.ModAttachments;
import com.bitsson.gensokyou.spirit.SpiritPowerData;
import com.bitsson.gensokyou.spirit.grace.GraceFlight;
import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import com.bitsson.gensokyou.worldgen.forest.InverseRainSteps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.bitsson.gensokyou.worldgen.forest.InverseRainWell.*;

/** Disposable survival worlds. During a run only drive the local player's motion, never write progress. */
final class InverseRainWellProbe {
    private static final BlockPos MISSING = new BlockPos(-5, 38, -8), MARKER = new BlockPos(10, 51, 0);
    private static final List<Vec3> WEAVE = List.of(new Vec3(2, 42, .5), new Vec3(2, 54, .5), new Vec3(-1, 54, .5),
            new Vec3(-1, 65, .5), new Vec3(6.5, 65, .5));
    private static List<BlockPos> route;
    private static final Set<Integer> pauses = new HashSet<>();
    private static int direct, waypoint, walk;
    private static long epoch;
    private static float health;

    private InverseRainWellProbe() {}

    private static void check(boolean ok, String error) { if (!ok) throw new AssertionError(error); }

    static boolean finished(String phase, int step) {
        return step == switch (phase) {
            case "wellReload" -> 4;
            case "wellRevisit" -> 3;
            case "wellFlight" -> 13;
            default -> 15;
        };
    }

    static boolean ready(Minecraft mc, BlockPos origin, int step, int ticks, String phase) {
        var view = ClientInverseRain.view().orElse(null);
        if (view == null || ticks < (step == 2 ? 180 : 6)) return false;
        var player = mc.player;
        var at = player.position().subtract(Vec3.atLowerCornerOf(origin));
        var trial = view.trial();
        boolean flight = phase.equals("wellFlight");
        if (ticks == 6 || ticks % 100 == 0) Gensokyou.LOGGER.info("INVERSE_RAIN_WELL step={} client={} at={} trial={} walk={} flying={}",
                step, ticks, at, trial, walk, player.getAbilities().flying);
        if (step == 2) {
            mc.options.particles().set(ParticleStatus.MINIMAL);
            mc.getToasts().clear();
            check(!trial.active(), "Restored a running clock");
            check(view.personal().crossed() == phase.equals("wellRevisit"), "Wrong personal state on login");
            if (phase.equals("wellReload")) check(player.blockPosition().equals(origin.offset(FIRST)), "Saved away from first rest");
            return true;
        }
        if (phase.equals("wellReload")) {
            check(!player.getAbilities().flying && SpiritPowerClientState.temper() == 0, "Walker took flight");
            if (view.personal().crossed()) {
                check(!trial.active(), "Clock left running at flower");
                shot(mc, "walk");
                return true;
            }
            check(trial.active(), "Walk broke at " + at);
            walk(mc, trial);
            return false;
        }
        check(!view.personal().crossed() || flight && step == 12, "Premature crossing");
        switch (step) {
            case 3, 6 -> {
                if (!(mc.hitResult instanceof BlockHitResult hit) || !hit.getBlockPos().equals(origin.offset(RETURN).below())) return false;
                check(!trial.active(), "Direct crown arrival started the trial");
                shot(mc, step == 3 ? "outlet" : "well-return");
                check(mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit).consumesAction(), "Unhandled outlet");
            }
            case 4 -> { return player.blockPosition().equals(origin.offset(0, 1, 12)); }
            case 5 -> {
                if (!view.shared().joined() || ticks < 32) return false;
                for (var entry : InverseRainSteps.CELLS.entrySet()) {
                    var p = origin.offset(entry.getKey());
                    var cell = entry.getValue();
                    check(mc.level.getBlockState(p).equals(cell.state()) && ClientForestColors.colorAt(p.getX(), p.getY(), p.getZ(),
                            Gensokyou.id(cell.block())) == cell.tint(), "Missing or untinted shelf " + entry.getKey());
                }
                shot(mc, "confluence");
            }
            case 7 -> { return trial.active() && player.blockPosition().equals(origin.offset(ENTRY)); }
            case 8 -> check(!trial.active(), "Short teleport retained attempt");
            case 9 -> {
                if (!trial.active() || !player.getAbilities().flying || ticks < 12) return false;
                check(SpiritPowerClientState.flightInertia() != flight, "Inertia toggle");
                epoch = trial.epoch();
                player.setDeltaMovement(.12, 0, 0);
                shot(mc, "well-warning");
            }
            case 10 -> {
                check((Math.abs(player.getDeltaMovement().x) > .001) != flight, "Wrong release drift");
                Gensokyou.LOGGER.info("INVERSE_RAIN_WELL inertia={} releaseVelocity={}", !flight, player.getDeltaMovement());
            }
            case 11 -> {
                check(trial.epoch() == epoch, "Flight discontinuity");
                if (flight && trial.tick(mc.level.getGameTime()) < WARNING + 2) {
                    fly(mc, at, new Vec3(-1, 28, .5));
                    return false;
                }
                if (!fly(mc, at, new Vec3(flight ? -1 : .5, 42, .5)) || trial.passed() != 1 || trial.tick(mc.level.getGameTime()) < WARNING + 5)
                    return false;
                shot(mc, "well-live");
            }
            case 12 -> {
                if (flight) {
                    check(view.personal().crossed() || trial.epoch() == epoch, "Missed flight opening " + waypoint);
                    if (waypoint < WEAVE.size() && fly(mc, at, WEAVE.get(waypoint))) waypoint++;
                    if (!view.personal().crossed()) return false;
                    check(mc.level.getGameTime() - epoch < WARNING + LIVE, "Missed live window");
                    shot(mc, "flight");
                } else {
                    if (trial.epoch() == epoch) {
                        fly(mc, at, new Vec3(.5, 54, .5));
                        return false;
                    }
                    if (!player.blockPosition().equals(origin.offset(FIRST))) return false;
                    check(player.getDeltaMovement().lengthSqr() < .01 && !mc.level.noCollision(player, player.getBoundingBox().move(0, -.02, 0)),
                            "Momentum or missing support at the first rest");
                    check(trial.passed() == 1 && trial.tick(mc.level.getGameTime()) < WARNING, "Bad retry " + trial);
                    epoch = trial.epoch();
                    shot(mc, "retry");
                }
            }
            case 13 -> {
                if (SpiritPowerClientState.temper() != 1 || !player.getAbilities().mayfly) return false;
                if (at.y < FIRST.getY() + .5) {
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    player.setDeltaMovement(0, .6, 0);
                    return false;
                }
            }
            case 14 -> {
                if (ticks == 6) {
                    check(player.getAbilities().flying && at.y > 38.5, "Zero-cost tier 1 could not hover");
                    player.getAbilities().flying = false;
                    player.onUpdateAbilities();
                }
                if (ticks < 24) return false;
                check(!player.getAbilities().flying && player.onGround(), "Failed to touch down");
                check(trial.epoch() == epoch && trial.passed() == 1 && player.blockPosition().equals(origin.offset(FIRST)), "Lost low-spirit rest");
            }
            default -> throw new AssertionError(step);
        }
        return true;
    }

    private static boolean fly(Minecraft mc, Vec3 at, Vec3 target) {
        var delta = target.subtract(at);
        mc.player.setDeltaMovement(delta.length() > 6 ? delta.normalize().scale(6) : delta);
        return delta.length() < .04;
    }

    private static void walk(Minecraft mc, Trial trial) {
        var player = mc.player;
        if (walk >= route.size()) return;
        var next = route.get(walk);
        var delta = Vec3.atBottomCenterOf(next).subtract(player.position());
        if (delta.horizontalDistance() < .06 && delta.y <= .51) {
            walk++;
            player.setDeltaMovement(0, player.getDeltaMovement().y, 0);
            return;
        }
        int tick = trial.tick(mc.level.getGameTime());
        // Wait one tread back, then commit to the entire strip rather than stopping inside it.
        if (pauses.contains(walk) && tick < WARNING + LIVE + 2) {
            player.setDeltaMovement(0, player.getDeltaMovement().y, 0);
            return;
        }
        pauses.remove(walk);
        if (delta.y > .6 && player.onGround()) player.jumpFromGround();
        var speed = delta.horizontalDistance() > .22 ? delta.normalize().scale(.22) : delta;
        player.setDeltaMovement(speed.x, player.getDeltaMovement().y, speed.z);
    }

    private static void shot(Minecraft mc, String name) {
        mc.getToasts().clear();
        Screenshot.grab(mc.gameDirectory, "inverse-rain-" + name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private static void move(ServerPlayer player, BlockPos pos, float pitch) {
        player.teleportTo(player.serverLevel(), pos.getX() + .5, pos.getY(), pos.getZ() + .5, 180, pitch);
        player.resetFallDistance();
    }

    private static List<BlockPos> route(ServerLevel level, BlockPos origin) {
        var path = new ArrayList<BlockPos>();
        for (int i = 0; i < LANDINGS.size(); i++) {
            var end = i == 2 ? EXIT : LANDINGS.get(i + 1);
            path.addAll(InverseRainChecks.route(level, origin, LANDINGS.get(i), end));
        }
        return path;
    }

    static void advance(ServerLevel level, ServerPlayer player, BlockPos origin, int step, String phase) {
        var site = ForestSites.expedition(level).orElseThrow();
        var anchors = ForestSites.inverseRainAnchors(level).orElseThrow();
        boolean crossed = site.progress().personal(player.getUUID()).crossed();
        Gensokyou.LOGGER.info("INVERSE_RAIN_WELL server step={} tick={} crossed={} hp={} current={} feet={}", step,
                level.getGameTime(), crossed, player.getHealth(), ModAttachments.get(player).current(), player.blockPosition().subtract(origin));
        if (phase.equals("wellRevisit")) {
            check(crossed && site.progress().shared().joined(), "Lost crossing after restart");
            return;
        }
        if (phase.equals("wellReload")) {
            if (step == 2) {
                check(!crossed && level.getBlockState(origin.offset(MISSING)).equals(InverseRainSteps.CELLS.get(MISSING).state())
                        && level.getBlockState(origin.offset(MARKER)).is(Blocks.GOLD_BLOCK), "Shelf reload");
                route = route(level, origin);
                for (var veil : VEILS) for (int i = 0; i < route.size(); i++) {
                    var p = route.get(i).subtract(origin);
                    if (veil.intersects(new AABB(p).expandTowards(0, 2, 0))) {
                        pauses.add(i - 1);
                        break;
                    }
                }
                Gensokyou.LOGGER.info("INVERSE_RAIN_WELL pause before strips at {}", pauses);
                check(pauses.size() == 3, "Missing a foot crossing");
                ModAttachments.set(player, SpiritPowerData.initial());
                GraceFlight.revoke(player);
                move(player, origin.offset(ENTRY), 0);
            } else check(crossed && walk > 50, "Walker credit");
            return;
        }
        switch (step) {
            case 2 -> {
                direct = route(level, origin).size();
                for (var p : InverseRainSteps.CELLS.keySet()) check(level.isEmptyBlock(origin.offset(p)), "Early shelf " + p);
                player.setGameMode(GameType.SURVIVAL);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 3));
                player.inventoryMenu.broadcastChanges();
                move(player, origin.offset(RETURN), 90);
            }
            case 4 -> {
                for (var key : List.of("gate_1", "gate_0", "gate_1", "bridge_calibration", "telescope")) {
                    move(player, origin.offset(anchors.feet().get(key)), 0);
                    var pos = origin.offset(anchors.interact().get(key));
                    check(key.startsWith("gate") ? site.turn(player, pos, false) : site.calibrate(player, pos), "Control " + key);
                }
                move(player, origin.offset(anchors.feet().get("heart")), -46);
            }
            case 5 -> {
                var path = route(level, origin);
                var cells = InverseRainSteps.CELLS.keySet();
                check(path.size() < direct && path.stream().anyMatch(p -> p.getY() < origin.getY() + 50 && cells.contains(p.below().subtract(origin)))
                        && path.stream().anyMatch(p -> p.getY() > origin.getY() + 50 && cells.contains(p.below().subtract(origin))), "Ineffective shortcut");
                check(!level.getBlockCollisions(null, anchors.volumes().get("flight").move(origin)).iterator().hasNext(), "Blocked shaft");
                for (var veil : VEILS) check(level.noCollision(veil.move(origin)), "Veil blocked " + veil);
                Gensokyou.LOGGER.info("INVERSE_RAIN_WELL route={} -> {} cells={} flight=clear", direct, path.size(), cells.size());
                move(player, origin.offset(RETURN), 90);
            }
            case 7 -> {
                check(player.getMainHandItem().getCount() == 3, "Outlet placed held block");
                move(player, origin.offset(8, 33, -10), 0);
            }
            case 8 -> {
                ModAttachments.set(player, SpiritPowerData.initial().withLedgerTier(5, 10000, 0).withTemper(5)
                        .withCurrent(10000).withFlightInertia(!phase.equals("wellFlight")));
                GraceFlight.applyPermission(player);
                move(player, origin.above(28), -70);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                health = player.getHealth();
            }
            case 12 -> {
                if (phase.equals("wellFlight")) check(crossed && player.getHealth() == health, "Flight credit");
                else {
                    check(player.getHealth() < health, "Live curtain missed");
                    ModAttachments.set(player, SpiritPowerData.initial().withLedgerTier(1, 10000, 0).withTemper(1));
                    GraceFlight.applyPermission(player);
                }
            }
            case 13 -> {
                ModAttachments.set(player, ModAttachments.get(player).withCurrent(0));
                check(player.getAbilities().flying && ModAttachments.get(player).current() == 0, "Zero spirit flight");
            }
            case 14 -> {
                check(!player.getAbilities().flying && !crossed, "Flight still active");
                level.setBlock(origin.offset(MISSING), Blocks.AIR.defaultBlockState(), 18);
                level.setBlock(origin.offset(MARKER), Blocks.GOLD_BLOCK.defaultBlockState(), 18);
            }
            default -> {}
        }
    }
}
