package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.ClientForestColors;
import com.bitsson.gensokyou.client.ClientInverseRain;
import com.bitsson.gensokyou.entity.SphereDanmaku;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import com.bitsson.gensokyou.worldgen.forest.InverseRainSweep;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeGuardEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Survival clicks and real entity-section unloads in the disposable station worlds. */
final class InverseRainStationProbe {
    private static UUID nearId, far;
    private static float health, farHealth;
    private static long epoch;
    private static CompletableFuture<Boolean> gone;
    private InverseRainStationProbe() {}

    private static void check(boolean ok, String error) { if (!ok) throw new AssertionError(error); }

    static boolean ready(Minecraft mc, BlockPos origin, int step, int ticks, String phase) {
        if (ticks < (step == 2 ? 180 : 10)) return false;
        var view = ClientInverseRain.view().orElse(null);
        if (step == 9 && phase.equals("station")) {
            if (view != null || ticks % 20 != 0 || gone != null && !gone.isDone()) return false;
            if (gone != null && gone.join()) return true;
            var server = mc.getSingleplayerServer();
            gone = server.submit(() -> {
                var level = server.getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION);
                var tree = ForestSites.placement(level, "tree").orElseThrow();
                for (int x = tree.minX() >> 4; x <= tree.maxX() >> 4; x++) for (int z = tree.minZ() >> 4; z <= tree.maxZ() >> 4; z++)
                    if (level.getChunkSource().getChunkNow(x, z) != null) return false;
                return level.getEntity(far) == null;
            });
            return false;
        }
        if (view == null) return false;
        var controls = view.station();
        if (step == 2) {
            mc.options.particles().set(ParticleStatus.MINIMAL);
            mc.getToasts().clear();
        }
        if (step >= 3 && step <= 6) {
            long age = mc.level.getGameTime() - view.sweepEpoch();
            if (view.sweepEpoch() < 0 || age < switch (step) { case 3 -> 25; case 4 -> 69; case 5 -> 105; default -> 211; }) return false;
            if (step != 5) shot(mc, step == 3 ? "warning" : step == 4 ? "sweep" : "sky");
        }
        if (step == 7 || step == 11 || step == 13 || step == 15 || step == 17) {
            var pos = origin.offset(step == 11 ? controls.lens() : step == 13 ? controls.archive() : controls.bridge());
            if (!(mc.hitResult instanceof BlockHitResult hit) || !hit.getBlockPos().equals(pos)) return false;
            if (step == 7 || step == 13) {
                mc.getToasts().clear();
                shot(mc, step == 7 ? "calibrate" : "archive");
            }
            if (step >= 15) mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player,
                    ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY));
            check(mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit).consumesAction(), "Unhandled control " + pos);
            if (step == 13) mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
            if (step >= 15) mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player,
                    ServerboundPlayerCommandPacket.Action.RELEASE_SHIFT_KEY));
        }
        if (step == 8) {
            if (ticks < 48) return false; // let the near guard get one unobstructed shot
            check(view.shared().calibrated() == 1 && mc.player.getMainHandItem().getCount() == 3, "Held calibration");
            var mark = origin.offset(controls.bridge()).above();
            check(ClientForestColors.colorAt(mark.getX(), mark.getY(), mark.getZ(), Gensokyou.id("inverse_rain_echo")) == 0xFFFFEE86,
                    "Calibration mark inactive");
        }
        if (step == 12 && phase.equals("station") && ticks < 34) return false;
        if (step == 14) {
            check(view.personal().recordClaimed() && view.shared().gold() && view.sweepEpoch() == -1, "Archive view " + view);
            var lamp = origin.offset(32, 28, 9);
            check(ClientForestColors.colorAt(lamp.getX(), lamp.getY(), lamp.getZ(), Gensokyou.id("inverse_rain_signal")) == 0xFFFFF39A,
                    "Bridge beacon inactive");
            if (phase.equals("station")) {
                mc.player.setXRot(77);
                if (ticks < 55 || MapItem.getSavedData(mc.player.getMainHandItem(), mc.level) == null) return false;
                shot(mc, "chart");
            }
        }
        if (step == 18) shot(mc, "return");
        return true;
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, "inverse-rain-" + name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private static void move(ServerPlayer player, BlockPos pos, float yaw, float pitch) {
        player.teleportTo(player.serverLevel(), pos.getX() + .5, pos.getY(), pos.getZ() + .5, yaw, pitch);
    }

    private static void verifyMap(ServerLevel level, ItemStack chart) {
        var map = MapItem.getSavedData(chart, level);
        check(chart.is(Items.FILLED_MAP) && map != null && map.locked && map.colors.length == 16384, "Missing locked section");
        check(map.colors[(109 + 7) * 128 + 64 - 26] == MapColor.COLOR_LIGHT_BLUE.getPackedId(MapColor.Brightness.HIGH)
                && map.colors[(109 - 27) * 128 + 64 + 39] == MapColor.GOLD.getPackedId(MapColor.Brightness.HIGH)
                && map.colors[(109 - 64) * 128 + 64 + 16] == MapColor.COLOR_PINK.getPackedId(MapColor.Brightness.HIGH), "Section orientation");
    }

    static void advance(ServerLevel level, ServerPlayer player, BlockPos origin, int step, String phase) {
        var site = ForestSites.expedition(level).orElseThrow();
        var progress = site.progress();
        var anchors = ForestSites.inverseRainAnchors(level).orElseThrow();
        var region = anchors.volumes().get("station").move(origin);
        var bridge = origin.offset(anchors.feet().get("bridge_calibration"));
        var archive = origin.offset(anchors.interact().get("archive"));
        var landing = origin.offset(anchors.feet().get("trial_entry"));
        boolean peaceful = phase.equals("stationPeace");
        var server = level.getServer();
        Gensokyou.LOGGER.info("INVERSE_RAIN_STATION step={} tick={} epoch={} shared={} far={}", step, level.getGameTime(),
                site.encounter().epoch(), progress.shared(), progress.guard(1));
        switch (step) {
            case 2 -> {
                if (phase.equals("stationReload")) {
                    check(progress.shared().gold() && progress.shared().cleared() == 3 && progress.personal(player.getUUID()).recordClaimed(), "Lost ledger");
                    verifyMap(level, player.getMainHandItem());
                    move(player, origin.offset(anchors.feet().get("archive")), -90, 4);
                    check(!site.claimRecord(player, archive), "Duplicate after restart");
                    return;
                }
                check(!site.calibrate(player, origin.offset(anchors.interact().get("telescope"))), "Remote calibration");
                for (var lane : InverseRainSweep.values()) for (int t = 0; t < InverseRainSweep.LIVE; t++) {
                    var beam = lane.beam(level, origin, InverseRainSweep.WARNING + t);
                    check(Math.abs(beam.maxZ - lane.south) < .001 && level.noCollision(beam.move(origin)), "Occluded lane " + lane + beam);
                }
                var cover = origin.offset(23, 24, 10);
                level.setBlock(cover, Blocks.DARK_OAK_WOOD.defaultBlockState(), 18);
                check(Math.abs(InverseRainSweep.BRIDGE.beam(level, origin, 80).maxZ - 10) < .001, "Beam crossed cover");
                level.setBlock(cover, Blocks.AIR.defaultBlockState(), 18);
                // Isolate sweep damage from guard shots while standing in the middle of the bridge.
                for (int z = 9; z <= 11; z++) level.setBlock(origin.offset(28, 26, z), Blocks.DARK_OAK_WOOD.defaultBlockState(), 18);
                server.setDifficulty(Difficulty.NORMAL, true);
                player.setGameMode(GameType.SURVIVAL);
                move(player, cover, -90, 14);
                health = player.getHealth();
            }
            case 3 -> {
                epoch = site.encounter().epoch();
                nearId = progress.guard(0);
                far = progress.guard(1);
                check(epoch >= 0 && far != null && nearId != null && level.getEntitiesOfClass(TreeGuardEntity.class, region).size() == 2,
                        "Missing pair");
                check(player.getHealth() == health, "Warning dealt damage");
                if (peaceful) level.getEntity(nearId).discard();
            }
            case 4 -> {
                check(player.getHealth() == health, "Early hit");
                check(nearId.equals(progress.guard(0)) != peaceful && far.equals(progress.guard(1))
                        && level.getEntitiesOfClass(TreeGuardEntity.class, region).size() == 2, "Guard reconciliation");
            }
            case 5 -> {
                check(player.getHealth() < health, "Live beam missed");
                for (int z = 9; z <= 11; z++) level.setBlock(origin.offset(28, 26, z), Blocks.AIR.defaultBlockState(), 18);
                var near = (TreeGuardEntity) level.getEntity(progress.guard(0));
                move(player, bridge, 0, 4);
                check(near.hasLineOfSight(player), "Open sightline");
                move(player, origin.offset(35, 26, 7), 0, -27);
                check(!near.hasLineOfSight(player), "Sight through the station pillar");
                health = player.getHealth();
            }
            case 6 -> {
                check(player.getHealth() >= health, "Hit behind cover");
                move(player, bridge, 0, 4);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 3));
                player.inventoryMenu.broadcastChanges();
            }
            case 8 -> {
                var hit = player.getLastDamageSource();
                check(hit != null && hit.getEntity() == level.getEntity(progress.guard(0)), "No shot from the near post: " + hit);
                check(level.getBlockState(origin.offset(32, 27, 11)).isAir(), "Placed held block");
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                if (peaceful) server.setDifficulty(Difficulty.PEACEFUL, true);
                else {
                    level.getEntity(progress.guard(0)).kill();
                    var guard = (TreeGuardEntity) level.getEntity(far);
                    guard.hurt(level.damageSources().playerAttack(player), 3);
                    farHealth = guard.getHealth();
                    check(farHealth < guard.getMaxHealth() && progress.shared().cleared() == 1, "Combat ledger");
                    ForestVersionProbe.travel(player, "gensokyo magic_forest marisa");
                }
            }
            case 9 -> {
                check(site.encounter().epoch() == -1 && !progress.shared().gold(), "Active while absent");
                if (peaceful) check(progress.guard(0) == null && progress.guard(1) == null
                        && level.getEntitiesOfClass(TreeGuardEntity.class, region).isEmpty(), "Guards after Peaceful");
                else {
                    check(far.equals(progress.guard(1)), "Replaced absent guard");
                    Gensokyou.LOGGER.info("INVERSE_RAIN_STATION remoteChunks=0 reserved={} health={}", far, farHealth);
                    ForestVersionProbe.travel(player, "gensokyo magic_forest tree");
                }
            }
            case 10 -> move(player, origin.offset(anchors.feet().get("telescope")), 0, 4);
            case 11 -> {
                if (!peaceful) {
                    check(site.encounter().epoch() > epoch && level.getGameTime() - site.encounter().epoch() < InverseRainSweep.WARNING, "Stale sweep");
                    // A death animation saved on departure can finish after the chunk comes back.
                    check(level.getEntitiesOfClass(TreeGuardEntity.class, region, TreeGuardEntity::isAlive).size() == 1
                            && level.getEntity(far) instanceof TreeGuardEntity guard && guard.getHealth() == farHealth, "Guard recovery");
                }
            }
            case 12 -> {
                check(progress.shared().calibrated() == 3 && progress.shared().gold() == peaceful, "Wrong gold latch");
                if (!peaceful) check(!level.getEntitiesOfClass(SphereDanmaku.class, region, shot -> shot.getOwner() == level.getEntity(far)).isEmpty(),
                        "Far post did not fire across the lens");
                move(player, origin.offset(anchors.feet().get("archive")), -90, 4);
                if (peaceful) server.setDifficulty(Difficulty.NORMAL, true);
                else {
                    check(!site.claimRecord(player, archive), "Archive opened before combat ended");
                    level.getEntity(far).kill();
                }
                player.getInventory().clearContent();
                if (peaceful) for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
                player.inventoryMenu.broadcastChanges();
            }
            case 13 -> check(level.getEntitiesOfClass(SphereDanmaku.class, region).isEmpty(), "Shot survived gold");
            case 14 -> {
                check(!site.claimRecord(player, archive) && progress.shared().cleared() == (peaceful ? 0 : 3), "Record replay");
                var drops = level.getEntitiesOfClass(ItemEntity.class, region, e -> e.getItem().is(Items.FILLED_MAP));
                if (peaceful) {
                    check(drops.size() == 1 && player.getUUID().equals(drops.getFirst().getTarget()), "Full inventory delivery");
                    verifyMap(level, drops.getFirst().getItem());
                } else {
                    check(drops.isEmpty() && player.getInventory().countItem(Items.FILLED_MAP) == 1, "Chart count");
                    verifyMap(level, player.getMainHandItem());
                }
                level.setBlock(landing, Blocks.STONE.defaultBlockState(), 18);
                move(player, bridge, 0, 4);
            }
            case 16 -> {
                check(player.blockPosition().equals(bridge), "Unsafe landing");
                level.setBlock(landing, Blocks.AIR.defaultBlockState(), 18);
            }
            case 18 -> check(player.blockPosition().equals(landing) && !progress.personal(player.getUUID()).crossed()
                    && !progress.shared().blue() && progress.shared().gold() && level.getEntitiesOfClass(TreeGuardEntity.class, region).isEmpty(), "Return failed");
        }
    }
}
