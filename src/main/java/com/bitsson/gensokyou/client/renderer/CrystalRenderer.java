package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.client.VisualPreferences;
import com.bitsson.gensokyou.block.entity.CrystalBlockEntity;
import com.bitsson.gensokyou.client.GensokyouTextures;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 无尽藏晶渲染器（BER）：1.5 格高、0.75 格宽的正菱形（四棱双锥 / octahedron）水晶，
 * 中心悬于方块上方，持续绕纵轴自转并轻微上下浮动。
 *
 * <p><b>几何：</b>上下两尖端 + 赤道正方形四顶点共 8 个三角棱面；每个棱面以退化四边形
 * （末顶点重复）输出。UV 按「上尖端→纹理上半、下尖端→纹理下半」映射，贴图纵向虹彩
 * 渐变天然对齐水晶纵轴。
 *
 * <p><b>表现层（顺序无关通道，规避半透明排序闪烁）：</b>
 * <ol>
 *   <li>外壳 {@link RenderType#entityTranslucent}（凸体单面裁剪：前向面互不重叠 → 排序
 *       无关），逐棱面混入缓慢轮转的虹彩；</li>
 *   <li>{@link DanmakuRenderTypes#additiveGlow} 略放大 1.08 倍的加法外晕，脉动呼吸；</li>
 *   <li>脚下灵焰：贴着托盘卷起的青紫灵气，逐晶错相，沿晶棱升腾；</li>
 *   <li>客户端本地彩色尘粒 + 偶发 END_ROD（MUST NOT 发服务端粒子包）。</li>
 * </ol>
 * 全部相位由 {@code gameTime} 本地推导（方块实体零数据、零网络包）；满亮度自发光。
 */
public class CrystalRenderer implements BlockEntityRenderer<CrystalBlockEntity> {

    /** 水晶总高（格）。底尖端贴方块底，上尖端抬到 1.5。 */
    private static final float TOTAL_HEIGHT = 1.5F;
    /** 赤道半径（格）：宽 0.75。 */
    private static final float RADIUS = 0.375F;
    /** 水晶几何中心高度（=总高一半，使底尖端落在 y=0）。 */
    private static final float CENTER_Y = TOTAL_HEIGHT * 0.5F;

    private static final float SPIN_DEGREES_PER_TICK = 0.7F;
    private static final float BOB_AMPLITUDE = 0.035F;
    private static final float BOB_SPEED = 0.08F;

    private static final int FULL_BRIGHT = 0xF000F0;

    private static final float AURA_HEIGHT = 2.46F;
    private static final float AURA_RADIUS = .71F;

    /** 虹彩棱镜四色，逐棱面轮转混合（青→紫→品红→蓝绿）。 */
    private static final int[] IRIS = { 0x6CD8FF, 0xAA80FF, 0xFF80E0, 0x80FFF0 };

    /** pos → 上次发射粒子的 gameTime：BER 逐帧回调，按 tick 去重（稳态每 tick 至多一次）。 */
    private static final Map<BlockPos, Long> LAST_PARTICLE_TICK = new WeakHashMap<>();

    public CrystalRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(CrystalBlockEntity blockEntity, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        Level level = blockEntity.getLevel();
        if (blockEntity.getBlockState().getValue(com.bitsson.gensokyou.block.CrystalBlock.CONCEALED)) {
            return;
        }
        double now = (level == null ? 0L : level.getGameTime()) + (double) partialTick;
        float time = (float) now;
        var attachment = level == null ? net.minecraft.world.phys.Vec3.ZERO
                : com.bitsson.gensokyou.ritual.model.WujinzangCrystalAttachment.offset(level, blockEntity.getBlockPos());
        poseStack.pushPose();
        poseStack.translate(attachment.x, attachment.y, attachment.z);
        boolean effects = VisualPreferences.enabled();
        if (effects) {
            BlockPos pos = blockEntity.getBlockPos();
            int tongues = 4 + VisualPreferences.count(8);
            FlameAuraGeometry.CRYSTAL.emit(new RitualGlow.Stroke(bufferSource.getBuffer(RitualGlow.SOFT), poseStack.last()),
                    .5F, .16F, .5F, AURA_RADIUS, AURA_HEIGHT, tongues, now, (pos.hashCode() & 255) * .137F, .9F);
            if (level != null) emitAmbientParticles(level, pos, attachment, level.getGameTime());
        }

        float bob = Mth.sin(time * BOB_SPEED) * BOB_AMPLITUDE;
        float spin = time * SPIN_DEGREES_PER_TICK;
        poseStack.pushPose();
        poseStack.translate(0.5D, CENTER_Y + bob, 0.5D);
        poseStack.mulPose(Axis.YP.rotationDegrees(spin));

        // ① 半透明外壳（凸体单面裁剪：前向面互不重叠 → 排序无关，无棱边闪烁）
        VertexConsumer shell = bufferSource.getBuffer(RenderType.entityTranslucent(GensokyouTextures.CRYSTAL));
        emitOctahedron(poseStack, shell, 1.0F, time, 235, 0.5F, 1.0F);

        // 加法层直接累加 RGB，限制晶面反光以保留青紫棱面。
        if (effects) {
            VertexConsumer halo = bufferSource.getBuffer(DanmakuRenderTypes.additiveGlow(GensokyouTextures.CRYSTAL));
            emitOctahedron(poseStack, halo, 1.08F, time, 255, 1.0F, .16F + .07F * Mth.sin(time * .09F));
        }

        poseStack.popPose();
        poseStack.popPose();
    }

    /**
     * 客户端本地环境尘粒：绕水晶/火焰缓慢上升的彩色光点 + 少量 END_ROD。
     * 按 gameTime 每 tick 去重（BER 逐帧调用），MUST NOT 走服务端粒子包。
     */
    private void emitAmbientParticles(Level level, BlockPos pos, net.minecraft.world.phys.Vec3 attachment, long gameTime) {
        if (Math.floorMod(gameTime + pos.hashCode(), 5) != 0) return;
        Long last = LAST_PARTICLE_TICK.put(pos, gameTime);
        if (last != null && last == gameTime) return;
        RandomSource random = level.getRandom();
        int color = IRIS[random.nextInt(IRIS.length)];
        double angle = random.nextDouble() * Math.PI * 2.0D;
        double radius = AURA_RADIUS * (0.3D + random.nextDouble() * 0.9D);
        level.addParticle(
                new DustParticleOptions(new Vector3f(
                        ((color >> 16) & 0xFF) / 255.0F,
                        ((color >> 8) & 0xFF) / 255.0F,
                        (color & 0xFF) / 255.0F), 0.7F + random.nextFloat() * 0.5F),
                pos.getX() + attachment.x + 0.5D + Math.cos(angle) * radius,
                pos.getY() + attachment.y + 0.1D + random.nextDouble() * (AURA_HEIGHT * 0.7D),
                pos.getZ() + attachment.z + 0.5D + Math.sin(angle) * radius,
                Math.cos(angle) * 0.01D, 0.03D + random.nextDouble() * 0.03D,
                Math.sin(angle) * 0.01D);
        if (random.nextFloat() < 0.08F) {
            double sparkAngle = random.nextDouble() * Math.PI * 2.0D;
            level.addParticle(ParticleTypes.END_ROD,
                    pos.getX() + attachment.x + 0.5D + Math.cos(sparkAngle) * AURA_RADIUS * 0.6D,
                    pos.getY() + attachment.y + 0.2D + random.nextDouble() * TOTAL_HEIGHT,
                    pos.getZ() + attachment.z + 0.5D + Math.sin(sparkAngle) * AURA_RADIUS * 0.6D,
                    0.0D, 0.03D, 0.0D);
        }
    }

    /**
     * 输出四棱双锥的 8 个棱面。{@code scale} 用于外晕的放大遍；
     * {@code alpha} 为该遍统一透明度，{@code irisMix} 为逐棱面虹彩色偏强度（0=纯白）。
     */
    private void emitOctahedron(PoseStack poseStack, VertexConsumer consumer, float scale,
                                float time, int alpha, float irisMix, float intensity) {
        float half = CENTER_Y * scale;
        float radius = RADIUS * scale;
        float[] ex = { radius, 0.0F, -radius, 0.0F };
        float[] ez = { 0.0F, radius, 0.0F, -radius };
        PoseStack.Pose pose = poseStack.last();
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            int color = mix(0, faceColor(i, time, irisMix), intensity);
            // 上半棱面：上尖端 → 赤道 E_j → E_i（外向 CCW）
            tri(consumer, pose,
                    0.0F, half, 0.0F, 0.5F, 0.0F,
                    ex[j], 0.0F, ez[j], 1.0F, 0.5F,
                    ex[i], 0.0F, ez[i], 0.0F, 0.5F,
                    color, alpha);
            // 下半棱面：下尖端 → 赤道 E_i → E_j（外向 CCW）
            tri(consumer, pose,
                    0.0F, -half, 0.0F, 0.5F, 1.0F,
                    ex[i], 0.0F, ez[i], 0.0F, 0.5F,
                    ex[j], 0.0F, ez[j], 1.0F, 0.5F,
                    color, alpha);
        }
    }

    /** 逐棱面颜色：虹彩四色随 gameTime 缓慢轮转，再按 {@code irisMix} 向白色靠拢。 */
    private static int faceColor(int face, float time, float irisMix) {
        int n = IRIS.length;
        float cycle = time * 0.02F;
        int base = Mth.floor(cycle);
        int c0 = IRIS[Math.floorMod(face + base, n)];
        int c1 = IRIS[Math.floorMod(face + base + 1, n)];
        int color = mix(c0, c1, cycle - base);
        return irisMix >= 1.0F ? color : mix(0xFFFFFF, color, irisMix);
    }

    private static void tri(VertexConsumer consumer, PoseStack.Pose pose,
                            float x0, float y0, float z0, float u0, float v0,
                            float x1, float y1, float z1, float u1, float v1,
                            float x2, float y2, float z2, float u2, float v2,
                            int color, int alpha) {
        float ax = x1 - x0, ay = y1 - y0, az = z1 - z0;
        float bx = x2 - x0, by = y2 - y0, bz = z2 - z0;
        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;
        float len = Mth.sqrt(nx * nx + ny * ny + nz * nz);
        if (len > 1.0E-5F) {
            nx /= len;
            ny /= len;
            nz /= len;
        } else {
            nx = 0.0F;
            ny = 1.0F;
            nz = 0.0F;
        }
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        // QUADS 模式：末顶点重复成退化四边形，等效一个三角面
        vertex(consumer, pose, x0, y0, z0, u0, v0, r, g, b, alpha);
        vertex(consumer, pose, x1, y1, z1, u1, v1, r, g, b, alpha);
        vertex(consumer, pose, x2, y2, z2, u2, v2, r, g, b, alpha);
        vertex(consumer, pose, x2, y2, z2, u2, v2, r, g, b, alpha);
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose,
                               float x, float y, float z, float u, float v,
                               int r, int g, int b, int a) {
        consumer.addVertex(pose.pose(), x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = (int) (ar + (br - ar) * t);
        int g = (int) (ag + (bg - ag) * t);
        int bl = (int) (ab + (bb - ab) * t);
        return (r << 16) | (g << 8) | bl;
    }

    /** 渲染包围盒覆盖水晶与灵焰全高，避免视角偏移时被裁剪。 */
    @Override
    public AABB getRenderBoundingBox(CrystalBlockEntity blockEntity) {
        var world = blockEntity.getLevel();
        var offset = world == null ? net.minecraft.world.phys.Vec3.ZERO
                : com.bitsson.gensokyou.ritual.model.WujinzangCrystalAttachment.offset(world, blockEntity.getBlockPos());
        return new AABB(blockEntity.getBlockPos()).move(offset).expandTowards(0, AURA_HEIGHT - 1, 0).inflate(.7);
    }
}
