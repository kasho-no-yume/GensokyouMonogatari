package com.bitsson.gensokyou.client;

import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.landmark.LandmarkColors;
import com.bitsson.gensokyou.landmark.VillageColorIndex;
import com.bitsson.gensokyou.network.InverseRainGateFlashPayload;
import com.bitsson.gensokyou.network.InverseRainSyncPayload;
import com.bitsson.gensokyou.network.InverseRainSyncPayload.View;
import com.bitsson.gensokyou.worldgen.forest.InverseRainGates;
import com.bitsson.gensokyou.worldgen.forest.InverseRainProgress.Water;
import com.bitsson.gensokyou.worldgen.forest.InverseRainStation.Control;
import com.bitsson.gensokyou.worldgen.forest.InverseRainSteps;
import com.bitsson.gensokyou.worldgen.forest.InverseRainWell;
import com.bitsson.gensokyou.registry.LandmarkBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;

/** Immutable projection for chunk rebuilds, including chunks arriving after the stage packet. */
@EventBusSubscriber(modid = "gensokyou", value = Dist.CLIENT)
public final class ClientInverseRain {
    private static final ResourceLocation LAMP = ResourceLocation.parse("gensokyou:landmark_lamp");
    private static final ResourceLocation TILE = ResourceLocation.parse("gensokyou:landmark_tile");
    // Follow the dry south stair and the jade inlay to the pond, just above the tread.
    private static final Vec3[] RETURN_PATH = {
            new Vec3(-25, -8, 0), new Vec3(-23, -8, 0), new Vec3(-23, -8, 8), new Vec3(-20, -7, 9),
            new Vec3(-12, 1, 9), new Vec3(-8, 1, 9), new Vec3(0, 1, 11), new Vec3(0, 1, 5)
    };
    // The paired posts in rooms.waymarks and the two south-facing sepal lights in rooms.flower.
    private static final Signal[] SIGNALS = {
            new Signal(-7, 3, 12, true), new Signal(7, 3, 12, false),
            new Signal(12, 67, -2, true), new Signal(20, 67, -2, false)
    };
    private record Signal(int x, int y, int z, boolean blue) {
        int color(View view) {
            if (blue) return view.shared().blue() ? 0xFF57FFF2 : 0xFF316065;
            return view.shared().gold() ? 0xFFFFBC58 : 0xFF785638;
        }
    }

    private static BlockPos expected;
    private static volatile InverseRainSyncPayload current;
    private static volatile BlockPos flashing;
    private static int flashTicks, returnTick = -1;
    private ClientInverseRain() {}

    static void bind(Optional<BlockPos> origin) {
        expected = origin.orElse(null);
        if (current != null && !current.origin().equals(expected)) {
            current = null;
            flashing = null;
            returnTick = -1;
        }
    }

    public static Optional<View> view() {
        var snapshot = current;
        return snapshot == null ? Optional.empty() : snapshot.view();
    }

