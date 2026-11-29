package com.bitsson.gensokyou.worldgen.forest.dungeon;

import com.bitsson.gensokyou.entity.DanmakuWhitelists;
import com.bitsson.gensokyou.entity.FairyEntity;
import com.bitsson.gensokyou.entity.SphereDanmaku;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashSet;

/** A bounded perch defender, reusing the existing lesser fairy model and projectile implementation. */
public final class TreeGuardEntity extends FairyEntity {
    private BlockPos treeOrigin = BlockPos.ZERO;
    private int slot;
    private boolean bound;
    private int cooldown = 40;
    private Float restoredHealth;

    public TreeGuardEntity(EntityType<? extends TreeGuardEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setNoAi(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return FairyEntity.createAttributes();
    }

    @Override
    protected void registerGoals() {
        // Guard posts never inherit the fairy's unbounded pursuit/nearest-target goals.
    }

    public void configure(BlockPos origin, int slot) {
        TreeDungeonLayout.perch(slot); // Validate before storing a persistent slot.
        treeOrigin = origin.immutable();
        this.slot = slot;
        bound = true;
        BlockPos home = origin.offset(TreeDungeonLayout.perch(slot));
        moveTo(home.getX() + .5, home.getY(), home.getZ() + .5, 0, 0);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(maxHealthValue());
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(attributeDamage());
        setHealth(getMaxHealth());
    }

    @Override
    protected double maxHealthValue() { return TreeDungeonNumbers.guardHealth(slot); }

    @Override
    protected double attributeDamage() { return TreeDungeonNumbers.guardDamage(slot); }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!(level() instanceof ServerLevel server)) return;
        // FairyEntity lazily initializes stats; restore saved damage after that initialization.
        if (restoredHealth != null) {
            setHealth(Math.min(restoredHealth, getMaxHealth()));
            restoredHealth = null;
        }
        if (!bound || !isAlive()) return;
        BlockPos home = treeOrigin.offset(TreeDungeonLayout.perch(slot));
        if (!server.hasChunkAt(home)) return;
        setDeltaMovement(Vec3.ZERO);
        if (distanceToSqr(home.getX() + .5, home.getY(), home.getZ() + .5) > .01) {
            setPos(home.getX() + .5, home.getY(), home.getZ() + .5);
        }
        var zone = TreeDungeonLayout.zone(slot, treeOrigin);
        ServerPlayer target = server.players().stream()
                .filter(p -> p.isAlive() && !p.isSpectator() && !p.hasInfiniteMaterials()
                        && zone.contains(p.position()) && hasLineOfSight(p))
                .min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
        if (target == null) {
            cooldown = 40;
            return;
        }
        faceTowards(target.getX(), target.getZ());
        if (--cooldown > 0) return;
        cooldown = TreeDungeonNumbers.guardInterval(slot);
        Vec3 aim = target.getEyePosition().subtract(getEyePosition()).normalize();
        var whitelist = new HashSet<>(DanmakuWhitelists.FAIRY);
        whitelist.add(getType());
        int count = 3 + 2 * (slot / 2);
        for (int i = 0; i < count; i++) {
            float angle = (i - (count - 1) / 2F) * .10F;
            Vec3 direction = slot == 7 ? aim.xRot(angle) : aim.yRot(angle);
            SphereDanmaku bullet = new SphereDanmaku(server, this,
                    (float) getAttributeValue(Attributes.ATTACK_DAMAGE), slot / 2, .4F, whitelist);
            bullet.moveTo(getEyePosition());
            bullet.shoot(direction.x, direction.y, direction.z, bulletSpeed(), 0);
            server.addFreshEntity(bullet);
        }
        triggerCast();
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (dead && bound && level() instanceof ServerLevel server) {
            TreeDungeonData.get(server).defeated(treeOrigin, slot, getUUID());
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("TreeBound", bound);
        tag.putLong("TreeOrigin", treeOrigin.asLong());
        tag.putInt("TreeSlot", slot);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        treeOrigin = BlockPos.of(tag.getLong("TreeOrigin"));
        int savedSlot = tag.getInt("TreeSlot");
        bound = tag.getBoolean("TreeBound") && savedSlot >= 0 && savedSlot < TreeDungeonLayout.GUARD_COUNT;
        slot = bound ? savedSlot : 0;
        restoredHealth = getHealth();
    }
}
