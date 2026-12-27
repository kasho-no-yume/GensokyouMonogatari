package com.bitsson.gensokyou.mixin;

import com.bitsson.gensokyou.bamboo.FoldSpace;
import com.bitsson.gensokyou.bamboo.FoldWatch;
import com.bitsson.gensokyou.bamboo.FoldContact;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class FoldMovementMixin {
    @Shadow public ServerPlayer player;
    @Shadow private double firstGoodX;
    @Shadow private double firstGoodZ;
    @Unique private Vec3 bamboo$from;

    @Redirect(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerChunkCache;move(Lnet/minecraft/server/level/ServerPlayer;)V", ordinal = 1))
    private void bamboo$trackAfterCrossing(ServerChunkCache chunks, ServerPlayer p) {
        if (bamboo$from == null || FoldSpace.first(p.level(), bamboo$from, p.position()) < 0) chunks.move(p);
    }

    @Redirect(method = "handleUseItemOn", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;canInteractWithBlock(Lnet/minecraft/core/BlockPos;D)Z"))
    private boolean bamboo$use(ServerPlayer player, BlockPos pos, double margin, ServerboundUseItemOnPacket packet) {
        var hit = packet.getHitResult();
        return FoldContact.allowed(player, pos, hit.getDirection(), hit.getLocation(), margin);
    }

    @Redirect(method = "isPlayerCollidingWithAnythingNew", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelReader;getCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/lang/Iterable;"))
    private Iterable<VoxelShape> bamboo$landing(LevelReader level, Entity actor, AABB area) {
        if (bamboo$from == null) return level.getCollisions(actor, area);
        return com.google.common.collect.Iterables.concat(player.level().getEntityCollisions(actor, area),
                FoldContact.blocks(player.level(), actor, area, bamboo$from));
    }

    // After vanilla's thread, teleport and speed checks, before the authoritative collision sweep.
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"), cancellable = true)
    private void bamboo$check(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        var plan = FoldSpace.plan(player.level());
        bamboo$from = null;
        if (plan == null) return;
        var from = player.position();
        var delta = new Vec3(packet.getX(from.x) - from.x, 0, packet.getZ(from.z) - from.z);
        if (delta.horizontalDistanceSqr() > 128 * 128 || FoldSpace.limit(plan, from, delta, id -> FoldWatch.ready(player, id))
                .distanceToSqr(delta) > 1e-12) {
            player.connection.teleport(from.x, from.y, from.z, player.getYRot(), player.getXRot());
            ci.cancel();
            return;
        }
        bamboo$from = from;
    }

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;checkMovementStatistics(DDD)V", shift = At.Shift.AFTER))
    private void bamboo$accept(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (bamboo$from == null) return;
        Vec3 translation = FoldSpace.rebase(player, bamboo$from);
        bamboo$from = null;
        if (translation == Vec3.ZERO) return;
        firstGoodX += translation.x;
        firstGoodZ += translation.z;
        player.serverLevel().getChunkSource().move(player);
    }
}