    public static void handle(InverseRainSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var mc = Minecraft.getInstance();
            var level = mc.level;
            var origin = payload.origin();
            if (level == null || !level.dimension().equals(HakureiShrineLandmark.GENSOKYO_DIMENSION)
                    || !origin.equals(expected)) return;
            var before = view().orElse(null);
            var after = payload.view().orElse(null);
            if (before == null && after == null) return;
            current = after == null ? null : payload;
            if (after == null) returnTick = -1;
            else if (before != null && !before.shared().blue() && after.shared().blue()) returnTick = 0;
            if (before == null || after == null || !before.shared().water().equals(after.shared().water())) {
                flashAt(null);
                if (before != null) dirtyGauges(origin, before);
                if (after != null) dirtyGauges(origin, after);
            }
            if (before == null || after == null || before.shared().blue() != after.shared().blue()) {
                for (int x = (origin.getX() - 40) >> 4; x <= (origin.getX() - 1) >> 4; x++)
                    for (int z = (origin.getZ() - 14) >> 4; z <= (origin.getZ() + 14) >> 4; z++)
                        if (level.hasChunk(x, z)) for (int y = (origin.getY() - 11) >> 4; y <= origin.getY() >> 4; y++)
                            mc.levelRenderer.setSectionDirty(x, y, z);
            }
            if (before == null || after == null || before.shared().calibrated() != after.shared().calibrated()) {
                var station = (after == null ? before : after).station();
                dirty(origin.offset(station.bridge()).above());
                dirty(origin.offset(station.lens()).above().west());
            }
            if (before == null || after == null || before.shared().gold() != after.shared().gold()) {
                dirty(origin.offset(1, 0, 11));
                dirty(origin.offset(10, 0, 9));
                dirty(origin.offset(32, 28, 9));
            }
            if (before == null || after == null || before.shared().joined() != after.shared().joined()) {
                InverseRainSteps.CELLS.keySet().stream().map(origin::offset).map(net.minecraft.core.SectionPos::of)
                        .distinct().forEach(section -> dirty(section.origin()));
                if (before != null && after != null && after.shared().joined() && mc.player != null
                        && mc.player.distanceToSqr(Vec3.atCenterOf(origin.above(30))) < 72 * 72)
                    mc.player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.joined"), true);
            }
            for (var signal : SIGNALS) {
                if (before != null && after != null && signal.color(before) == signal.color(after)) continue;
                dirty(origin.offset(signal.x, signal.y, signal.z));
            }
        });
    }

    private static void dirty(BlockPos pos) {
        var mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.hasChunkAt(pos))
            mc.levelRenderer.setSectionDirty(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
    }

    private static void dirtyGauges(BlockPos origin, View view) {
        for (int i = 0; i < 3; i++) dirty(origin.offset(view.gates().indicator(i, view.shared().water())));
    }

    public static void flash(InverseRainGateFlashPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var snapshot = current;
            if (snapshot == null) return;
            var view = snapshot.view().orElseThrow();
            int gate = view.gates().index(snapshot.origin(), payload.wheel());
            if (gate >= 0 && !view.shared().blue())
                flashAt(snapshot.origin().offset(view.gates().indicator(gate, view.shared().water())));
        });
    }

    private static void flashAt(BlockPos pos) {
        var previous = flashing;
        flashing = pos;
        flashTicks = 12;
        if (previous != null) dirty(previous);
        if (pos != null) dirty(pos);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (current == null || mc.level == null || mc.isPaused()) return;
        if (flashing != null && --flashTicks == 0) flashAt(null);
        if (returnTick < 0) return;
        int segment = returnTick / 10;
        var p = RETURN_PATH[segment].lerp(RETURN_PATH[segment + 1], returnTick % 10 * .1)
                .add(Vec3.atBottomCenterOf(current.origin())).add(0, .25, 0);
        if (++returnTick == (RETURN_PATH.length - 1) * 10) returnTick = -1;
        double distance = mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(p);
        if (distance < 2.25 || distance > 48 * 48 || !mc.level.hasChunkAt(BlockPos.containing(p))) return;
        mc.level.addParticle(ParticleTypes.GLOW, p.x, p.y, p.z, 0, .02, 0);
        mc.level.addParticle(ParticleTypes.END_ROD, p.x, p.y, p.z, 0, .006, 0);
    }

    private static int wheel(BlockPos pos) {
        var snapshot = current;
        if (snapshot == null) return -1;
        var mc = Minecraft.getInstance();
        int i = snapshot.view().orElseThrow().gates().index(snapshot.origin(), pos);
        return i >= 0 && mc.level != null && mc.player != null && !mc.player.isSpectator()
                && mc.level.getBlockState(pos).is(Blocks.WAXED_CHISELED_COPPER) ? i : -1;
    }

    private static Control control(BlockPos pos) {
        var snapshot = current;
        if (snapshot == null) return null;
        var mc = Minecraft.getInstance();
        var control = snapshot.view().orElseThrow().station().control(snapshot.origin(), pos);
        return control != null && mc.level != null && mc.player != null && !mc.player.isSpectator()
                && mc.level.getBlockState(pos).is(control.block()) ? control : null;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        var snapshot = current;
        if (snapshot == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var view = snapshot.view().orElseThrow();
        InverseRainStationRenderer.render(event, snapshot.origin(), view);
        InverseRainWellRenderer.render(event, snapshot.origin(), view);
    }

    private static boolean returnTile(BlockPos pos) {
        var snapshot = current;
        var mc = Minecraft.getInstance();
        return snapshot != null && snapshot.origin().offset(InverseRainWell.RETURN).below().equals(pos)
                && mc.player != null && !mc.player.isSpectator() && mc.level != null
                && mc.level.getBlockState(pos).is(LandmarkBlocks.TILE.get());
    }

    @SubscribeEvent public static void use(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide() || wheel(event.getPos()) < 0 && control(event.getPos()) == null
                && !returnTile(event.getPos())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent public static void hint(RenderGuiLayerEvent.Post event) {
        if (current == null || !event.getName().equals(VanillaGuiLayers.CROSSHAIR)) return;
        var mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null) return;
        var view = current.view().orElseThrow();
        InverseRainWellRenderer.hud(event, current.origin(), view);
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        var use = mc.options.keyUse.getTranslatedKeyMessage();
        if (returnTile(hit.getBlockPos())) {
            plate(event, Component.translatable("message.gensokyou.inverse_rain.outlet"), view.shared().joined()
                    ? Component.translatable("message.gensokyou.inverse_rain.to_entry", use)
                    : Component.translatable("message.gensokyou.inverse_rain.to_heart", use));
            return;
        }
        var shift = mc.options.keyShift.getTranslatedKeyMessage();
        var control = control(hit.getBlockPos());
        if (control != null) {
            var title = switch (control) {
                case BRIDGE -> Component.translatable("message.gensokyou.inverse_rain.bridge");
                case LENS -> Component.translatable("message.gensokyou.inverse_rain.lens");
                case ARCHIVE -> Component.translatable("message.gensokyou.inverse_rain.archive");
            };
            Component keys;
            if (control == Control.ARCHIVE) {
                keys = view.personal().recordClaimed() ? Component.translatable("message.gensokyou.inverse_rain.collected")
                        : view.shared().gold() ? Component.translatable("message.gensokyou.inverse_rain.collect", use)
                        : Component.translatable("message.gensokyou.inverse_rain.archive_locked");
            } else if (view.shared().gold()) keys = Component.translatable("message.gensokyou.inverse_rain.return", shift, use);
            else keys = control.calibrated(view.shared().calibrated()) ? Component.translatable("message.gensokyou.inverse_rain.calibrated")
                    : Component.translatable("message.gensokyou.inverse_rain.calibrate", use);
            plate(event, title, keys);
            return;
        }
        int gate = wheel(hit.getBlockPos());
        if (gate < 0) return;
        boolean locked = view.shared().blue();
        var title = locked ? Component.translatable("message.gensokyou.inverse_rain.locked")
                : Component.translatable("message.gensokyou.inverse_rain.wheel", InverseRainGates.label(gate), InverseRainGates.label((gate + 1) % 3));
        plate(event, title, locked ? null : Component.translatable("message.gensokyou.inverse_rain.controls", use, shift, use));
    }

    private static void plate(RenderGuiLayerEvent.Post event, Component title, Component keys) {
        var mc = Minecraft.getInstance();
        boolean locked = keys == null;
        var g = event.getGuiGraphics();
        int x = g.guiWidth() / 2, y = g.guiHeight() / 2 - (locked ? 24 : 36);
        int w = Math.max(mc.font.width(title), locked ? 0 : mc.font.width(keys)) / 2 + 6;
        g.fill(x - w, y - 4, x + w, y + (locked ? 12 : 24), 0xC5101F27);
        g.drawCenteredString(mc.font, title, x, y, locked ? 0xFF7CFFF4 : 0xFFFFCA72);
        if (!locked) g.drawCenteredString(mc.font, keys, x, y + 12, 0xFFDEFAF6);
    }

    static int colorAt(int x, int y, int z, ResourceLocation block, VillageColorIndex index) {
        var snapshot = current;
        int authored = index.colorAt(x, y, z, block);
        if (snapshot == null) return authored;
        var origin = snapshot.origin();
        var view = snapshot.view().orElseThrow();
        int u = x - origin.getX(), v = y - origin.getY(), w = z - origin.getZ();
        var gates = view.gates();
        if (TILE.equals(block) && u == gates.x() - 1) {
            int i = gates.index(u + 1, gates.y(), w - 1);
            if (i >= 0 && v == gates.y() - 1 + view.shared().water().level(i)) {
                // Move the original GLC3 swatch along with the physical tile. Other IDs keep their normal fallback.
                var source = gates.indicator(i, Water.INITIAL);
                int brass = index.colorAt(x, origin.getY() + source.getY(), z, block);
                var flash = flashing;
                return brass != LandmarkColors.NO_TINT && flash != null && flash.getX() == x && flash.getY() == y && flash.getZ() == z
                        ? 0xFFFF5346 : brass;
            }
        }
        if (authored == LandmarkColors.NO_TINT) {
            if (view.shared().joined() && v >= 37 && v <= 62 && u >= -6 && u <= 10 && w >= -8 && w <= 6
                    && block.getNamespace().equals("gensokyou")) {
                var cell = InverseRainSteps.CELLS.get(new BlockPos(u, v, w));
                if (cell != null && block.getPath().equals(cell.block())) return cell.tint();
            }
            return authored;
        }
        if (TILE.equals(block) && authored == 0xFFE6AA50) {
            var station = view.station();
            var a = station.bridge();
            var b = station.lens();
            if (v == a.getY() + 1 && w == a.getZ() && (u == a.getX() || u == b.getX() - 1)) {
                var control = u == a.getX() ? Control.BRIDGE : Control.LENS;
                return control.calibrated(view.shared().calibrated()) ? 0xFFFFEE86 : 0xFF916345;
            }
            if (view.shared().gold() && v == 0 && u > 0 && u <= 10 && w >= 9 && w <= 11) return 0xFFFFDC66;
        }
        if (u >= -40 && u < 0 && v >= -11 && v <= 0 && w >= -14 && w <= 14) {
            if (LAMP.equals(block) && (authored == 0xFF4ECDD6 || authored == 0xFFA9FFE9))
                return view.shared().blue() ? 0xFFADFFF8 : 0xFF427887;
            if (TILE.equals(block) && authored == 0xFF42A79D && view.shared().blue()) return 0xFF68F6EE;
        }
        if (!LAMP.equals(block)) return authored;
        if (u == 32 && v == 28 && w == 9) return view.shared().gold() ? 0xFFFFF39A : 0xFF785638;
        for (var signal : SIGNALS) {
            if (u == signal.x && v == signal.y && w == signal.z) return signal.color(view);
        }
        return authored;
    }
}
