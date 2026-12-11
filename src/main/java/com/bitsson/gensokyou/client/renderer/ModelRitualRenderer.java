package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.ritual.model.ModelRitualAnimation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;

/** All meshes are baked once; the authored linear idle tracks advance locally without network ticks. */
public final class ModelRitualRenderer {
    public static void orient(PoseStack pose, ModelRitualLayout layout) {
        int turns = com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.turns(layout.facing());
        if (turns == 0) return;
        pose.translate(.5, 0, .5);
        pose.mulPose(Axis.YP.rotationDegrees(-90F * turns));
        pose.translate(-.5, 0, -.5);
    }
    private static final boolean PERF = Boolean.getBoolean("gensokyou.modelRitualPerf");
    private static ModelResourceLocation model(ModelRitualLayout layout, ModelRitualLayout.Bone bone) {
        return ModelResourceLocation.standalone(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                layout.id().getNamespace(), "block/" + layout.id().getPath() + "/" + bone.name()));
    }
    private static java.util.Collection<ModelRitualLayout.Bone> meshBones(ModelRitualLayout layout) {
        var bones = new java.util.LinkedHashMap<String, ModelRitualLayout.Bone>();
        for (var name : layout.clipNames()) for (var bone : layout.clip(name).bones())
            if (bone.mesh()) bones.putIfAbsent(bone.name(), bone);
        return bones.values();
    }
    public static void register(ModelEvent.RegisterAdditional event) {
        for (var layout : ModelRitualLayout.all()) for (var bone : meshBones(layout)) event.register(model(layout, bone));
    }
    public static void verifyBake(ModelEvent.BakingCompleted event) {
        ModelRitualStaticMeshes.clear();
        KagutsuchiFlameRenderer.clear();
        if (net.neoforged.fml.loading.FMLEnvironment.production) return;
        for (var layout : ModelRitualLayout.all()) {
            int faces = 0;
            for (var bone : meshBones(layout)) {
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
        render(ModelRitualAnimations.preview(layout, ticks), state, pose, buffers, light, overlay, type);
    }
    public static void render(ModelRitualAnimation animation, BlockState state, PoseStack pose,
                               MultiBufferSource buffers, int light, int overlay, RenderType type) {
        render(animation, state, pose, buffers, light, overlay, type, false);
    }
    public static void renderWorld(ModelRitualAnimation animation, BlockState state, PoseStack pose,
                                   MultiBufferSource buffers, int light, int overlay) {
        render(animation, state, pose, buffers, light, overlay, Sheets.cutoutBlockSheet(), true);
    }
    private static void render(ModelRitualAnimation animation, BlockState state, PoseStack pose,
                               MultiBufferSource buffers, int light, int overlay, RenderType type, boolean world) {
        if (PERF) com.bitsson.gensokyou.testkit.client.ModelRitualPerformance.submitted();
        var minecraft = Minecraft.getInstance();
        var layout = animation.layout();
        pose.pushPose();
        orient(pose, layout);
        for (var bone : animation.clip().bones()) {
            if (!bone.mesh() || !ModelRitualAnimations.visible(layout, bone)) continue;
            var renderType = bone.name().equals("visual_water")
                    ? Sheets.translucentCullBlockSheet() : type;
            if (world && ModelRitualStaticMeshes.draw(layout, bone, model(layout, bone), state,
                    pose, buffers, light, overlay, renderType)) continue;
            var consumer = buffers.getBuffer(renderType);
            pose.pushPose();
            double x = .5 + bone.x() / 16, y = bone.y() / 16, z = .5 + bone.z() / 16;
            double[] position = animation.position(bone), rotation = animation.rotation(bone), scale = animation.scale(bone);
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
        pose.popPose();
    }
    private ModelRitualRenderer() {}
}
