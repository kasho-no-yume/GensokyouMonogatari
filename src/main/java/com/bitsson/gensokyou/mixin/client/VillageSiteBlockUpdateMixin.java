package com.bitsson.gensokyou.mixin.client;

import com.bitsson.gensokyou.client.resident.VillageSiteIndex;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe client-side block updates so newly placed or rotated landscape markers are indexed promptly. */
@Mixin(ClientLevel.class)
public abstract class VillageSiteBlockUpdateMixin {
    @Inject(method = "sendBlockUpdated", at = @At("TAIL"))
    private void gensokyou$siteBlockChanged(BlockPos pos, BlockState oldState, BlockState newState, int flags,
                                            CallbackInfo callback) {
        VillageSiteIndex.blockChanged((ClientLevel) (Object) this, pos, oldState, newState);
    }
}
