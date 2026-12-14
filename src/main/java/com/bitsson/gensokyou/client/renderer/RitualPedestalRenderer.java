package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.entity.AliceDollEntity;
import com.bitsson.gensokyou.item.DollIdentity;
import com.bitsson.gensokyou.item.DollItem;
import com.bitsson.gensokyou.registry.ModEntityTypes;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.UUID;

/**
 * 祭品台渲染：默认祭品平躺静置于台面；所属仪式激活时悬浮、立起并绕纵轴旋转
 * （倾角随过渡进度从 90° 平躺渐变到 0° 竖直，无跳变）。
 * 使用 FIXED 上下文手动控制姿态（不受模型 ground 变换影响），
 * 光照采样台面上方一格（避免采到方块内部导致纯黑）。
 *
 * <p>姿态表现状态（过渡进度 / 自转相位）为纯客户端缓存，只在台面有物时存在：
 * 台面清空即清除，新物品从静置态起算（修复：旧实现状态冻结导致新物品暴旋）。
 * 自转由相位累积给出，MUST NOT 用「绝对游戏时间 × 进度」直接算角度。
 */
public class RitualPedestalRenderer implements BlockEntityRenderer<RitualPedestalBlockEntity> {

    /** 台面高度（祭品台为整砖，顶面 y=1）。 */
    private static final double SURFACE_Y = 1.0D;
    /** 静置态防 z-fighting 的极小离隙（不算悬浮）。 */
    private static final double REST_GAP = 0.001D;
    /** 激活立起时底缘离台间隙。 */
    private static final double ACTIVE_GAP = 0.06D;
    private static final float SPIN_DEGREES_PER_TICK = 1.2F;
    /** 每游戏刻的过渡速率（约 0.7 秒完成切换）。 */
    private static final float BLEND_PER_TICK = 0.06F;
    private static final float SCALE = 0.55F;

    /** 每台位的姿态表现状态：过渡进度（0..1）、上次时间、自转相位（度）。 */
    private static final class Pose {
        float progress;
        double lastTime;
        float spinDeg;
    }

    /** 客户端动画状态缓存：pos → 位姿状态（台面清空即移除）。 */
    private static final Map<BlockPos, Pose> ANIM = new WeakHashMap<>();

    /** Render-only doll instances; cleared whenever the owning client world changes. */
    private ClientLevel dollCacheLevel;
    private final Map<RitualPedestalBlockEntity, DollRenderEntry> dollRenderCache = new WeakHashMap<>();

    private record DollRenderEntry(long appearanceSeed, AliceDollEntity entity) {
    }

