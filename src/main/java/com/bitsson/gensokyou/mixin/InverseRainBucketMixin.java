package com.bitsson.gensokyou.mixin;

import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BucketItem.class)
abstract class InverseRainBucketMixin {
    @WrapOperation(method = "use", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/block/BucketPickup;pickupBlock(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack gensokyou$preservePool(BucketPickup pickup, Player player, LevelAccessor level, BlockPos pos,
                                              BlockState state, Operation<ItemStack> original) {
        if (level instanceof ServerLevel server && !player.hasInfiniteMaterials() && ForestSites.staticPool(server, pos))
            return ItemStack.EMPTY;
        return original.call(pickup, player, level, pos, state);
    }

    @Inject(method = "emptyContents(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/BlockHitResult;Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("HEAD"), cancellable = true)
    private void gensokyou$protectBank(Player player, Level level, BlockPos pos, BlockHitResult hit, ItemStack stack,
                                       CallbackInfoReturnable<Boolean> ci) {
        if (level instanceof ServerLevel server && (player == null || !player.hasInfiniteMaterials())
                && ForestSites.inverseRainProtected(server, pos)) ci.setReturnValue(false);
    }
}
