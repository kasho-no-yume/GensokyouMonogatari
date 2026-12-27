package com.bitsson.gensokyou.mixin.client;

import com.bitsson.gensokyou.bamboo.FoldClient;
import com.bitsson.gensokyou.bamboo.FoldSpace;
import net.minecraft.core.BlockPos;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
abstract class FoldPredictionMixin {
    @Unique private Vec3 bamboo$start;
    @Unique private Vec3 bamboo$shift = Vec3.ZERO;

    @ModifyVariable(method = "suffocatesAt", at = @At("HEAD"), argsOnly = true)
    private BlockPos bamboo$pushOut(BlockPos pos) {
        var p = (LocalPlayer) (Object) this;
        var plan = FoldSpace.plan(p.level());
        if (plan == null) return pos;
        var point = plan.trace(FoldSpace.point(p.position()), pos.getX() + .5 - p.getX(), pos.getZ() + .5 - p.getZ()).end();
        return BlockPos.containing(point.x(), pos.getY(), point.z());
    }

    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
    private Vec3 bamboo$brake(Vec3 delta) {
        var player = (LocalPlayer) (Object) this;
        var plan = FoldSpace.plan(player.level());
        if (plan == null || player.isPassenger()) return delta;
        bamboo$start = player.position();
        return FoldSpace.limit(plan, bamboo$start, delta, FoldClient::ready);
    }

    @Inject(method = "move", at = @At("RETURN"))
    private void bamboo$cross(MoverType type, Vec3 delta, CallbackInfo ci) {
        if (bamboo$start == null) return;
        var offset = FoldSpace.rebase((LocalPlayer) (Object) this, bamboo$start);
        if (offset != Vec3.ZERO) bamboo$shift = bamboo$shift.add(offset);
        bamboo$start = null;
    }

    // Vanilla measures speed, collision and statistics in the incident sheet. Only the outgoing
    // position of the crossing tick is unfolded; LocalPlayer.xLast/zLast stay at the actual exit.
    @ModifyArg(method = "sendPosition", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;send(Lnet/minecraft/network/protocol/Packet;)V"))
    private Packet<?> bamboo$unfold(Packet<?> packet) {
        if (bamboo$shift == Vec3.ZERO || !(packet instanceof ServerboundMovePlayerPacket move) || !move.hasPosition()) return packet;
        var shift = bamboo$shift;
        bamboo$shift = Vec3.ZERO;
        double x = move.getX(0) - shift.x, y = move.getY(0), z = move.getZ(0) - shift.z;
        return move.hasRotation() ? new ServerboundMovePlayerPacket.PosRot(x, y, z, move.getYRot(0), move.getXRot(0), move.isOnGround())
                : new ServerboundMovePlayerPacket.Pos(x, y, z, move.isOnGround());
    }
}
