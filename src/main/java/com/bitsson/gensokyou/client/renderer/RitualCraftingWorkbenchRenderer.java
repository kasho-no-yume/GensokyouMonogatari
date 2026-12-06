package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.RitualCraftingWorkbenchBlock;
import com.bitsson.gensokyou.block.entity.RitualCraftingWorkbenchBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.ModelEvent;

/** Static desk geometry is chunk-baked; only the three paper charms animate here. */
public final class RitualCraftingWorkbenchRenderer implements BlockEntityRenderer<RitualCraftingWorkbenchBlockEntity> {
    private static ModelResourceLocation model(int n) {
        return ModelResourceLocation.standalone(Gensokyou.id("block/ritual_crafting_workbench/charm_" + n));
    }
    public RitualCraftingWorkbenchRenderer(BlockEntityRendererProvider.Context context) {}
    public static void register(ModelEvent.RegisterAdditional event) {
        for (int n = 0; n < 3; n++) event.register(model(n));
    }
    public static void verifyBake(ModelEvent.BakingCompleted event) {
        for (int n = 0; n < 3; n++) {
            var mesh = event.getModels().get(model(n));
            if (mesh == null || mesh.getQuads(null, null, net.minecraft.util.RandomSource.create(0)).isEmpty())
                throw new IllegalStateException("Missing workbench charm mesh " + n);
        }
    }
    @Override public void render(RitualCraftingWorkbenchBlockEntity bench, float partialTick, PoseStack pose,
                                 MultiBufferSource buffers, int light, int overlay) {
        if (bench.getLevel() == null) return;
        var state = bench.getBlockState();
        int turn = switch (state.getValue(RitualCraftingWorkbenchBlock.FACING)) {
            case WEST -> 90; case NORTH -> 180; case EAST -> 270; default -> 0;
        };
        double phase = ((bench.getLevel().getGameTime() % 120) + partialTick) / 30.0;
        double swing = phase <= 1 ? phase : phase <= 3 ? 2 - phase : phase - 4;
        pose.pushPose(); pose.translate(.5, 0, .5); pose.mulPose(Axis.YP.rotationDegrees(-turn)); pose.translate(-.5, 0, -.5);
        for (int n = 0; n < 3; n++) {
            double x = .5 + (n - 1) * 10.5 / 16, y = 25.4 / 16, z = .5 - 17.9 / 16;
            pose.pushPose(); pose.translate(x, y, z);
            pose.mulPose(Axis.XP.rotationDegrees((float) (swing * (n % 2 == 0 ? 5 : -4))));
            pose.translate(-x, -y, -z);
            var mc = Minecraft.getInstance();
            mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()),
                    state, mc.getModelManager().getModel(model(n)), 1, 1, 1, light, overlay,
                    net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
            pose.popPose();
        }
        pose.popPose();
    }
    @Override public AABB getRenderBoundingBox(RitualCraftingWorkbenchBlockEntity bench) {
        return new AABB(bench.getBlockPos()).inflate(1, 1, 1);
    }
}
