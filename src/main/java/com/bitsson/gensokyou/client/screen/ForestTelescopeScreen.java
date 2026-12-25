package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.landmark.ForestTelescope;
import com.bitsson.gensokyou.network.ForestTelescopePayload;
import com.bitsson.gensokyou.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** Local etched lens and broken-crown silhouette, independent of terrain rendering distance. */
public final class ForestTelescopeScreen extends Screen {
    private final ForestTelescopePayload snapshot;
    private final Optional<ForestTelescope.Bearing> target;
    private double yaw;
    private double pitch;

    private ForestTelescopeScreen(ForestTelescopePayload snapshot, float yaw, float pitch) {
        super(Component.translatable("gui.gensokyou.forest_telescope.title"));
        this.snapshot = snapshot;
        this.target = snapshot.sight().map(sight -> ForestTelescope.bearing(snapshot.telescope(), sight));
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public static void open(ForestTelescopePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null
                || !mc.level.dimension().location().equals(payload.dimension())
                || !mc.level.hasChunkAt(payload.telescope())
                || !mc.level.getBlockState(payload.telescope()).is(ModBlocks.FOREST_TELESCOPE.get())) return;
        mc.setScreen(new ForestTelescopeScreen(payload, mc.player.getYRot(), mc.player.getXRot()));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        var pos = snapshot.telescope();
        if (minecraft == null || minecraft.player == null || minecraft.level == null
                || !minecraft.player.isAlive()
                || !minecraft.level.dimension().location().equals(snapshot.dimension())
                || minecraft.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)
                > ForestTelescope.MAX_USE_DISTANCE_SQUARED
                || !minecraft.level.hasChunkAt(pos)
                || !minecraft.level.getBlockState(pos).is(ModBlocks.FOREST_TELESCOPE.get())) {
            onClose();
        }
    }

    private void turn(double deltaYaw, double deltaPitch) {
        yaw = ForestTelescope.wrap(yaw + deltaYaw);
        pitch = Math.clamp(pitch + deltaPitch, -90.0, 90.0);
        applyFacing();
    }

    private void applyFacing() {
        if (minecraft != null && minecraft.player != null
                && minecraft.level != null
                && minecraft.level.dimension().location().equals(snapshot.dimension())) {
            // Vanilla LocalPlayer sends this rotation normally; no custom C2S target/teleport packet.
            minecraft.player.setYRot((float) yaw);
            minecraft.player.setXRot((float) pitch);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return button == GLFW.GLFW_MOUSE_BUTTON_LEFT || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        turn(dragX * 0.15, dragY * 0.15);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        double step = hasShiftDown() ? 0.25 : 2.0;
        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> turn(-step, 0);
            case GLFW.GLFW_KEY_RIGHT -> turn(step, 0);
            case GLFW.GLFW_KEY_UP -> turn(0, -step);
            case GLFW.GLFW_KEY_DOWN -> turn(0, step);
            default -> { return super.keyPressed(keyCode, scanCode, modifiers); }
        }
        return true;
    }

    @Override
    public void removed() { applyFacing(); }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int cx = width / 2;
        int cy = height / 2 - 4;
        int radius = Math.max(8, Math.min(width - 24, height - 78) / 2);
        graphics.fill(0, 0, width, height, 0xFF070A0A);
        for (int y = -radius; y <= radius; y++) {
            int half = (int) Math.sqrt(radius * radius - y * y);
            graphics.fill(cx - half, cy + y, cx + half + 1, cy + y + 1, 0xFF75877C);
        }

        target.filter(bearing -> bearing.visible(yaw, pitch)).ifPresent(bearing -> {
            double pixelsPerDegree = radius / ForestTelescope.HALF_FIELD_DEGREES;
            int x = cx + (int) Math.round(bearing.yawOffset(yaw) * pixelsPerDegree);
            int y = cy + (int) Math.round(bearing.pitchOffset(pitch) * pixelsPerDegree);
            if (snapshot.sight().orElseThrow().inverseRain()) inverseRain(graphics, x, y, radius / 105.0);
            else silhouette(graphics, x, y, radius / 105.0);
        });

        // Mask the silhouette to the round glass without a texture, remote world or remote camera.
        for (int y = -radius; y <= radius; y++) {
            int half = (int) Math.sqrt(radius * radius - y * y);
            graphics.fill(0, cy + y, cx - half, cy + y + 1, 0xFF070A0A);
            graphics.fill(cx + half + 1, cy + y, width, cy + y + 1, 0xFF070A0A);
        }
        graphics.fill(0, 0, width, cy - radius, 0xFF070A0A);
        graphics.fill(0, cy + radius + 1, width, height, 0xFF070A0A);

        int ink = 0xFFCED6B6;
        graphics.fill(cx - radius + 8, cy, cx - 7, cy + 1, ink);
        graphics.fill(cx + 8, cy, cx + radius - 7, cy + 1, ink);
        graphics.fill(cx, cy - radius + 8, cx + 1, cy - 7, ink);
        graphics.fill(cx, cy + 8, cx + 1, cy + radius - 7, ink);
        for (int i = -3; i <= 3; i++) {
            if (i == 0) continue;
            int tick = i * radius / 4;
            graphics.fill(cx + tick, cy - 3, cx + tick + 1, cy + 4, ink);
            graphics.fill(cx - 3, cy + tick, cx + 4, cy + tick + 1, ink);
        }
        graphics.drawCenteredString(font, title, cx, 8, ink);
        graphics.drawCenteredString(font,
                Component.translatable("gui.gensokyou.forest_telescope.heading",
                        String.format(Locale.ROOT, "%.1f", ForestTelescope.wrap(yaw)),
                        String.format(Locale.ROOT, "%.1f", pitch)),
                cx, height - 32, ink);
        var lines = font.split(Component.translatable("gui.gensokyou.forest_telescope.controls"), width - 12);
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawCenteredString(font, lines.get(i), cx, height - 18 + i * font.lineHeight, ink);
        }
    }

    private static void inverseRain(GuiGraphics g, int x, int y, double s) {
        // View from the shop: charred western splinter, open cleft, stepped live crown and low windfall.
        int bark = 0xFF293B35, leaves = 0xFF334F44, light = 0xFF446354;
        polygon(g, x, y, s, bark, -50, 70, -22, 56, -12, 41, -15, 22, -34, 10, -40, -4, -30, 6,
                -17, 11, -26, -11, -24, -17, -18, -6, -15, -19, -12, -2, -5, 15, 1, 21, 4, 6,
                18, -13, 31, -8, 18, 10, 15, 31, 38, 19, 32, 32, 17, 42, 24, 57, 44, 72);
        polygon(g, x, y, s, 0xFFB5AE84, -24, -13, -20, -5, -19, 0, -13, 7, -17, 5, -23, -3);
        polygon(g, x, y, s, leaves, -9, -8, -5, -21, 6, -24, 12, -30, 30, -26, 34, -18, 46, -15,
                50, -5, 45, 0, 43, 9, 41, 0, 33, -3, 24, 0, 23, 6, 20, -1, 12, -5, 6, 0, 5, -6);
        polygon(g, x, y, s, light, -6, -17, 3, -25, 16, -25, 22, -20, 34, -18, 29, -12, 9, -14, 1, -10);
        polygon(g, x, y, s, leaves, 24, 21, 30, 14, 43, 12, 49, 17, 46, 24, 39, 25, 36, 31, 35, 23);
        polygon(g, x, y, s, leaves, -48, 38, -45, 28, -36, 24, -28, 30, -25, 38, -15, 42, -13, 48, -36, 37);
        polygon(g, x, y, s, 0xFFA7B597, 9, 48, 17, 42, 24, 42, 30, 48);
    }

    private static void silhouette(GuiGraphics graphics, int x, int y, double scale) {
        // Thick hollow bole, two uneven lightning forks and the off-centre living crown.
        polygon(graphics, x, y, scale, 0xFF293B35,
                -21, 53, -15, 8, -20, -17, -11, -36, 2, -32, 13, -10, 18, 54);
        polygon(graphics, x, y, scale, 0xFF334A3D,
                -3, -22, 4, -35, 24, -42, 40, -38, 50, -26, 43, -17, 23, -13, 8, -17);
        polygon(graphics, x, y, scale, 0xFFB8BC9B,
                -13, -14, -23, -39, -20, -60, -17, -45, -18, -35, -6, -18);
        polygon(graphics, x, y, scale, 0xFFA8B093,
                -21, -33, -34, -47, -30, -46, -19, -38);
        polygon(graphics, x, y, scale, 0xFFA8B093,
                1, -22, 8, -44, 20, -53, 13, -42, 8, -20);
    }

    private static void polygon(GuiGraphics graphics, int ox, int oy, double scale, int color, int... points) {
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (int i = 0; i < points.length; i += 2) {
            points[i] = ox + (int) Math.round(points[i] * scale);
            points[i + 1] = oy + (int) Math.round(points[i + 1] * scale);
            minY = Math.min(minY, points[i + 1]);
            maxY = Math.max(maxY, points[i + 1]);
        }
        double[] crossings = new double[points.length / 2];
        for (int y = minY; y < maxY; y++) {
            int count = 0;
            for (int i = 0; i < points.length; i += 2) {
                int j = (i + 2) % points.length;
                int ay = points[i + 1], by = points[j + 1];
                if ((ay <= y && by > y) || (by <= y && ay > y)) {
                    crossings[count++] = points[i] + (double) (y - ay) * (points[j] - points[i]) / (by - ay);
                }
            }
            Arrays.sort(crossings, 0, count);
            for (int i = 0; i + 1 < count; i += 2) {
                graphics.fill((int) Math.ceil(crossings[i]), y, (int) Math.ceil(crossings[i + 1]), y + 1, color);
            }
        }
    }
}
