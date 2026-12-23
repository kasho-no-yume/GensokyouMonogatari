package com.bitsson.gensokyou.testkit.bamboo.mixin;

import com.bitsson.gensokyou.testkit.bamboo.FoldFace;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.common.NeoForge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationClient;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationServer;

@Mixin(value = BlockManipulationClient.class, remap = false)
abstract class FoldPickMixin {
    @Inject(method = "updatePointedBlock", at = @At("HEAD"), cancellable = true)
    private static void pickVisibleNeighbor(float partialTick, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        FoldFace.Pick pick = FoldFace.pick(mc.player, partialTick);
        if (pick == null) return;
        ci.cancel();
        BlockManipulationClient.remotePointedDim = null;
        BlockManipulationClient.remoteHitResult = null;
        if (pick.remote() == null) return;
        if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY
                && pick.face().distance(mc.hitResult.getLocation()) > 0) return;
        mc.crosshairPickEntity = null;
        mc.hitResult = BlockHitResult.miss(pick.cut(), pick.face().direction() > 0 ? Direction.WEST : Direction.EAST,
                BlockPos.containing(pick.cut()));
        if (!pick.face().portal().isInteractableBy(mc.player)
                || !NeoForge.EVENT_BUS.post(new BlockManipulationServer.CrossPortalInteractionEvent(mc.player)).canDo()) return;
        BlockManipulationClient.remoteHitResult = pick.remote();
        if (pick.remote().getType() == HitResult.Type.BLOCK) {
            BlockManipulationClient.remotePointedDim = pick.face().portal().getDestDim();
        }
    }
}
