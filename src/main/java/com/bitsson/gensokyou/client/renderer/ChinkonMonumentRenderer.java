package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;

/** All meshes are baked once; the authored linear idle tracks advance locally without network ticks. */
public final class ChinkonMonumentRenderer {
    private static final boolean PERF = Boolean.getBoolean("gensokyou.modelRitualPerf");
    private static ModelResourceLocation model(ModelRitualLayout layout, ModelRitualLayout.Bone bone) {
        return ModelResourceLocation.standalone(Gensokyou.id("block/" + layout.id().getPath() + "/" + bone.name()));
    }
    public static void register(ModelEvent.RegisterAdditional event) {
        for (var layout : ModelRitualLayout.all()) for (var bone : layout.bones()) if (bone.mesh()) event.register(model(layout, bone));
    }
    public static void verifyBake(ModelEvent.BakingCompleted event) {
        if (net.neoforged.fml.loading.FMLEnvironment.production) return;
        for (var layout : ModelRitualLayout.all()) {
            int faces = 0;
            for (var bone : layout.bones()) {
                if (!bone.mesh()) continue;
                var mesh = event.getModels().get(model(layout, bone));
                if (mesh == null) throw new IllegalStateException("Missing model mesh " + model(layout, bone));
                var quads = mesh.getQuads(null, null, net.minecraft.util.RandomSource.create(0));
                if (quads.isEmpty() || quads.stream().anyMatch(q -> !q.getSprite().contents().name().equals(layout.atlas())))
                    throw new IllegalStateException("Missing textured model quads " + model(layout, bone));
                faces += quads.size();
            }
            Gensokyou.LOGGER.info("Model ritual {} T{}: {} textured authored quads baked", layout.id(), layout.level(), faces);
        }
    }
    public static void render(BlockState state, double ticks, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var layout = ModelRitualLayout.at(state);
        if (layout != null) render(layout, state, ticks, pose, buffers, light, overlay, Sheets.cutoutBlockSheet());
    }
    public static void render(ModelRitualLayout layout, BlockState state, double ticks, PoseStack pose,
                              MultiBufferSource buffers, int light, int overlay, RenderType type) {
        render(layout, state, ticks, pose, buffers, light, overlay, type, false);
    }
    public static boolean burning(com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity core) {
        if (core == null) return false;
        var state = core.renderState();
        return state.enabled() && state.kind() == com.bitsson.gensokyou.ritual.RitualRenderState.KIND_KAGUTSUICHI
                && (state.movingMask() & com.bitsson.gensokyou.ritual.RitualRenderState.MASK_KAGUTSUCHI_BURNING) != 0;
    }
    public static void render(ModelRitualLayout layout, BlockState state, double ticks, PoseStack pose,
                              MultiBufferSource buffers, int light, int overlay, RenderType type, boolean burning) {
        if (PERF) com.bitsson.gensokyou.testkit.ModelRitualPerformance.submitted();
        var minecraft = Minecraft.getInstance();
        double seconds = (ticks / 20) % layout.period(burning);
        var consumer = buffers.getBuffer(type);
        for (var bone : layout.bones(burning)) {
            if (!bone.mesh()) continue;
            pose.pushPose();
            double x = .5 + bone.x() / 16, y = bone.y() / 16, z = .5 + bone.z() / 16;
            double[] position = bone.sample("position", seconds), rotation = bone.sample("rotation", seconds), scale = bone.sample("scale", seconds);
            pose.translate(position[0] / 16, position[1] / 16, position[2] / 16);
            pose.translate(x, y, z);
            pose.mulPose(Axis.ZP.rotationDegrees((float) rotation[2]));
            pose.mulPose(Axis.YP.rotationDegrees((float) rotation[1]));
            pose.mulPose(Axis.XP.rotationDegrees((float) rotation[0]));
            pose.scale((float) scale[0], (float) scale[1], (float) scale[2]);
            pose.translate(-x, -y, -z);
            minecraft.getBlockRenderer().getModelRenderer().renderModel(pose.last(), consumer, state,
                    minecraft.getModelManager().getModel(model(layout, bone)), 1, 1, 1, light, overlay,
                    net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
            pose.popPose();
        }
    }
    private ChinkonMonumentRenderer() {}
}
