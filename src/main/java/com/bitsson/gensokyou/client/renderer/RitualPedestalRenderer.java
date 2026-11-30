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
        if (blockEntity.getBlockState().getBlock() instanceof com.bitsson.gensokyou.block.ChinkonMonumentPedestalBlock && level != null) {
            var link = com.bitsson.gensokyou.block.ChinkonMonumentAssembly.link(level, pos);
            if (link == null) return;
            var layout = link.layout();
            var slot = layout.slots().stream().filter(s -> s.cell().equals(link.offset())).findFirst().orElse(null);
            if (slot == null) return;
            boolean burning = ChinkonMonumentRenderer.burning(com.bitsson.gensokyou.block.ChinkonMonumentAssembly.core(level, pos));
            var bone = layout.bones(burning).stream().filter(b -> b.name().equals("slot_" + slot.id())).findFirst().orElse(null);
            double seconds = ((level.getGameTime() + partialTick) / 20) % layout.period(burning);
            double[] translation = bone == null ? new double[]{0, 1.6 * (1 - Math.abs(2 * seconds / layout.period(burning) - 1)), 0} : bone.sample("position", seconds);
            float yaw = bone != null && bone.tracks().containsKey("rotation") ? (float) bone.sample("rotation", seconds)[1]
                    : (float) (360 * seconds / layout.period(burning));
            poseStack.pushPose();
            poseStack.translate(.5 + slot.x() / 16 - link.offset().getX() + translation[0] / 16,
                    slot.y() / 16 - link.offset().getY() + translation[1] / 16,
                    .5 + slot.z() / 16 - link.offset().getZ() + translation[2] / 16);
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            poseStack.scale(.48f,.48f,.48f);
            Minecraft.getInstance().getItemRenderer().renderStatic(held, ItemDisplayContext.FIXED,
                    LevelRenderer.getLightColor(level,pos.above()), packedOverlay, poseStack,bufferSource,level,(int)pos.asLong());
            poseStack.popPose();
            return;
        }
        double time = (level == null ? 0L : level.getGameTime()) + partialTick;

        if (dollWorking) {
            ANIM.remove(pos);
            dollRenderCache.remove(blockEntity);
            renderSilk(poseStack, bufferSource, time);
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
        Minecraft.getInstance().getEntityRenderDispatcher().render(projection,
                0.5D, SURFACE_Y, 0.5D, projection.getYRot(), partialTick,
                poseStack, buffers, light == 0 ? packedLight : light);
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
    private static void renderSilk(PoseStack poseStack, MultiBufferSource buffers, double time) {
        int[][] colors = {
                {255, 75, 92}, {255, 157, 69}, {255, 225, 86}, {100, 222, 128},
                {84, 190, 255}, {116, 121, 255}, {218, 116, 255}
        };
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = poseStack.last();
        for (int strand = 0; strand < colors.length; strand++) {
            double phase = time * 0.09D + strand * Math.PI * 2.0D / colors.length;
            double radius = 0.09D + strand * 0.006D;
            double previousX = 0.5D + Math.cos(phase) * radius;
            double previousY = 1.02D;
            double previousZ = 0.5D + Math.sin(phase) * radius;
            for (int segment = 1; segment <= 24; segment++) {
                double t = segment / 24.0D;
                double angle = phase + t * Math.PI * 3.2D;
                double x = 0.5D + Math.cos(angle) * radius;
                double y = 1.02D + t * 0.72D;
                double z = 0.5D + Math.sin(angle) * radius;
                emitSilkSegment(lines, pose, previousX, previousY, previousZ, x, y, z,
                        colors[strand]);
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
