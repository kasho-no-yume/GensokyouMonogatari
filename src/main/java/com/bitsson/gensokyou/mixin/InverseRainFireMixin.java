package com.bitsson.gensokyou.mixin;

import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.FireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Both vanilla writes bypass BlockEvent. Guard the destination even when the fire is outside. */
@Mixin(FireBlock.class)
abstract class InverseRainFireMixin {
    @Inject(method = "checkBurnOut", at = @At("HEAD"), cancellable = true)
    private void gensokyou$preserveWood(Level level, BlockPos pos, int chance, RandomSource random, int age,
                                        Direction face, CallbackInfo ci) {
        if (level instanceof ServerLevel server && ForestSites.inverseRainProtected(server, pos)) ci.cancel();
    }

    @Inject(method = "getIgniteOdds(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)I",
            at = @At("HEAD"), cancellable = true)
    private void gensokyou$preventSpread(LevelReader level, BlockPos pos, CallbackInfoReturnable<Integer> ci) {
        if (level instanceof ServerLevel server && ForestSites.inverseRainProtected(server, pos)) ci.setReturnValue(0);
    }
}
