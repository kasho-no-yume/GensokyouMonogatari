package com.bitsson.gensokyou.worldgen.forest.dungeon;

import com.bitsson.gensokyou.entity.DanmakuWhitelists;
import com.bitsson.gensokyou.entity.FairyEntity;
import com.bitsson.gensokyou.entity.SphereDanmaku;
import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import com.bitsson.gensokyou.worldgen.forest.InverseRainEncounter;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashSet;

/** A bounded perch defender, reusing the existing lesser fairy model and projectile implementation. */
public final class TreeGuardEntity extends FairyEntity {
    private BlockPos treeOrigin = BlockPos.ZERO;
    private int slot;
    private boolean bound;
    private boolean station;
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
        bind(origin, slot, origin.offset(TreeDungeonLayout.perch(slot)));
    }

    public void configureStation(BlockPos origin, int slot, BlockPos home) {
        if (slot < 0 || slot > 1) throw new IllegalArgumentException("Invalid survey guard slot");
        station = true;
        bind(origin, slot, home);
    }

    public boolean stationed(BlockPos origin, int slot) {
        return station && bound && this.slot == slot && treeOrigin.equals(origin);
    }

    private void bind(BlockPos origin, int slot, BlockPos home) {
        treeOrigin = origin.immutable();
        this.slot = slot;
        bound = true;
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
        if (station) {
            var site = ForestSites.expedition(server).orElse(null);
            var post = site == null ? null : site.encounter().post(this, slot);
            if (post == null) {
                cooldown = 40;
                setDeltaMovement(Vec3.ZERO);
                return;
            }
            defend(server, post.home(), post.zone(), site.encounter());
        } else {
            defend(server, treeOrigin.offset(TreeDungeonLayout.perch(slot)), TreeDungeonLayout.zone(slot, treeOrigin), null);
        }
    }

    private void defend(ServerLevel server, BlockPos home, AABB zone, InverseRainEncounter encounter) {
        if (!server.hasChunkAt(home)) return;
        setDeltaMovement(Vec3.ZERO);
        if (distanceToSqr(home.getX() + .5, home.getY(), home.getZ() + .5) > .01) {
            setPos(home.getX() + .5, home.getY(), home.getZ() + .5);
        }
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
        // At the calibration faces the whole fan would overlap one standing player.
        int count = station && distanceToSqr(target) < 36 ? 1 : 3 + 2 * (slot / 2);
        for (int i = 0; i < count; i++) {
            float angle = (i - (count - 1) / 2F) * .10F;
            Vec3 direction = slot == 7 ? aim.xRot(angle) : aim.yRot(angle);
            SphereDanmaku bullet = new SphereDanmaku(server, this,
                    (float) getAttributeValue(Attributes.ATTACK_DAMAGE), station ? 0xFF903F : slot / 2, .4F, whitelist);
            if (station) {
                // Clip from outside in, since AABB.clip reports entry faces. End shots at the post's boundary.
                var eye = getEyePosition();
                var edge = zone.clip(eye.add(direction.scale(64)), eye).orElse(eye);
                bullet.setLifetimeTicks(Math.max(1, (int) (edge.distanceTo(eye) / bulletSpeed())));
            }
            bullet.moveTo(getEyePosition());
            bullet.shoot(direction.x, direction.y, direction.z, bulletSpeed(), 0);
            if (server.addFreshEntity(bullet) && encounter != null) encounter.track(bullet);
        }
        triggerCast();
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (dead && bound && level() instanceof ServerLevel server) {
            if (station) ForestSites.expedition(server).ifPresent(site -> site.encounter().defeated(this, slot));
            else TreeDungeonData.get(server).defeated(treeOrigin, slot, getUUID());
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("TreeBound", bound);
        tag.putLong("TreeOrigin", treeOrigin.asLong());
        tag.putInt("TreeSlot", slot);
        if (station) tag.putBoolean("InverseRainStation", true);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        treeOrigin = BlockPos.of(tag.getLong("TreeOrigin"));
        int savedSlot = tag.getInt("TreeSlot");
        station = tag.getBoolean("InverseRainStation");
        bound = tag.getBoolean("TreeBound") && savedSlot >= 0 && savedSlot < (station ? 2 : TreeDungeonLayout.GUARD_COUNT);
        slot = bound ? savedSlot : 0;
        restoredHealth = getHealth();
    }
}
