package com.bitsson.gensokyou.client;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.renderer.DanmakuRenderTypes;
import com.bitsson.gensokyou.client.renderer.FxGeometry;
import com.bitsson.gensokyou.network.InverseRainSyncPayload.View;
import com.bitsson.gensokyou.worldgen.forest.InverseRainStation.Control;
import com.bitsson.gensokyou.worldgen.forest.InverseRainSweep;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import static com.bitsson.gensokyou.worldgen.forest.InverseRainSweep.*;

/** Depth-tested markings stay legible even with minimal particles. Coordinates are relative to the floor. */
final class InverseRainStationRenderer {
    private static final int BRASS = 0xFF9C39, GOLD = 0xFFDE66, LIVE_CORE = 0xFF451B;
    // Follow the clear aisle around the triangulation frame, then rooms.RETURN up to the well.
    private static final Vec3[] RETURN = {
            new Vec3(38.5, 26.4, 6.5), new Vec3(38.5, 26.4, 9.8), new Vec3(33.5, 26.4, 9.8),
            new Vec3(33.5, 26.4, 5.5), new Vec3(30.5, 26.4, 1.5), new Vec3(27.5, 27.6, -1.5),
            new Vec3(21.5, 29.6, -2.5), new Vec3(15.5, 30.4, -3.5), new Vec3(11.5, 30.4, -3.5)
    };

    private InverseRainStationRenderer() {}

    static void render(RenderLevelStageEvent event, BlockPos origin, View view) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var station = view.station();
        var bridge = origin.offset(station.bridge());
        if (level == null || !level.hasChunkAt(bridge) || event.getCamera().getPosition().distanceToSqr(Vec3.atCenterOf(bridge)) > 48 * 48) return;
        var camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(origin.getX() - camera.x, origin.getY() - camera.y, origin.getZ() - camera.z);
        var buffers = mc.renderBuffers().bufferSource();
        var type = DanmakuRenderTypes.additiveGlow(Gensokyou.id("textures/ran/white.png"));
        var ink = new Ink(pose, buffers.getBuffer(type));
        double time = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var point : new Control[]{Control.BRIDGE, Control.LENS}) {
            var pos = point == Control.BRIDGE ? station.bridge() : station.lens();
            if (!level.getBlockState(origin.offset(pos)).is(point.block())) continue;
            boolean done = point.calibrated(view.shared().calibrated());
            ink.ring(Vec3.atCenterOf(pos).add(0, 0, -.515), new Vec3(1, 0, 0), done ? .32 : .39,
                    done ? GOLD : BRASS, done ? 105 : (int) (85 + 36 * Math.sin(time * .15)));
        }
        if (view.shared().gold()) {
            if (!view.personal().recordClaimed()) {
                ink.ring(Vec3.atCenterOf(station.archive()).add(-.515, 0, 0), new Vec3(0, 0, 1), .36, GOLD, 140);
            }
            for (int i = 1; i < RETURN.length; i++) {
                var a = RETURN[i - 1];
                var b = RETURN[i];
                var forward = b.subtract(a).normalize();
                var side = new Vec3(forward.z, 0, -forward.x).scale(.17);
                for (int j = 0; j < 2; j++) {
                    var tip = a.lerp(b, (time / 28 + j * .5) % 1);
                    var tail = tip.subtract(forward.scale(.32));
                    ink.line(tail.add(side), tip, .025F, GOLD, 105);
                    ink.line(tail.subtract(side), tip, .025F, GOLD, 105);
                }
            }
        } else if (view.sweepEpoch() != OFF && time >= view.sweepEpoch()) {
            double age = time - view.sweepEpoch();
            var lane = InverseRainSweep.lane((long) age);
            double tick = age % PERIOD;
            if (tick < WARNING + LIVE) {
                var beam = lane.beam(level, origin, tick);
                boolean warning = tick < WARNING;
                var source = new Vec3(lane.x(tick), lane.y, lane.north);
                var end = new Vec3(source.x, lane.y, beam.maxZ);
                double radius = warning ? .55 - .36 * tick / WARNING : .19;
                ink.ring(source.lerp(end, .5), new Vec3(0, 0, 1), radius, BRASS, 150);
                if (warning) {
                    for (double x = lane.start; x > lane.end; x -= .8) {
                        double tail = Math.max(x - .48, lane.end);
                        ink.line(new Vec3(x, lane.y, lane.north), new Vec3(tail, lane.y, lane.north), .025F, BRASS, 125);
                        ink.line(new Vec3(x, lane.y, lane.south), new Vec3(tail, lane.y, lane.south), .025F, BRASS, 125);
                    }
                    var preview = lane.beam(level, origin, WARNING + (tick % 20) / 20 * (LIVE - 1));
                    double x = preview.getCenter().x;
                    ink.line(new Vec3(x, lane.y, lane.north), new Vec3(x, lane.y, preview.maxZ), .018F, GOLD, 60);
                    ink.line(source, end, .035F, BRASS, 80);
                } else {
                    ink.line(source, end, (float) RADIUS, LIVE_CORE, 150);
                    ink.line(source, end, .045F, 0xFFF8C1, 225);
                }
            }
        }
        buffers.endBatch(type);
        pose.popPose();
    }

    record Ink(PoseStack pose, VertexConsumer buffer) {
        void line(Vec3 a, Vec3 b, float width, int rgb, int alpha) {
            FxGeometry.emitAlignedBeam(pose, buffer, (float) a.x, (float) a.y, (float) a.z, (float) b.x, (float) b.y,
                    (float) b.z, width, 3, 0, rgb >> 16, rgb >> 8 & 255, rgb & 255, alpha);
        }

        void ring(Vec3 center, Vec3 axis, double radius, int rgb, int alpha) {
            var previous = center.add(axis.scale(radius));
            for (int i = 1; i <= 24; i++) {
                double angle = Math.PI * i / 12;
                var next = center.add(axis.scale(radius * Math.cos(angle))).add(0, radius * Math.sin(angle), 0);
                line(previous, next, .024F, rgb, alpha);
                previous = next;
            }
        }
    }
}
