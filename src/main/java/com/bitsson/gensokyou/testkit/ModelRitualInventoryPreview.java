package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.item.PackedRitualItem;
import com.bitsson.gensokyou.registry.ModCreativeTabs;
import com.bitsson.gensokyou.registry.ModDataComponents;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.migration.MigrationToken;
import com.bitsson.gensokyou.ritual.migration.RitualMigration;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.opengl.GL11;
import org.joml.Vector3f;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Opt-in GUI bake/creative acceptance and paired 45-icon submission measurements. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ModelRitualInventoryPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.modelRitualInventoryPreview");
    private static boolean launched, finished;
    private static int age, stage;
    private static final List<Map<String, Object>> measurements = new ArrayList<>();

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || finished) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)
                    && mc.getOverlay() == null) {
                launched = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(4); mc.options.simulationDistance().set(6);
                mc.options.guiScale().set(4);
                mc.options.enableVsync().set(false); mc.getWindow().updateVsync(false);
                mc.options.framerateLimit().set(260); mc.getWindow().setFramerateLimit(260);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("inventory-" + UUID.randomUUID(),
                        new LevelSettings("Ritual inventory acceptance", GameType.CREATIVE, false,
                                Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1701, false, false),
                        registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), mc.screen);
                return;
            }
            if (mc.player != null) mc.getToasts().clear();
            if (mc.player == null || mc.level == null || mc.getOverlay() != null || stage >= 3 || ++age < 80) return;
            age = 0;
            if (stage == 0) {
                verifyModels(mc);
                var selected = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab");
                selected.setAccessible(true);
                selected.set(null, ModCreativeTabs.RITUAL_CORES_TAB.get());
                mc.setScreen(new CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), true) {
                    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                        super.render(graphics, -100, -100, partialTick);
                    }
                });
                if (mc.player.containerMenu.getSlot(0).getItem().isEmpty()) throw new IllegalStateException("Empty creative tab");
                org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 10, 10);
            } else if (stage == 1) {
                capture(mc, "creative-first-page");
                if (!(mc.screen instanceof CreativeModeInventoryScreen screen) || !screen.mouseScrolled(0, 0, 0, -99))
                    throw new IllegalStateException("Ritual creative tab did not scroll");
            } else {
                capture(mc, "creative-last-page");
                mc.setScreen(new BenchmarkScreen());
            }
            stage++;
        } catch (Exception error) {
            finished = true;
            Gensokyou.LOGGER.error("[RITUAL-INVENTORY] FAIL", error);
            mc.stop();
        }
    }

    private static void verifyModels(Minecraft mc) throws ReflectiveOperationException {
        var boundsClass = Class.forName("com.bitsson.gensokyou.client.renderer.ItemFixedBounds");
        var compute = boundsClass.getDeclaredMethod("compute", ItemStack.class, Level.class);
        compute.setAccessible(true);
        int original = 0, guiCount = 0;
        for (var layout : ModelRitualLayout.all()) {
            var stack = layout.coreStack();
            var resolved = mc.getItemRenderer().getModel(stack, mc.level, null, 0);
            var token = new MigrationToken(UUID.randomUUID(), layout.pattern(), layout.level());
            var migrated = RitualMigration.voucher(token);
            if (PackedRitualItem.displayLayout(migrated) != layout
                    || !migrated.getHoverName().equals(stack.getHoverName())
                    || mc.getItemRenderer().getModel(migrated, mc.level, null, 0) != resolved)
                throw new IllegalStateException("Migration appearance differs from creative core " + layout.id());
            if (!token.equals(migrated.get(ModDataComponents.RITUAL_MIGRATION.get()))
                    || migrated.has(ModDataComponents.MODEL_RITUAL_LAYOUT.get()) || ModelRitualCoreItem.layout(migrated) != null)
                throw new IllegalStateException("Migration voucher became a fresh core " + layout.id());
            var gui = resolved.applyTransform(ItemDisplayContext.GUI, new PoseStack(), false);
            int guiQuads = count(gui);
            if (guiQuads != 2) throw new IllegalStateException(layout.id() + " GUI quads=" + guiQuads);
            var sprite = "gensokyou:item/model_ritual_thumbnails/" + layout.id().getPath();
            if (gui.getQuads(null, null, RandomSource.create(42)).stream()
                    .anyMatch(quad -> !quad.getSprite().contents().name().toString().equals(sprite)))
                throw new IllegalStateException("Wrong thumbnail " + layout.id());
            for (var context : ItemDisplayContext.values()) {
                if (context == ItemDisplayContext.GUI) continue;
                if (count(resolved.applyTransform(context, new PoseStack(), false)) <= 2)
                    throw new IllegalStateException("Missing 3D item " + layout.id() + " " + context);
            }
            // Compare pedestal alignment against the original OBJ's FIXED transform.
            var base = resolved.applyTransform(ItemDisplayContext.NONE, new PoseStack(), false);
            var pose = new PoseStack();
            base.getTransforms().getTransform(ItemDisplayContext.FIXED).apply(false, pose);
            pose.translate(-.5F, -.5F, -.5F);
            float[] expected = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE};
            for (var quad : base.getQuads(null, null, RandomSource.create(42))) {
                var vertices = quad.getVertices();
                for (int i = 0; i < 4; i++) {
                    int offset = i * vertices.length / 4;
                    var point = new Vector3f(Float.intBitsToFloat(vertices[offset]), Float.intBitsToFloat(vertices[offset + 1]),
                            Float.intBitsToFloat(vertices[offset + 2]));
                    pose.last().pose().transformPosition(point);
                    expected[0] = Math.min(expected[0], point.y()); expected[1] = Math.max(expected[1], point.y());
                    expected[2] = Math.min(expected[2], point.z()); expected[3] = Math.max(expected[3], point.z());
                }
            }
            var actual = compute.invoke(null, stack, mc.level);
            var names = List.of("minY", "maxY", "minZ", "maxZ");
            for (int i = 0; i < names.size(); i++) {
                var field = boundsClass.getDeclaredField(names.get(i)); field.setAccessible(true);
                if (Math.abs(field.getFloat(actual) - expected[i]) > .00001F)
                    throw new IllegalStateException("FIXED alignment changed: " + layout.id() + " " + names.get(i));
            }
            original += count(resolved);
            guiCount += guiQuads;
        }
        var blank = new ItemStack(ModItems.PACKED_RITUAL_ITEM.get());
        var unknown = RitualMigration.voucher(new MigrationToken(UUID.randomUUID(), Gensokyou.id("unknown_ritual"), 0));
        if (PackedRitualItem.displayLayout(blank) != null || PackedRitualItem.displayLayout(unknown) != null
                || !blank.getHoverName().equals(unknown.getHoverName())
                || mc.getItemRenderer().getModel(blank, mc.level, null, 0) != mc.getItemRenderer().getModel(unknown, mc.level, null, 0))
            throw new IllegalStateException("Unknown migration voucher lost its fallback appearance");
        Gensokyou.LOGGER.info("[RITUAL-INVENTORY] Migration appearance PASS layouts={} (name, GUI/3D model, credential, fallback)",
                ModelRitualLayout.all().size());
        Gensokyou.LOGGER.info("[RITUAL-INVENTORY] Bake/FIXED PASS layouts={} originalQuads={} guiQuads={}",
                ModelRitualLayout.all().size(), original, guiCount);
    }

    private static int count(BakedModel model) {
        int count = model.getQuads(null, null, RandomSource.create(42)).size();
        for (var side : Direction.values()) count += model.getQuads(null, side, RandomSource.create(42)).size();
        return count;
    }

    private static void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), message -> {});
    }

    private static final class BenchmarkScreen extends Screen {
        private final List<ItemStack> stacks = ModelRitualLayout.all().stream().limit(45).map(ModelRitualLayout::coreStack).toList();
        private final List<Long> samples = new ArrayList<>();
        private int phase, frame;

        BenchmarkScreen() { super(Component.literal("Ritual GUI submission benchmark")); }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            graphics.fill(0, 0, width, height, 0xff24272e);
            graphics.drawString(font, "45 ritual icons / " + (legacy() ? "original OBJ" : "GUI thumbnails"), 12, 12, 0xffeeeeee);
            graphics.flush();
            long start = System.nanoTime();
            for (int i = 0; i < stacks.size(); i++) {
                var stack = stacks.get(i);
                var model = minecraft.getItemRenderer().getModel(stack, minecraft.level, null, 0);
                if (legacy()) model = model.applyTransform(ItemDisplayContext.NONE, new PoseStack(), false);
                // Match GuiGraphics.renderItem, including its per-item buffer flush.
                var pose = graphics.pose();
                pose.pushPose();
                pose.translate(20 + i % 9 * 24, 42 + i / 9 * 24, 150);
                pose.scale(16, -16, 16);
                boolean flat = !model.usesBlockLight();
                if (flat) Lighting.setupForFlatItems();
                minecraft.getItemRenderer().render(stack, ItemDisplayContext.GUI, false, pose,
                        graphics.bufferSource(), 15728880, OverlayTexture.NO_OVERLAY, model);
                graphics.flush();
                if (flat) Lighting.setupFor3DItems();
                pose.popPose();
            }
            long elapsed = System.nanoTime() - start;
            if (++frame <= 180) return;
            samples.add(elapsed);
            if (samples.size() < 360) return;
            samples.sort(Long::compare);
            var result = Map.<String, Object>of("phase", phase, "mode", legacy() ? "original_obj" : "thumbnail",
                    "icons", stacks.size(), "samples", samples.size(), "medianGuiMs", samples.get(180) / 1e6,
                    "p95GuiMs", samples.get(342) / 1e6);
            measurements.add(result);
            Gensokyou.LOGGER.info("[RITUAL-INVENTORY] GUI submission {}", result);
            if (++phase < 4) { samples.clear(); frame = 0; return; }
            try {
                var report = Map.of("layouts", ModelRitualLayout.all().size(), "gpu", GL11.glGetString(GL11.GL_RENDERER),
                        "framebuffer", minecraft.getWindow().getWidth() + "x" + minecraft.getWindow().getHeight(),
                        "guiScale", minecraft.getWindow().getGuiScale(), "measurements", measurements);
                Files.writeString(minecraft.gameDirectory.toPath().resolve("ritual-inventory-report.json"),
                        new GsonBuilder().setPrettyPrinting().create().toJson(report), StandardCharsets.UTF_8);
                Files.writeString(minecraft.gameDirectory.toPath().resolve("ritual-inventory-pass.txt"),
                        "RITUAL_INVENTORY PASS layouts=" + ModelRitualLayout.all().size(), StandardCharsets.UTF_8);
                finished = true;
                minecraft.stop();
            } catch (Exception error) {
                finished = true;
                Gensokyou.LOGGER.error("[RITUAL-INVENTORY] Cannot save acceptance", error);
                minecraft.stop();
            }
        }

        private boolean legacy() { return phase == 0 || phase == 3; }
        @Override public boolean isPauseScreen() { return false; }
    }

    private ModelRitualInventoryPreview() {}
}
