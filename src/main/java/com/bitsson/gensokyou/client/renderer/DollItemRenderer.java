package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.entity.AliceDollEntity;
import com.bitsson.gensokyou.registry.ModDataComponents;
import com.bitsson.gensokyou.registry.ModEntityTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

import java.util.LinkedHashMap;
import java.util.UUID;

/** Read-only client models for the catalogue, hands and terminal portraits. */
public final class DollItemRenderer extends BlockEntityWithoutLevelRenderer {
    public static final IClientItemExtensions EXTENSION = new IClientItemExtensions() {
        private DollItemRenderer renderer;
        @Override public BlockEntityWithoutLevelRenderer getCustomRenderer() {
            if (renderer == null) renderer = new DollItemRenderer(Minecraft.getInstance());
            return renderer;
        }
    };
    private final LinkedHashMap<Long, AliceDollEntity> models = new LinkedHashMap<>(128, .75f, true);

    private DollItemRenderer(Minecraft mc) { super(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels()); }

    @Override public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose,
                                       MultiBufferSource buffers, int light, int overlay) {
        var mc = Minecraft.getInstance();
        if (!models.isEmpty() && models.firstEntry().getValue().level() != mc.level) models.clear();
        if (mc.level == null) return;
        var identity = stack.get(ModDataComponents.DOLL_IDENTITY.get());
        long seed = identity == null ? 0 : identity.appearanceSeed();
        var entity = models.computeIfAbsent(seed, key -> {
            var doll = ModEntityTypes.ALICE_DOLL.get().create(mc.level);
            if (doll != null) {
                doll.setAppearance(AliceDollEntity.Appearance.randomFor(new UUID(0, key)));
                doll.setPresentation(AliceDollEntity.Presentation.HOVERING);
                doll.setNoAi(true);
            }
            return doll;
        });
        if (entity == null) return;
        if (models.size() > 128) models.pollFirstEntry();
        entity.tickCount = (int) (mc.level.getGameTime() & Integer.MAX_VALUE);
        pose.pushPose();
        boolean gui = context == ItemDisplayContext.GUI;
        float scale = gui ? .58f : context.firstPerson() ? .34f : .43f;
        pose.translate(.5, (context.firstPerson() ? .67 : .5) - .74 * scale, .5);
        pose.mulPose(Axis.YP.rotationDegrees(gui ? -12 : 0));
        pose.scale(scale, scale, scale);
        mc.getEntityRenderDispatcher().getRenderer(entity).render(entity, 0, 0, pose, buffers, light);
        pose.popPose();
    }
}
