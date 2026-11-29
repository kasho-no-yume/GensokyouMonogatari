package com.bitsson.gensokyou.client;

import com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity;
import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.renderer.RitualGhostRenderTypes;
import com.bitsson.gensokyou.ritual.migration.MigrationPreview;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.*;

/** The placed package owns its preview; no held tool, client singleton or expiring marker is needed. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class PackedRitualPreviewRenderer implements BlockEntityRenderer<PackedRitualBlockEntity> {
    private static final float[] WHITE = {1F, 1F, 1F, .45F};
    private static final float[] RED = {1F, .2F, .2F, .55F};
    private static final Set<PackedRitualBlockEntity> FRAME_PREVIEWS = Collections.newSetFromMap(new WeakHashMap<>());

    public PackedRitualPreviewRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(PackedRitualBlockEntity packed, float partialTick, PoseStack pose,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        if (!packed.preview().isEmpty()) FRAME_PREVIEWS.add(packed);
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        var previews = List.copyOf(FRAME_PREVIEWS);
        FRAME_PREVIEWS.clear();
        var level = Minecraft.getInstance().level;
        if (level == null || previews.isEmpty()) return;
        // BER supplies culling; draw alongside the builder preview, after water/translucent blocks.
        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        for (var packed : previews) {
            if (packed.isRemoved() || packed.getLevel() != level || level.getBlockEntity(packed.getBlockPos()) != packed) continue;
            BlockPos pos = packed.getBlockPos();
            pose.pushPose();
            pose.translate(pos.getX(), pos.getY(), pos.getZ());
            renderPreview(packed, pose);
            pose.popPose();
        }
        pose.popPose();
    }

    private static void renderPreview(PackedRitualBlockEntity packed, PoseStack pose) {
        var level = packed.getLevel();
        if (level == null || packed.isRemoved() || packed.preview().isEmpty()) return;
        BlockPos anchor = packed.getBlockPos();
        var cells = MigrationPreview.classify(anchor, packed.preview(), level::getBlockState, level::hasChunkAt);
        var minecraft = Minecraft.getInstance();
        var buffers = minecraft.renderBuffers().bufferSource();
        var dispatcher = minecraft.getBlockRenderer();
        if (RitualGhostRenderTypes.ritualGhostShader != null) {
            RitualPreviewRenderer.setTint(WHITE);
            for (var cell : cells.pending()) {
                if (cell.state().getRenderShape() == RenderShape.MODEL) {
                    RitualPreviewRenderer.renderGhostState(dispatcher, pose, buffers, cell.pos().subtract(anchor), cell.state(), RitualGhostRenderTypes.GHOST);
                }
            }
            buffers.endBatch(RitualGhostRenderTypes.GHOST);
            RitualPreviewRenderer.setTint(RED);
            for (var cell : cells.conflicts()) {
                if (cell.state().getRenderShape() == RenderShape.MODEL) {
                    RitualPreviewRenderer.renderGhostState(dispatcher, pose, buffers, cell.pos().subtract(anchor), cell.state(), RitualGhostRenderTypes.GHOST_CONFLICT);
                }
            }
            buffers.endBatch(RitualGhostRenderTypes.GHOST_CONFLICT);
        }
        // Invisible/BE-rendered targets (including crystals) still need visible placement markers.
        var pendingLines = buffers.getBuffer(RenderType.lines());
        for (var cell : cells.pending()) {
            if (cell.state().getRenderShape() != RenderShape.MODEL) {
                LevelRenderer.renderLineBox(pose, pendingLines, new AABB(cell.pos().subtract(anchor)).inflate(.002), 1F, 1F, 1F, .6F);
            }
        }
        buffers.endBatch(RenderType.lines());
        // Always frame the occupied position, including AIR targets and same-material obstacles.
        var conflictLines = buffers.getBuffer(RitualConflictRenderer.OVERLAY_LINES);
        for (var cell : cells.conflicts()) {
            LevelRenderer.renderLineBox(pose, conflictLines, new AABB(cell.pos().subtract(anchor)).inflate(.002), 1F, .15F, .15F, 1F);
        }
        buffers.endBatch(RitualConflictRenderer.OVERLAY_LINES);
    }

    @Override
    public boolean shouldRenderOffScreen(PackedRitualBlockEntity packed) { return true; }

    @Override
    public AABB getRenderBoundingBox(PackedRitualBlockEntity packed) {
        BlockPos pos = packed.getBlockPos();
        return packed.previewBounds().move(pos.getX(), pos.getY(), pos.getZ());
    }
}