    public RitualPedestalRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(RitualPedestalBlockEntity blockEntity, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        BlockPos pos = blockEntity.getBlockPos();
        ItemStack held = blockEntity.getHeld();
        boolean dollWorking = blockEntity.isDollWorking();
        Level level = blockEntity.getLevel();
        if (dollCacheLevel != level) {
            dollRenderCache.clear();
            dollCacheLevel = level instanceof ClientLevel clientLevel ? clientLevel : null;
        }
        if (held.isEmpty() && !dollWorking) {
            // 台面清空（仪式吞食 / 玩家取走）：清除位姿状态，杜绝跨占位残留
            ANIM.remove(pos);
            dollRenderCache.remove(blockEntity);
            return;
        }
        if (blockEntity.getBlockState().getBlock() instanceof com.bitsson.gensokyou.block.ModelRitualPedestalBlock && level != null) {
            var link = com.bitsson.gensokyou.block.ModelRitualAssembly.link(level, pos);
            if (link == null) return;
            var layout = link.layout();
            var slot = layout.slots().stream().filter(s -> s.cell().equals(link.offset())).findFirst().orElse(null);
            if (slot == null) return;
            var animation = ModelRitualAnimations.runtime(layout, com.bitsson.gensokyou.block.ModelRitualAssembly.core(level, pos), level.getGameTime() + (double) partialTick);
            var bone = animation.locator(slot.id());
            double[] translation = animation.position(bone);
            float yaw = animation.offeringYaw(bone);
            int turns = com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.turns(layout.facing());
            var movement = com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.vector(
                    new net.minecraft.world.phys.Vec3(translation[0], translation[1], translation[2]), turns);
            poseStack.pushPose();
            poseStack.translate(.5 + slot.x() / 16 - link.offset().getX() + movement.x / 16,
                    slot.y() / 16 - link.offset().getY() + movement.y / 16,
                    .5 + slot.z() / 16 - link.offset().getZ() + movement.z / 16);
            if (blockEntity.dollSlot() && held.getItem() instanceof DollItem) {
                // Unkeyed offerings normally spin. Seated dolls face the conductor at the rotated layout origin.
                float seatedYaw = bone.tracks().containsKey("rotation") ? yaw - 90F * turns
                        : (float) Math.toDegrees(Math.atan2(-slot.x(), -slot.z()));
                poseStack.mulPose(Axis.YP.rotationDegrees(seatedYaw));
                poseStack.translate(-.5, -SURFACE_Y, -.5);
                var identity = held.get(com.bitsson.gensokyou.registry.ModDataComponents.DOLL_IDENTITY.get());
                if (dollWorking || identity != null && ClientDollFlights.away(identity.id())) {
                    dollRenderCache.remove(blockEntity);
                    renderSilk(poseStack, bufferSource, level.getGameTime() + partialTick, held);
                } else renderDoll(blockEntity, held, level, partialTick, poseStack, bufferSource, packedLight);
                poseStack.popPose();
                return;
            }
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw - 90F * turns));
            poseStack.scale(.48f,.48f,.48f);
            Minecraft.getInstance().getItemRenderer().renderStatic(held, ItemDisplayContext.FIXED,
                    LevelRenderer.getLightColor(level,pos.above()), packedOverlay, poseStack,bufferSource,level,(int)pos.asLong());
            poseStack.popPose();
            return;
        }
        double time = (level == null ? 0L : level.getGameTime()) + (double) partialTick;

        if (dollWorking) {
            ANIM.remove(pos);
            dollRenderCache.remove(blockEntity);
            renderSilk(poseStack, bufferSource, time, held);
            return;
        }

        if (held.getItem() instanceof DollItem) {
            renderDoll(blockEntity, held, level, partialTick, poseStack, bufferSource, packedLight);
            return;
        }

        dollRenderCache.remove(blockEntity);

        boolean active = blockEntity.isRituallyActive();
        Pose pose = ANIM.computeIfAbsent(pos, k -> {
            Pose p = new Pose();
            // 载入即按现状收敛：首次渲染不播放插值，避免"凭空起旋"
            p.progress = active ? 1F : 0F;
            p.lastTime = time;
            return p;
        });
        float dt = advanceProgress(pose, active, time);
        float blend = pose.progress;
        float eased = blend * blend * (3F - 2F * blend);
        // 自转相位：仅随激活进度累积；进度归零后冻结（不重置，避免平躺瞬间偏航跳变）
        if (eased > 0F) {
            pose.spinDeg = (pose.spinDeg + SPIN_DEGREES_PER_TICK * eased * dt) % 360F;
        }

        // 模型感知底缘对齐：实测该物品在 FIXED 上下文下的包围盒（含 display.fixed 与 -0.5 归中）
        ItemFixedBounds bounds = ItemFixedBounds.of(held, level);
        // 静置：θ=90° 放倒，竖直向对应模型 -Z，底缘 = y - SCALE*maxZ，贴台 + REST_GAP 防 z-fighting
        double restY = SURFACE_Y + REST_GAP + SCALE * bounds.maxZ;
        // 激活：θ=0 竖直立起，底缘 = y + SCALE*minY，保持 ACTIVE_GAP 离台
        double activeY = SURFACE_Y + ACTIVE_GAP - SCALE * bounds.minY;

        int light = level == null ? packedLight
                : LevelRenderer.getLightColor(level, pos.above());

        poseStack.pushPose();
        double y = restY + (activeY - restY) * eased
                + Math.sin(time * 0.08D) * 0.04D * eased;
        poseStack.translate(0.5D, y, 0.5D);
        // 先绕世界 Y 轴慢旋，倾角随进度立起：eased=0 平躺（FIXED 原始立牌放倒 90°）、eased=1 竖直
        poseStack.mulPose(Axis.YP.rotationDegrees(pose.spinDeg));
        poseStack.mulPose(Axis.XP.rotationDegrees(90F * (1F - eased)));
        poseStack.scale(SCALE, SCALE, SCALE);
        Minecraft.getInstance().getItemRenderer().renderStatic(held, ItemDisplayContext.FIXED,
                light, OverlayTexture.NO_OVERLAY, poseStack, bufferSource, level,
                (int) pos.asLong());
        poseStack.popPose();
    }

    /** Render an unspawned, client-local GeoEntity projection for a doll resting on its work stand. */
    private void renderDoll(RitualPedestalBlockEntity blockEntity, ItemStack held, Level level,
                            float partialTick, PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        if (!(level instanceof ClientLevel clientLevel)) {
            return;
        }
        DollIdentity identity = held.get(com.bitsson.gensokyou.registry.ModDataComponents.DOLL_IDENTITY.get());
        // Missing identities are initialized by the server when the stack enters a pedestal.
        // Never invent one on the client: the item component is the cross-client appearance source.
        if (identity == null) {
            return;
        }

        BlockPos pos = blockEntity.getBlockPos();
        long seed = identity.appearanceSeed();
        DollRenderEntry entry = dollRenderCache.get(blockEntity);
        if (entry == null || entry.appearanceSeed() != seed) {
            AliceDollEntity projection = ModEntityTypes.ALICE_DOLL.get().create(clientLevel);
            if (projection == null) {
                dollRenderCache.remove(blockEntity);
                return;
            }
            projection.setNoAi(true);
            projection.setNoGravity(true);
            projection.noPhysics = true;
            projection.setFlightAnimating(false);
            projection.setAppearance(AliceDollEntity.Appearance.randomFor(new UUID(0L, seed)));
            projection.setPos(pos.getX() + 0.5D, pos.getY() + SURFACE_Y, pos.getZ() + 0.5D);
            entry = new DollRenderEntry(seed, projection);
            dollRenderCache.put(blockEntity, entry);
        }

        AliceDollEntity projection = entry.entity();
        projection.tickCount = (int) (clientLevel.getGameTime() & 0x7FFFFFFFL);
        int light = LevelRenderer.getLightColor(clientLevel, pos.above());
        poseStack.pushPose();
        poseStack.translate(.5, SURFACE_Y, .5);
        Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(projection).render(projection,
                projection.getYRot(), partialTick, poseStack, buffers, light == 0 ? packedLight : light);
        poseStack.popPose();
    }

    /** 推进过渡进度并写入 pose，返回本帧游戏刻增量（clamp 防跳帧）；相位累积复用该增量。 */
    private static float advanceProgress(Pose pose, boolean target, double time) {
        double elapsed = Math.max(0.0D, Math.min(4.0D, time - pose.lastTime));
        pose.lastTime = time;
        float progress = pose.progress + (float) elapsed * BLEND_PER_TICK * (target ? 1F : -1F);
        pose.progress = Mth.clamp(progress, 0F, 1F);
        return (float) elapsed;
    }

    /** Client-local seven-color silk strands replace the pedestal item while its doll is away. */
    private static void renderSilk(PoseStack poseStack, MultiBufferSource buffers, double time, ItemStack held) {
        var id = held.get(com.bitsson.gensokyou.registry.ModDataComponents.DOLL_IDENTITY.get());
        if (id == null) return;
        int rgb = AliceDollGeoRenderer.silk(AliceDollEntity.Appearance.randomFor(new UUID(0, id.appearanceSeed())).color());
        int[] color = {rgb >> 16, rgb >> 8 & 255, rgb & 255};
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = poseStack.last();
        for (int strand = 0; strand < 2; strand++) {
            double phase = time * 0.09D + strand * Math.PI;
            double radius = 0.09D + strand * 0.006D;
            double previousX = 0.5D + Math.cos(phase) * radius;
            double previousY = 1.02D;
            double previousZ = 0.5D + Math.sin(phase) * radius;
            for (int segment = 1; segment <= 10; segment++) {
                double t = segment / 10.0D;
                double angle = phase + t * Math.PI * 3.2D;
                double x = 0.5D + Math.cos(angle) * radius;
                double y = 1.02D + t * 0.72D;
                double z = 0.5D + Math.sin(angle) * radius;
                emitSilkSegment(lines, pose, previousX, previousY, previousZ, x, y, z,
                        color);
                previousX = x;
                previousY = y;
                previousZ = z;
            }
        }
    }

    private static void emitSilkSegment(VertexConsumer lines, PoseStack.Pose pose,
                                        double ax, double ay, double az,
                                        double bx, double by, double bz, int[] color) {
        lines.addVertex(pose.pose(), (float) ax, (float) ay, (float) az)
                .setColor(color[0], color[1], color[2], 230)
                .setNormal(pose, 0.0F, 1.0F, 0.0F);
        lines.addVertex(pose.pose(), (float) bx, (float) by, (float) bz)
                .setColor(color[0], color[1], color[2], 230)
                .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }
}
