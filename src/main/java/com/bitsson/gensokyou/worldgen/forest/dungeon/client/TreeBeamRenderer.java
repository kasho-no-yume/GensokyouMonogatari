package com.bitsson.gensokyou.worldgen.forest.dungeon.client;

import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeBeamTrial;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeCacheBlockEntity;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeDungeonLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** Phase is derived from one server epoch; steady operation sends no particle/phase packets. */
public final class TreeBeamRenderer implements BlockEntityRenderer<TreeCacheBlockEntity> {
    public TreeBeamRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(TreeCacheBlockEntity cache, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int packedLight, int packedOverlay) {
        if (!cache.isMain() || cache.getLevel() == null) return;
        TreeBeamTrial.Phase phase = TreeBeamTrial.phase(cache.active(), cache.epoch(), cache.getLevel().getGameTime());
        if (phase == TreeBeamTrial.Phase.DORMANT || phase == TreeBeamTrial.Phase.REST) return;
        boolean live = phase == TreeBeamTrial.Phase.LIVE;
        long age = (cache.getLevel().getGameTime() - cache.epoch()) % TreeBeamTrial.CYCLE_TICKS;
        pose.pushPose();
        BlockPos local = TreeDungeonLayout.TRIAL_CACHE;
        pose.translate(-local.getX(), -local.getY(), -local.getZ());
        var fill = buffers.getBuffer(RenderType.debugFilledBox());
        for (TreeBeamTrial.Box beam : TreeBeamTrial.BEAMS) {
            // Instrument endpoints light first, before the thin full-path warning appears.
            for (double z : new double[]{beam.minZ(), beam.maxZ()}) {
                double x = (beam.minX() + beam.maxX()) / 2;
                double y = (beam.minY() + beam.maxY()) / 2;
                LevelRenderer.addChainedFilledBoxVertices(pose, fill,
                        x - .1, y - .1, z - .02, x + .1, y + .1, z + .02,
                        1F, live ? .4F : .85F, .08F, 1F);
            }
            if (live) {
                LevelRenderer.addChainedFilledBoxVertices(pose, fill,
                        beam.minX(), beam.minY(), beam.minZ(), beam.maxX(), beam.maxY(), beam.maxZ(),
                        1F, .18F, .08F, .9F);
            }
        }
        if (live || age >= TreeBeamTrial.EMITTER_CHARGE_TICKS) {
            var lines = buffers.getBuffer(RenderType.lines());
            for (TreeBeamTrial.Box beam : TreeBeamTrial.BEAMS) {
                // The same complete boxes are outlined during the non-damaging warning.
                LevelRenderer.renderLineBox(pose, lines,
                        new AABB(beam.minX(), beam.minY(), beam.minZ(), beam.maxX(), beam.maxY(), beam.maxZ()),
                        1F, live ? .7F : .85F, live ? .4F : .1F, live ? 1F : .65F);
            }
        }
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(TreeCacheBlockEntity cache) { return cache.isMain(); }

    @Override
    public int getViewDistance() { return 96; }

    @Override
    public AABB getRenderBoundingBox(TreeCacheBlockEntity cache) {
        BlockPos origin = cache.origin();
        return cache.isMain() ? new AABB(-12, 40, -4, 15, 48, 5).move(origin.getX(), origin.getY(), origin.getZ())
                : new AABB(cache.getBlockPos());
    }
}
