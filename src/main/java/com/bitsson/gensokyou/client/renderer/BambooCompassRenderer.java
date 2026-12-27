package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.bamboo.FoldClient;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooCompassRoute;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/** The two needles share a pivot; the dial stays upright through turns and fold crossings. */
public final class BambooCompassRenderer extends BlockEntityWithoutLevelRenderer {
    private static final ResourceLocation GROVE = Gensokyou.id(GensokyoLayout.Region.BAMBOO.biomePath());
    private static final ModelResourceLocation DIAL = ModelResourceLocation.standalone(Gensokyou.id("item/bamboo_compass_dial"));
    private static final ModelResourceLocation JADE = ModelResourceLocation.standalone(Gensokyou.id("item/bamboo_compass_jade"));
    private static final ModelResourceLocation RED = ModelResourceLocation.standalone(Gensokyou.id("item/bamboo_compass_red"));

    public static final IClientItemExtensions EXTENSION = new IClientItemExtensions() {
        private BambooCompassRenderer renderer;
        @Override public BlockEntityWithoutLevelRenderer getCustomRenderer() {
            if (renderer == null) renderer = new BambooCompassRenderer(Minecraft.getInstance());
            return renderer;
        }
    };

    private BambooCompassRenderer(Minecraft mc) {
        super(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels());
    }

    public static void register(ModelEvent.RegisterAdditional event) {
        event.register(DIAL);
        event.register(JADE);
        event.register(RED);
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose,
                             MultiBufferSource buffers, int light, int overlay) {
        var mc = Minecraft.getInstance();
        var viewer = stack.getEntityRepresentation();
        if (viewer == null) viewer = mc.player;
        boolean inside = viewer != null && HakureiShrineLandmark.isGensokyo(viewer.level())
                && viewer.level().getBiome(viewer.blockPosition()).is(GROVE);
        var route = inside ? FoldClient.compass(viewer.level()) : BambooCompassRoute.ORDINARY;
        pose.pushPose();
        pose.translate(.5, .5, .5);
        mc.getItemRenderer().render(stack, ItemDisplayContext.NONE, false, pose, buffers, light, overlay,
                mc.getModelManager().getModel(DIAL));
        if (route != null) {
            if (viewer != null) {
                float yaw = viewer == mc.player ? viewer.getYRot() : viewer.getVisualRotationYInDegrees();
                pose.mulPose(Axis.ZP.rotationDegrees(route.rotation(viewer.getX(), viewer.getZ(), yaw, inside)));
            }
            pose.translate(0, 0, .042);
            pose.scale(1, 1, .25f);
            mc.getItemRenderer().render(stack, ItemDisplayContext.NONE, false, pose, buffers, light, overlay,
                    mc.getModelManager().getModel(inside ? RED : JADE));
        }
        pose.popPose();
    }
}
