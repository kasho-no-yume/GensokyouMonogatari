package com.bitsson.gensokyou.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.function.Function;

/** Keep the real offering against the velvet pad for every horizontal facing. */
public record MirrorOfferingRenderer<T extends BlockEntity>(Function<T, ItemStack> offering) implements BlockEntityRenderer<T> {
    @Override
    public void render(T be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var held = offering.apply(be);
        var level = be.getLevel();
        if (held.isEmpty() || level == null) return;
        Direction front = be.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        float scale = .48f;
        double y = 11 / 16.0 + .001 + scale * ItemFixedBounds.of(held, level).maxZ;
        pose.pushPose();
        pose.translate(.5 + front.getStepX() * 3 / 16.0, y, .5 + front.getStepZ() * 3 / 16.0);
        pose.mulPose(Axis.YP.rotationDegrees(180 - front.toYRot()));
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.scale(scale, scale, scale);
        Minecraft.getInstance().getItemRenderer().renderStatic(held, ItemDisplayContext.FIXED,
                LevelRenderer.getLightColor(level, be.getBlockPos().relative(front)), OverlayTexture.NO_OVERLAY,
                pose, buffers, level, (int) be.getBlockPos().asLong());
        pose.popPose();
    }
}
