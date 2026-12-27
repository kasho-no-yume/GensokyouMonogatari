package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.ClientForestColors;
import com.bitsson.gensokyou.client.ClientInverseRain;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.network.InverseRainSyncPayload.View;
import com.bitsson.gensokyou.registry.MechanismBlocks;
import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import com.bitsson.gensokyou.worldgen.forest.InverseRainProgress.Personal;
import com.bitsson.gensokyou.worldgen.forest.InverseRainProgress.Phase;
import com.bitsson.gensokyou.worldgen.forest.InverseRainProgress.Water;
import com.bitsson.gensokyou.worldgen.forest.InverseRainWell;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static com.bitsson.gensokyou.testkit.ForestVersionProbe.travel;

/** Two rendered clients. The file is only a rendezvous; each client reads its own normal S2C view. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class InverseRainPartyProbe {
    private static final boolean GUEST = Boolean.getBoolean("gensokyou.inverseRainGuest");
    private static final int PORT = 25583;
    private static final Personal WEST = new Personal(true, false, false), EAST = new Personal(false, true, false);
    private static Path signal;
    private static boolean connecting, partial, done;
    private static long joinedAt;
    private static int age;
    private static CompletableFuture<Boolean> unloaded;
    private InverseRainPartyProbe() {}

    private static Path signal(Minecraft mc) {
        return mc.gameDirectory.toPath().toAbsolutePath().normalize().getParent().resolve("inverse-rain-party.txt");
    }

    private static void require(boolean ok, String message) { if (!ok) throw new AssertionError(message); }

    private static void checkLamps(BlockPos origin, boolean joined) {
        for (int[] p : new int[][]{{-7, 3, 12}, {7, 3, 12}, {12, 67, -2}, {20, 67, -2}}) {
            var pos = origin.offset(p[0], p[1], p[2]);
            int color = ClientForestColors.colorAt(pos.getX(), pos.getY(), pos.getZ(), MechanismBlocks.SIGNAL.getId());
            boolean blue = p[0] == -7 || p[0] == 12;
            int expected = blue ? joined ? 0xFF57FFF2 : 0xFF316065 : joined ? 0xFFFFBC58 : 0xFF785638;
            require(color == expected, "Bad signal at " + pos + ": " + Integer.toHexString(color));
        }
    }

    private static boolean prepared(View view) {
        return view != null && view.shared().water().equals(new Water(1, 1, 1)) && view.shared().calibrated() == 1;
    }

    private static String proof(View view) { return view.epoch() + ":" + view.seed(); }

    @SubscribeEvent public static void guest(ClientTickEvent.Post ignored) {
        if (!GUEST || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.getOverlay() != null) return;
            require(++age < 3600, "Guest timed out at " + mc.screen);
            if (!connecting && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                signal = signal(mc);
                if (!Files.exists(signal) || !Files.readString(signal).equals("listen")) return;
                mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(7);
                var server = new ServerData("Inverse Rain", "127.0.0.1:" + PORT, ServerData.Type.OTHER);
                ConnectScreen.startConnecting(mc.screen, mc, ServerAddress.parseString(server.ip), server, false, null);
                connecting = true;
                return;
            }
            if (mc.screen instanceof DisconnectedScreen) throw new AssertionError(mc.screen.getNarrationMessage().getString());
            var view = ClientInverseRain.view().orElse(null);
            if (view == null || mc.player == null) return;
            if (!partial && prepared(view)) {
                require(view.personal().equals(Personal.NONE), "Guest inherited progress");
                Files.writeString(signal, "partial:" + proof(view));
                partial = true;
            } else if (partial && !prepared(view)) {
                require(view.shared().phase() == Phase.CONFLUENCE && view.personal().equals(EAST) && !view.trial().active(),
                        "Split guest view " + view);
                if (!Files.readString(signal).equals("crossed:" + proof(view))) return;
                checkLamps(mc.player.blockPosition().offset(-38, -26, -6), true);
                Files.writeString(signal, "joined:" + proof(view) + ":" + mc.player.getUUID());
                Gensokyou.LOGGER.info("INVERSE_RAIN_GUEST PASS {}", view);
                done = true;
                mc.stop();
            }
        } catch (Throwable e) {
            Gensokyou.LOGGER.error("INVERSE_RAIN_GUEST FAIL", e);
            done = true;
            mc.stop();
        }
    }

    static boolean ready(Minecraft mc, BlockPos origin, int step, int ticks, boolean revisit) throws IOException {
        signal = signal(mc);
        var view = ClientInverseRain.view().orElse(null);
        if (step == 8 || revisit && step == 3) {
            if (mc.level.dimension() != Level.OVERWORLD || ticks < 15) return false;
            require(view == null, "View survived dimension change");
            return true;
        }
        if (mc.level.dimension() != HakureiShrineLandmark.GENSOKYO_DIMENSION) return false;
        if (step == 6) {
            if (view != null || ticks % 20 != 0) return false;
            if (unloaded != null && !unloaded.isDone()) return false;
            if (unloaded != null && unloaded.join()) return true;
            var server = mc.getSingleplayerServer();
            unloaded = server.submit(() -> {
                var level = server.getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION);
                var tree = ForestSites.placement(level, "tree").orElseThrow();
                for (int x = tree.minX() >> 4; x <= tree.maxX() >> 4; x++) for (int z = tree.minZ() >> 4; z <= tree.maxZ() >> 4; z++)
                    if (level.getChunkSource().getChunkNow(x, z) != null) return false;
                return true;
            });
            return false;
        }
        if (view == null || step == 2 && ticks < 180) return false;
        if (step == 2 && !revisit) {
            require(view.shared().phase() == Phase.DORMANT && view.personal().equals(Personal.NONE), "Dirty start");
            checkLamps(origin, false);
        } else if (step == 3) {
            return mc.getConnection().getPlayerInfo("RainGuest") != null;
        } else if (step == 4) {
            return prepared(view) && Files.readString(signal).equals("partial:" + proof(view));
        } else {
            if (step == 5 && prepared(view)) return false;
            if (step == 5 && !view.personal().crossed()) {
                if (!view.trial().active() || !mc.player.getAbilities().flying) return false;
                require(view.trial().tick(mc.level.getGameTime()) < InverseRainWell.WARNING, "Host missed the opening");
                var p = mc.player;
                double dy = origin.getY() + 65 - p.getY();
                p.setDeltaMovement(dy < .1 ? Math.min(1, origin.getX() + 6.5 - p.getX()) : 0, Math.min(2, dy), 0);
                return false;
            }
            require(view.shared().phase() == Phase.CONFLUENCE && view.personal().equals(WEST), "Split host view " + view);
            if (step == 5) {
                mc.player.setDeltaMovement(Vec3.ZERO);
                if (Files.readString(signal).startsWith("partial:")) Files.writeString(signal, "crossed:" + proof(view));
                if (!Files.readString(signal).startsWith("joined:" + proof(view) + ":")) return false;
                joinedAt = view.epoch();
            }
            if (step == 7) require(view.epoch() > joinedAt, "Old effect epoch after unload");
            if (ticks < 12 || !mc.level.hasChunkAt(origin.offset(view.gates().wheel(2)))
                    || !mc.level.hasChunkAt(origin.offset(view.gates().wheel(0)))) return false;
            InverseRainGateProbe.verify(mc.level, origin, view.gates(), Water.TARGET);
            checkLamps(origin, true);
            Gensokyou.LOGGER.info("INVERSE_RAIN_PARTY step={} {}", step, view);
        }
        return true;
    }

    static void advance(ServerLevel level, ServerPlayer host, BlockPos origin, int step, boolean revisit) {
        var server = level.getServer();
        var site = ForestSites.expedition(level).orElseThrow();
        var guest = server.getPlayerList().getPlayerByName("RainGuest");
        var anchors = ForestSites.inverseRainAnchors(level).orElseThrow();
        var controls = anchors.interact();
        var gate = origin.offset(controls.get("gate_1"));
        var scope = origin.offset(controls.get("telescope"));
        try {
            if (revisit) {
                var visitor = UUID.fromString(Files.readString(signal).split(":")[3]);
                require(site.progress().personal(visitor).equals(EAST), "Lost offline guest");
                InverseRainGateProbe.verify(level, origin, anchors.gates(), Water.TARGET);
                travel(host, "overworld");
                return;
            }
            switch (step) {
                case 2 -> {
                    server.getConnection().startTcpServerListener(InetAddress.getByName("127.0.0.1"), PORT);
                    server.setUsesAuthentication(false);
                    Files.writeString(signal, "listen");
                    Gensokyou.LOGGER.info("INVERSE_RAIN_PARTY ready for runInverseRainGuest");
                }
                case 3 -> {
                    move(level, host, origin.offset(anchors.feet().get("gate_1")));
                    require(site.turn(host, gate, false), "B failed");
                    move(level, host, origin.offset(anchors.feet().get("gate_0")));
                    require(site.turn(host, origin.offset(controls.get("gate_0")), false), "A failed");
                    move(level, host, origin.offset(anchors.feet().get("gate_1")));
                    move(level, guest, origin.offset(anchors.feet().get("bridge_calibration")));
                    require(site.calibrate(guest, origin.offset(controls.get("bridge_calibration"))), "Bridge failed");
                    move(level, guest, origin.offset(anchors.feet().get("telescope")));
                }
                case 4 -> {
                    require(!site.turn(guest, gate, false) && !site.calibrate(host, scope), "Remote operation");
                    require(site.turn(host, gate, false) && site.calibrate(guest, scope), "Simultaneous finish failed");
                    require(!site.turn(host, gate, true) && !site.calibrate(guest, scope), "Replayed finish");
                    move(level, host, origin.above(28));
                    host.getAbilities().flying = true;
                    host.onUpdateAbilities();
                    move(level, guest, origin.offset(anchors.feet().get("archive")));
                    var archive = origin.offset(controls.get("archive"));
                    require(site.claimRecord(guest, archive) && !site.claimRecord(guest, archive), "Duplicate record");
                }
                case 5 -> {
                    InverseRainGateProbe.verify(level, origin, anchors.gates(), Water.TARGET);
                    // Simulate a stale chunk save on either side of z=0. Re-entry must repair only the gauge slots.
                    for (int i : new int[]{0, 2}) level.setBlock(origin.offset(anchors.gates().indicator(i, Water.TARGET)),
                            MechanismBlocks.TRACK.get().defaultBlockState(), 18);
                    travel(host, "gensokyo magic_forest marisa");
                }
                case 6 -> {
                    Gensokyou.LOGGER.info("INVERSE_RAIN_PARTY remoteChunks=0");
                    travel(host, "gensokyo magic_forest tree");
                }
                case 7 -> {
                    InverseRainGateProbe.verify(level, origin, anchors.gates(), Water.TARGET);
                    travel(host, "overworld");
                }
                default -> throw new AssertionError(step);
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static void move(ServerLevel level, ServerPlayer player, BlockPos feet) {
        player.teleportTo(level, feet.getX() + .5, feet.getY(), feet.getZ() + .5, 0, 0);
    }
}
