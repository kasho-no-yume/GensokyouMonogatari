package com.bitsson.gensokyou.mixin;

import com.bitsson.gensokyou.bamboo.FoldContact;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerPlayerGameMode.class)
abstract class FoldBreakMixin {
    @Redirect(method = "handleBlockBreakAction", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;canInteractWithBlock(Lnet/minecraft/core/BlockPos;D)Z"))
    private boolean bamboo$break(ServerPlayer player, BlockPos pos, double margin, BlockPos target,
                                  ServerboundPlayerActionPacket.Action action, Direction side, int maxY, int sequence) {
        return FoldContact.allowed(player, pos, side, null, margin);
    }
}
