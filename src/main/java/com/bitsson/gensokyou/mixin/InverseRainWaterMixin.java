package com.bitsson.gensokyou.mixin;

import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A pool edge can tick before its bank in the next chunk has been built. */
@Mixin(FlowingFluid.class)
abstract class InverseRainWaterMixin {
    @Inject(method = "spread", at = @At("HEAD"), cancellable = true)
    private void gensokyou$keepStillWater(Level level, BlockPos pos, FluidState state, CallbackInfo ci) {
        if (state.is(Fluids.WATER) && level instanceof ServerLevel server && ForestSites.staticPool(server, pos)) ci.cancel();
    }
}
