package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.registry.MechanismBlocks;
import com.bitsson.gensokyou.spirit.ModAttachments;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.eientei.Eientei;
import com.bitsson.gensokyou.worldgen.eientei.PalaceExploration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/** Opt-in, fresh integrated world. Test the actual decorated chunks and server-side use events. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class EienteiProbe {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.eienteiProbe");
    private static boolean started, done;
    private static int ticks, frames;
    private static CompletableFuture<Void> work;

    private EienteiProbe() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (++ticks > 4200) throw new AssertionError("Timeout: " + mc.screen);
            if (mc.getOverlay() != null) return;
            if (!started && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                started = true;
                VillageLandscapePreview.startWorld(mc, "eientei-", "Eientei", 112358L);
                return;
            }
            var server = mc.getSingleplayerServer();
            if (server == null || mc.player == null || mc.level == null || mc.screen != null) return;
            if (work == null) {
                var id = mc.player.getUUID();
                work = CompletableFuture.runAsync(() -> check(Objects.requireNonNull(server.getLevel(HakureiShrineLandmark.GENSOKYO_DIMENSION)),
                        Objects.requireNonNull(server.getPlayerList().getPlayer(id))), server);
                return;
            }
            if (!work.isDone()) return;
            work.join();
            var eye = Eientei.ORIGIN.offset(7, 0, 57);
            var gate = Eientei.ORIGIN.offset(0, 2, -10);
            if (!mc.level.dimension().equals(HakureiShrineLandmark.GENSOKYO_DIMENSION)
                    || mc.level.getChunkSource().getChunkNow(eye.getX() >> 4, eye.getZ() >> 4) == null
                    || !mc.levelRenderer.isSectionCompiled(gate) || !mc.level.getBlockState(gate).is(MechanismBlocks.EIENTEI_SEAL.get())) return;
            if (mc.getBlockColors().getColor(mc.level.getBlockState(gate), mc.level, gate, 0) != 0xFFCFA6FF)
                throw new AssertionError("Missing moon seal tint");
            if (mc.getBlockColors().getColor(mc.level.getBlockState(eye), mc.level, eye, 0) != 0xFFFF9CBD)
                throw new AssertionError("Missing courtyard eye tint: " + mc.level.getBlockState(eye));
            mc.options.hideGui = true;
            mc.getToasts().clear();
            if (++frames < 80) return;
            done = true;
            Screenshot.grab(mc.gameDirectory, "moon-court.png", mc.getMainRenderTarget(), msg -> mc.execute(() -> {
                Gensokyou.LOGGER.info("EIENTEI_PROBE PASS natural tiles, air volumes, loot, locks, five trials, return, tint");
                mc.stop();
            }));
        } catch (Throwable failure) {
            Gensokyou.LOGGER.error("EIENTEI_PROBE FAIL", failure);
            done = true;
            mc.stop();
        }
    }

    private static void check(ServerLevel level, ServerPlayer p) {
        try {
            var source = p.createCommandSourceStack().withPermission(4);
            if (source.getServer().getCommands().getDispatcher().execute("gs_debug tp gensokyo misty_bamboo_grove", source) != 1)
                throw new AssertionError("No approach");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new AssertionError(e); }
        expect(p, 0, 1, 238);
        for (int x = GensokyoLayout.EIENTEI_MIN_X; x <= GensokyoLayout.EIENTEI_MAX_X; x += 16) {
            for (int z = GensokyoLayout.EIENTEI_MIN_Z; z <= GensokyoLayout.EIENTEI_MAX_Z; z += 16) {
                var floor = new BlockPos(x, Eientei.ORIGIN.getY(), z);
                level.getChunkAt(floor);
                if (!Eientei.protects(level, floor)) throw new AssertionError("Missing pavement " + floor);
            }
        }
        for (String id : new String[]{"courtyard", "grove", "eirin", "kaguya"}) {
            var b = Eientei.arena(id);
            for (var pos : BlockPos.betweenClosed(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ())) {
                if (!level.isEmptyBlock(pos)) throw new AssertionError(id + " intruder " + pos + ": " + level.getBlockState(pos));
            }
            if (id.equals("courtyard") || id.equals("grove")) {
                for (var wall : Eientei.barrierPanels(id)) {
                    for (var pos : BlockPos.betweenClosed(wall.minX(), wall.minY(), wall.minZ(), wall.maxX(), wall.maxY(), wall.maxZ())) {
                        if (!level.isEmptyBlock(pos)) throw new AssertionError(id + " wall reservation " + pos);
                    }
                }
            } else if (level.canSeeSky(b.getCenter()) || level.isEmptyBlock(b.getCenter().atY(b.maxY()+1))) {
                throw new AssertionError("Missing roof over " + id);
            }
        }
        for (var pos : new BlockPos[]{Eientei.ORIGIN.offset(39, 1, 196), Eientei.ORIGIN.offset(-129, 1, 57),
                Eientei.ORIGIN.offset(-142, 1, -69), Eientei.ORIGIN.offset(-150, -31, 43)}) {
            if (!(level.getBlockEntity(pos) instanceof ChestBlockEntity c) || c.getLootTable() == null
                    || c.isEmpty() || c.getLootTable() != null) throw new AssertionError("Missing loot at " + pos);
        }
        p.setGameMode(GameType.SURVIVAL);
        MechanismChecks.verify(level, p, Eientei.ORIGIN.offset(0, 2, 158), MechanismBlocks.EIENTEI_SEAL.get());
        tier(p, 2);
        tap(p, 0, 2, 158); expect(p, 0, 1, 160);
        tier(p, 3);
        tap(p, 0, 2, 158); expect(p, 0, 1, 160);
        tap(p, 55, 2, 187); tap(p, 0, 2, 167); tap(p, -55, 2, 187); tap(p, 0, 2, 205);
        tap(p, 0, 2, 158); expect(p, 0, 1, 155);
        step(p, 0, 1, 155); step(p, 0, 1, 150); expect(p, 0, 1, 155);
        step(p, 10, 1, 153); step(p, 10, 1, 150); step(p, -10, 1, 145); step(p, -10, 1, 142);
        step(p, 0, 1, 137); step(p, 0, 1, 134);
        tap(p, 0, 2, 128); expect(p, 0, 1, 125);
        tap(p, 0, 2, -10); expect(p, 0, 1, -8);
        tier(p, 4);
        tap(p, 0, 2, -10); expect(p, 0, 1, -13);
        for (int x : new int[]{-139, -139, -113, -87, -87, -87, -61, -35, -35}) tap(p, x, 2, -24);
        tap(p, -87, 2, -39); expect(p, -87, 1, -42);
        for (int x : new int[]{-87, -55, -55}) tap(p, x, 2, -48);
        tap(p, -87, 2, -74); expect(p, -87, 1, -77);
        back(p, -87, 2, -74); expect(p, -87, 1, -71);
        tap(p, 87, 2, -63); expect(p, 87, 1, -61);
        tier(p, 5);
        tap(p, 87, 2, -63); expect(p, -132, -31, 87);
        tap(p, -150, -30, 70); expect(p, -132, -31, 87);
        tap(p, -114, -30, 70); tap(p, -132, -30, 30); expect(p, -66, -31, 87);
        tap(p, -84, -24, 60); tap(p, -48, -23, 60); tap(p, -66, -22, 42);
        tap(p, -66, -30, 30); expect(p, 0, -31, 87);
        var clock = level.getServer().getWorldData().overworldData();
        long now = clock.getGameTime();
        long cycle = now-now%120;
        try {
            step(p, 0, -31, 87);
            clock.setGameTime(cycle+70); step(p, 0, -31, 73); expect(p, 0, -31, 87);
            step(p, 0, -31, 87);
            for (int i = 0; i < 3; i++) {
                clock.setGameTime(cycle+15+i*40); step(p, 0, -31, 72-i*14);
            }
        } finally {
            clock.setGameTime(now);
        }
        tap(p, 0, -30, 30); expect(p, 66, -31, 87);
        tap(p, 66, -30, 78); tap(p, 48, -30, 60); tap(p, 66, -30, 42); tap(p, 84, -30, 60);
        tap(p, 66, -30, 30); expect(p, 132, -31, 87);
        for (int x : new int[]{143, 121, 154, 110, 132}) tap(p, x, -30, 63);
        tap(p, 132, -30, 30); expect(p, 87, 1, -69);
        back(p, 87, 2, -66); expect(p, 132, -31, 33);
        p.setGameMode(GameType.SPECTATOR);
        var point = Eientei.ORIGIN.offset(0, 19, 104);
        p.teleportTo(level, point.getX()+.5, point.getY(), point.getZ()+.5, 180, -6);
    }

    private static void tier(ServerPlayer p, int tier) {
        ModAttachments.set(p, ModAttachments.get(p).withTemper(tier));
    }

    private static void step(ServerPlayer p, int x, int y, int z) {
        p.setPos(Vec3.atBottomCenterOf(Eientei.ORIGIN.offset(x, y, z)));
        PalaceExploration.tick(new PlayerTickEvent.Post(p));
    }

    private static void expect(ServerPlayer p, int x, int y, int z) {
        if (!p.blockPosition().equals(Eientei.ORIGIN.offset(x, y, z))) throw new AssertionError("Expected "
                + Eientei.ORIGIN.offset(x, y, z) + ", got " + p.blockPosition());
    }

    private static void tap(ServerPlayer p, int x, int y, int z) {
        use(p, Eientei.ORIGIN.offset(x, y, z), Direction.SOUTH);
    }

    private static void back(ServerPlayer p, int x, int y, int z) {
        use(p, Eientei.ORIGIN.offset(x, y, z), Direction.NORTH);
    }

    private static void use(ServerPlayer p, BlockPos pos, Direction face) {
        p.setPos(Vec3.atBottomCenterOf(pos.relative(face, 2).below()));
        if (!MechanismBlocks.contains(p.serverLevel().getBlockState(pos))) throw new AssertionError("Missing control " + pos);
        var result = p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false));
        if (!result.consumesAction()) throw new AssertionError("Unused control " + pos);
    }
}
