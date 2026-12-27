package com.bitsson.gensokyou.mixin;

import com.bitsson.gensokyou.bamboo.FoldContact;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Entity.class)
abstract class FoldCollisionMixin {
    @Redirect(method = "collectColliders", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getBlockCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/lang/Iterable;"))
    private static Iterable<VoxelShape> bamboo$blocks(Level level, Entity actor, AABB area) {
        return actor == null ? level.getBlockCollisions(null, area) : FoldContact.blocks(level, actor, area, actor.position());
    }
}
