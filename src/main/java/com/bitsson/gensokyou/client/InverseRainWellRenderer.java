package com.bitsson.gensokyou.client;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.InverseRainStationRenderer.Ink;
import com.bitsson.gensokyou.client.renderer.DanmakuRenderTypes;
import com.bitsson.gensokyou.network.InverseRainSyncPayload.View;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import static com.bitsson.gensokyou.worldgen.forest.InverseRainWell.*;

/** Cool rising drops for the shared spring; only the runner sees the timed amber/coral hazard. */
final class InverseRainWellRenderer {
    private static final int JADE = 0x55FFDC, GOLD = 0xFFBB4C, PEARL = 0xDEFFFF, LIVE_RED = 0xFF3924;

    private InverseRainWellRenderer() {}

    static void render(RenderLevelStageEvent event, BlockPos origin, View view) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var eye = event.getCamera().getPosition().subtract(Vec3.atLowerCornerOf(origin));
        if (level == null || !level.hasChunkAt(origin) || eye.horizontalDistanceSqr() > 48 * 48 || eye.y < -12 || eye.y > 95) return;
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-eye.x, -eye.y, -eye.z);
        var buffers = mc.renderBuffers().bufferSource();
        var type = DanmakuRenderTypes.additiveGlow(Gensokyou.id("textures/ran/white.png"));
        var ink = new Ink(pose, buffers.getBuffer(type));
        double time = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean joined = view.shared().joined();
        if (joined) {
            rain(ink, eye, Math.max(0, time - view.epoch()), view.seed());
            if (!view.personal().crossed()) {
                for (var p : LANDINGS) if (Math.abs(eye.y - p.getY()) < 14)
                    ripple(ink, Vec3.atBottomCenterOf(p), .8, JADE, time);
                if (eye.y > 48) ripple(ink, Vec3.atBottomCenterOf(EXIT), 1.3, GOLD, time);
                if (view.trial().passed() == 2 && eye.y > 55)
                    arrows(ink, new Vec3(.5, 64, .5), new Vec3(6.5, 64, .5), JADE, time);
            }
            int tick = view.trial().tick(level.getGameTime());
            if (tick >= 0 && tick < WARNING + LIVE) {
                for (var sheet : VEILS) if (Math.abs(eye.y - sheet.minY) < 20) curtain(ink, sheet, tick);
            }
        }
        if (eye.y > 50) {
            var lip = Vec3.atBottomCenterOf(RETURN);
            ripple(ink, lip, .52, joined ? JADE : GOLD, time);
            // From the flower's open south face point towards each missing stream, then the return pool.
            if (!view.shared().blue()) arrows(ink, new Vec3(14, 63.24, 2), new Vec3(8, 63.24, 2), JADE, time);
            if (!view.shared().gold()) arrows(ink, new Vec3(19, 63.24, 2), new Vec3(25, 63.24, 4), GOLD, time);
            if (joined && !view.personal().crossed() && !view.trial().active())
                arrows(ink, new Vec3(15, 63.24, 2), lip.add(0, .24, 0), JADE, time);
        }
        buffers.endBatch(type);
        pose.popPose();
    }

    private static void rain(Ink ink, Vec3 eye, double age, long seed) {
        var spring = Vec3.atBottomCenterOf(SPRING);
        double height = TOP.getY() - SPRING.getY();
        if (eye.y < 22) {
            ripple(ink, spring, 2.1, JADE, age);
            ripple(ink, spring, 1.45, GOLD, age + 12);
        }
        // Stratified azimuths and staggered travel keep the centre readable while looking straight up.
        int count = eye.horizontalDistanceSqr() > 28 * 28 ? 64 : 180;
        for (int i = 0; i < count; i++) {
            double angle = i * 2.39996 + (seed & 255) * .025;
            double radius = .74 + (i * 13 % 17) * .09;
            double y = (age * (.125 + .014 * (i % 9)) + (seed & 63) + i * 23.21) % height;
            if (Math.abs(eye.y - y) > 43) continue;
            var head = spring.add(radius * Math.cos(angle), y, radius * Math.sin(angle));
            if (eye.distanceToSqr(head) < 1) continue;
            int color = i % 7 == 0 ? GOLD : i % 3 == 0 ? JADE : 0x62CFFF;
            ink.line(head.add(0, -Math.min(y, .45 + .12 * (i % 6)), 0), head, .017F, color, 80);
            ink.line(head.add(0, -.10, 0), head, .036F, PEARL, 155);
        }
    }

    private static void curtain(Ink ink, AABB sheet, int tick) {
        double y = sheet.getCenter().y;
        boolean warning = tick < WARNING;
        int color = warning ? GOLD : LIVE_RED;
        int alpha = warning ? 70 + 70 * tick / WARNING : 160;
        float width = warning ? .024F : (float) (sheet.getYsize() / 2);
        for (double x = sheet.minX; x <= sheet.maxX; x += .5) {
            if (warning) {
                for (double z = sheet.minZ; z < sheet.maxZ; z += .75)
                    ink.line(new Vec3(x, y, z), new Vec3(x, y, Math.min(sheet.maxZ, z + .36)), width, color, alpha);
            } else {
                var a = new Vec3(x, y, sheet.minZ);
                var b = new Vec3(x, y, sheet.maxZ);
                ink.line(a, b, width, color, alpha);
                ink.line(a, b, .025F, 0xFFDF88, 185);
            }
        }
        // Closing edges show the time left before contact, even seen edge-on from the walk.
        double gap = warning ? .65 * (WARNING - tick) / WARNING : 0;
        for (double z : new double[]{sheet.minZ, sheet.maxZ}) {
            ink.line(new Vec3(sheet.minX, y, z), new Vec3(sheet.maxX, y, z), width, color, alpha);
            if (warning) ink.line(new Vec3(sheet.minX, y + gap, z), new Vec3(sheet.maxX, y + gap, z), .025F, GOLD, 120);
        }
    }

    private static void ripple(Ink ink, Vec3 floor, double radius, int color, double time) {
        var center = floor.add(0, .055, 0);
        for (int i = 0; i < 32; i++) {
            double angle = time * .025 + i * Math.PI / 16;
            var a = center.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
            var b = center.add(Math.cos(angle + .16) * radius, 0, Math.sin(angle + .16) * radius);
            ink.line(a, b, .026F, color, 145);
            if (i % 8 == 0) ink.line(a, a.add(0, .22, 0), .038F, PEARL, 130);
        }
    }

    private static void arrows(Ink ink, Vec3 a, Vec3 b, int color, double time) {
        var dir = b.subtract(a).normalize();
        var side = new Vec3(dir.z, 0, -dir.x).scale(.24);
        for (int i = 0; i < 4; i++) {
            var tip = a.lerp(b, (time / 50 + i * .25) % 1);
            var tail = tip.subtract(dir.scale(.44));
            ink.line(tail.add(side), tip, .034F, color, 160);
            ink.line(tail.subtract(side), tip, .034F, color, 160);
        }
    }

    static void hud(RenderGuiLayerEvent.Post event, BlockPos origin, View view) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.player.isSpectator() || view.personal().crossed()) return;
        var p = mc.player.position().subtract(Vec3.atLowerCornerOf(origin));
        var g = event.getGuiGraphics();
        int x = g.guiWidth() / 2, y = g.guiHeight() / 2 + 30;
        int tick = view.trial().tick(mc.level.getGameTime());
        Component line;
        int color = JADE;
        if (tick >= 0) {
            boolean warning = tick < WARNING, live = !warning && tick < WARNING + LIVE;
            int left = (warning ? WARNING : live ? WARNING + LIVE : PERIOD) - tick;
            int length = warning ? WARNING : live ? LIVE : REST;
            color = warning ? GOLD : live ? 0xFF7359 : JADE;
            var state = warning ? Component.translatable("message.gensokyou.inverse_rain.warning")
                    : live ? Component.translatable("message.gensokyou.inverse_rain.live")
                    : Component.translatable("message.gensokyou.inverse_rain.clear");
            line = Component.translatable("message.gensokyou.inverse_rain.run", view.trial().passed(), state, (left + 19) / 20);
            g.fill(x - 48, y + 11, x + 48, y + 13, 0xB0112029);
            g.fill(x - 48, y + 11, x - 48 + 96 * left / length, y + 13, color | 0xFF000000);
        } else if ((p.y >= 62 && p.y < 76 && p.x >= 3 && p.x <= 33 && Math.abs(p.z) < 16)
                || p.distanceToSqr(Vec3.atBottomCenterOf(ENTRY)) < 20) {
            var shared = view.shared();
            if (shared.joined()) line = Component.translatable("message.gensokyou.inverse_rain.restart");
            else if (shared.blue()) line = Component.translatable("message.gensokyou.inverse_rain.need_gold");
            else if (shared.gold()) line = Component.translatable("message.gensokyou.inverse_rain.need_blue");
            else line = Component.translatable("message.gensokyou.inverse_rain.need_both");
            if (!shared.joined() && p.y >= 62) line = Component.translatable("message.gensokyou.inverse_rain.rim", line);
        } else return;
        int w = mc.font.width(line) / 2 + 5;
        g.fill(x - w, y - 3, x + w, y + 10, 0xC5101F27);
        g.drawCenteredString(mc.font, line, x, y, color | 0xFF000000);
    }
}
