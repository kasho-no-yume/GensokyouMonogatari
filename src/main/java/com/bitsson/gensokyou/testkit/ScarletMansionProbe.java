package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.registry.LandmarkBlocks;
import com.bitsson.gensokyou.registry.MechanismBlocks;
import com.bitsson.gensokyou.spirit.ModAttachments;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.scarlet.ScarletExploration;
import com.bitsson.gensokyou.worldgen.scarlet.ScarletMansion;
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

/** Fresh world, natural decoration, real useItemOn events and the registered color handler. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ScarletMansionProbe {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.scarletProbe");
    private static final BlockPos ORIGIN = ScarletMansion.ORIGIN;
    private record View(String name, int x, int y, int z, float pitch) {}
    private static final View[] VIEWS = {
            new View("playroom", 0, -79, -20, -12), new View("rays", 0, -79, 20, -3),
            new View("terrace", 0, 75, -30, -14), new View("nave", 6, 1, 65, -18),
            new View("estate", 0, 37, 135, -9)
    };
    private static boolean started, done, capturing;
    private static CompletableFuture<Void> work;
    private static int ticks, view, frames;

    private ScarletMansionProbe() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done || capturing) return;
        var mc = Minecraft.getInstance();
        try {
            if (++ticks > 3000) throw new AssertionError("Timeout: " + mc.screen);
            if (mc.getOverlay() != null) return;
            if (!started && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                started = true;
                VillageLandscapePreview.startWorld(mc, "Scarlet", 112358L);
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
            if (view < VIEWS.length) {
                View v = VIEWS[view];
                var floor = ORIGIN.offset(v.x, v.y-1, v.z);
                // ClientLevel.hasChunk always returns true, even before the first chunk packet arrives.
                if (!mc.level.dimension().equals(HakureiShrineLandmark.GENSOKYO_DIMENSION)
                        || mc.level.getChunkSource().getChunkNow(floor.getX() >> 4, floor.getZ() >> 4) == null
                        || !mc.player.blockPosition().equals(floor.above())) return;
                if (view == 0 && mc.getBlockColors().getColor(mc.level.getBlockState(floor), mc.level, floor, 0) != 0xFF731D39)
                    throw new AssertionError("Playroom floor tint: " + mc.level.getBlockState(floor));
                mc.options.hideGui = true;
                mc.getToasts().clear();
                if (view == 0 || view == 2) {
                    var room = ScarletMansion.arena(view == 0 ? "flandre" : "remilia");
                    var wall = new BlockPos(room.getCenter().getX(), room.getCenter().getY(), room.minZ()-1);
                    if (mc.level.getChunkSource().getChunkNow(wall.getX() >> 4, wall.getZ() >> 4) == null
                            || !mc.levelRenderer.isSectionCompiled(wall)) return;
                    if (!LandmarkBlocks.contains(mc.level.getBlockState(wall))) throw new AssertionError("Missing far wall " + wall);
                }
                if (++frames < 80) return;
                var id = mc.player.getUUID();
                capturing = true;
                Screenshot.grab(mc.gameDirectory, "scarlet-" + v.name + ".png", mc.getMainRenderTarget(), message -> mc.execute(() -> {
                    capturing = false;
                    frames = 0;
                    if (++view < VIEWS.length) work = CompletableFuture.runAsync(() -> {
                        var player = Objects.requireNonNull(server.getPlayerList().getPlayer(id));
                        var next = VIEWS[view];
                        var target = ORIGIN.offset(next.x, next.y, next.z);
                        player.setGameMode(GameType.SPECTATOR);
                        player.teleportTo(player.serverLevel(), target.getX()+.5, target.getY(), target.getZ()+.5, 180, next.pitch);
                    }, server);
                }));
                return;
            }
            Gensokyou.LOGGER.info("SCARLET_MANSION_PROBE PASS generated chunks, chests, tier locks, four arenas, beam retry, client tint");
        } catch (Throwable e) {
            Gensokyou.LOGGER.error("SCARLET_MANSION_PROBE FAIL", e);
        }
        done = true;
        mc.stop();
    }

    private static void check(ServerLevel level, ServerPlayer p) {
        try {
            var source = p.createCommandSourceStack().withPermission(4);
            if (source.getServer().getCommands().getDispatcher().execute("gs_debug tp gensokyo scarlet_devil_mansion", source) != 1)
                throw new AssertionError("Failed to find the mansion approach");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new AssertionError(e); }
        expect(p, 0, 1, 136);
        for (int x = GensokyoLayout.SCARLET_MIN_X; x <= GensokyoLayout.SCARLET_MAX_X; x += 16) {
            for (int z = GensokyoLayout.SCARLET_MIN_Z; z <= GensokyoLayout.SCARLET_MAX_Z; z += 16) {
                var floor = new BlockPos(x, ORIGIN.getY(), z);
                level.getChunkAt(floor);
                if (!LandmarkBlocks.contains(level.getBlockState(floor))) throw new AssertionError("Missing floor " + floor);
            }
        }
        for (String id : new String[]{"patchouli", "sakuya", "remilia", "flandre"}) {
            var b = ScarletMansion.arena(id);
            var center = b.getCenter();
            for (int y = b.minY(); y <= b.maxY(); y++) {
                if (!level.isEmptyBlock(center.atY(y))) throw new AssertionError(id + " obstruction at " + y);
                for (int z : new int[]{b.minZ()-1, b.maxZ()+1}) {
                    var wall = new BlockPos(center.getX(), y, z);
                    if (!LandmarkBlocks.contains(level.getBlockState(wall))) throw new AssertionError(id + " wall at " + wall);
                }
            }
            if (!ScarletMansion.protects(level, center) || !LandmarkBlocks.contains(level.getBlockState(center.atY(b.minY()-1))))
                throw new AssertionError(id + " missing floor or protection");
        }
        for (var pos : new BlockPos[]{ORIGIN.offset(83, 1, 66), ORIGIN.offset(-139, 1, 3),
                ORIGIN.offset(27, 17, -30), ORIGIN.offset(-7, -79, -14)}) {
            if (!(level.getBlockEntity(pos) instanceof ChestBlockEntity chest) || chest.getLootTable() == null
                    || chest.isEmpty() || chest.getLootTable() != null) throw new AssertionError("Invalid loot at " + pos);
        }
        p.setGameMode(GameType.SURVIVAL);
        MechanismChecks.verify(level, p, ORIGIN.offset(0, 2, 69), MechanismBlocks.SCARLET_SEAL.get());
        tier(p, 2);
        use(p, 0, 2, 69); expect(p, 0, 1, 71);
        tier(p, 3);
        use(p, 0, 2, 69); expect(p, 0, 1, 66);
        use(p, 0, 24, 0); expect(p, 0, 23, 2);
        use(p, 94, 2, -4); expect(p, 94, 1, -2);
        for (int x : new int[]{20, -20, 0}) use(p, x, 2, 55);
        use(p, 94, 2, -4); expect(p, 94, 1, -7);
        click(p, ORIGIN.offset(94, 2, -4), Direction.NORTH); expect(p, 94, 1, -1);
        use(p, -119, 2, 18); use(p, -69, 2, 38); use(p, -134, 2, 38);
        use(p, -106, 2, 38); use(p, -82, 2, 18);
        use(p, -94, 2, -4); expect(p, -94, 1, -7);
        tier(p, 4);
        use(p, 24, 2, 0); expect(p, 24, 1, 2);
        use(p, 0, 24, 0); expect(p, 0, 23, -3);
        for (int i = 0; i < 5; i++) use(p, 2, 25+i, -13-12*i);
        use(p, 0, 30, -76); expect(p, 0, 29, -79);
        use(p, 22, 30, -86); use(p, -22, 30, -97); use(p, 0, 30, -108);
        use(p, 0, 30, -119); expect(p, 0, 75, -30);
        click(p, ORIGIN.offset(0, 76, -27), Direction.NORTH); expect(p, 0, 29, -116);
        tier(p, 5);
        use(p, 24, 2, 0); expect(p, 0, -79, 120);
        for (int x : new int[]{54, -54}) for (int z : new int[]{65, 81}) use(p, x, -78, z);
        use(p, 0, -78, 23); expect(p, 0, -79, 20);
        for (int z = 20; z >= 14; z--) step(p, 0, z);
        expect(p, 0, -79, 20);
        for (int x = 0; x >= -6; x--) step(p, x, 20);
        for (int z = 19; z >= 9; z--) step(p, -6, z);
        for (int x = -5; x <= 6; x++) step(p, x, 9);
        for (int z = 8; z >= -2; z--) step(p, 6, z);
        for (int x = 5; x >= 0; x--) step(p, x, -2);
        for (int z = -3; z >= -12; z--) step(p, 0, z);
        use(p, 0, -78, -17); expect(p, 0, -79, -20);
        p.teleportTo(level, p.getX(), p.getY(), p.getZ(), 180, VIEWS[0].pitch);
    }

    private static void tier(ServerPlayer p, int n) {
        ModAttachments.set(p, ModAttachments.get(p).withTemper(n));
    }

    private static void expect(ServerPlayer p, int x, int y, int z) {
        if (!p.blockPosition().equals(ORIGIN.offset(x, y, z))) throw new AssertionError("Expected "
                + ORIGIN.offset(x, y, z) + ", got " + p.blockPosition());
    }

    private static void step(ServerPlayer p, int x, int z) {
        p.setPos(Vec3.atBottomCenterOf(ORIGIN.offset(x, -79, z)));
        ScarletExploration.tick(new PlayerTickEvent.Post(p));
    }

    private static void use(ServerPlayer p, int x, int y, int z) {
        var pos = ORIGIN.offset(x, y, z);
        p.setPos(Vec3.atBottomCenterOf(pos.south(2).below()));
        p.setOnGround(true);
        click(p, pos, Direction.SOUTH);
    }

    private static void click(ServerPlayer p, BlockPos pos, Direction face) {
        if (!MechanismBlocks.contains(p.serverLevel().getBlockState(pos))) throw new AssertionError("Missing control: " + pos);
        var result = p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false));
        if (!result.consumesAction()) throw new AssertionError("Unhandled interaction: " + pos);
    }
}
