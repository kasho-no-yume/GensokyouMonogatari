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
        int tier = packed.getBlockState().getValue(com.bitsson.gensokyou.block.PackedRitualBlock.MODEL_TIER);
        if (tier > 0 || packed.getBlockState().getValue(com.bitsson.gensokyou.block.PackedRitualBlock.MODEL_CORE))
            com.bitsson.gensokyou.client.renderer.RitualCoreRenderer.renderDormantCrystal(pose, bufferSource, tier, packedOverlay);
        if (!packed.preview().isEmpty()) FRAME_PREVIEWS.add(packed);
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        var previews = List.copyOf(FRAME_PREVIEWS);
        FRAME_PREVIEWS.clear();
        var level = Minecraft.getInstance().level;
        if (level == null || previews.isEmpty()) return;
        // BER supplies culling; draw model previews after water/translucent blocks.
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
        var modelLayout = com.bitsson.gensokyou.ritual.model.ModelRitualLayout.at(packed.preview().getOrDefault(BlockPos.ZERO, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
        if (RitualGhostRenderTypes.ritualGhostShader != null) {
            setTint(WHITE);
            if (modelLayout != null) {
                com.bitsson.gensokyou.client.renderer.ModelRitualRenderer.render(modelLayout,
                        packed.preview().get(BlockPos.ZERO), level.getGameTime(), pose, buffers,
                        net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, RitualGhostRenderTypes.GHOST);
            }
            for (var cell : modelLayout == null ? cells.pending() : List.<MigrationPreview.Cell>of()) {
                if (cell.state().getRenderShape() == RenderShape.MODEL) {
                    renderGhostState(dispatcher, pose, buffers, cell.pos().subtract(anchor), cell.state(), RitualGhostRenderTypes.GHOST);
                }
            }
            buffers.endBatch(RitualGhostRenderTypes.GHOST);
            setTint(RED);
            for (var cell : modelLayout == null ? cells.conflicts() : List.<MigrationPreview.Cell>of()) {
                if (cell.state().getRenderShape() == RenderShape.MODEL) {
                    renderGhostState(dispatcher, pose, buffers, cell.pos().subtract(anchor), cell.state(), RitualGhostRenderTypes.GHOST_CONFLICT);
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

    private static void setTint(float[] tint) {
        if (RitualGhostRenderTypes.tintUniform != null)
            RitualGhostRenderTypes.tintUniform.set(tint[0], tint[1], tint[2], tint[3]);
    }

    private static void renderGhostState(net.minecraft.client.renderer.block.BlockRenderDispatcher dispatcher,
            PoseStack pose, MultiBufferSource buffers, BlockPos target,
            net.minecraft.world.level.block.state.BlockState state, RenderType type) {
        pose.pushPose();
        pose.translate(target.getX(), target.getY(), target.getZ());
        dispatcher.renderSingleBlock(state, pose, buffers, LightTexture.FULL_BRIGHT,
                net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
                net.neoforged.neoforge.client.model.data.ModelData.EMPTY, type);
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(PackedRitualBlockEntity packed) {
        BlockPos pos = packed.getBlockPos();
        return packed.previewBounds().move(pos.getX(), pos.getY(), pos.getZ());
    }
}
