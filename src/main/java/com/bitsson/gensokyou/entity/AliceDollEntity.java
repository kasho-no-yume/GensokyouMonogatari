package com.bitsson.gensokyou.entity;

import com.bitsson.gensokyou.ritual.doll.DollFlights;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Objects;
import java.util.SplittableRandom;
import java.util.UUID;

/** A persistent, idle Alice doll with a UUID-derived, synchronized mix-and-match look. */
public class AliceDollEntity extends PathfinderMob implements GeoEntity {
    public static final String FLIGHT_PROJECTION_TAG = "gensokyou:doll_flight";
    private static final String APPEARANCE_TAG = "DollAppearance";
    private static final EntityDataAccessor<Integer> DATA_APPEARANCE =
            SynchedEntityData.defineId(AliceDollEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_FLIGHT_ANIMATION =
            SynchedEntityData.defineId(AliceDollEntity.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation IDLE_SIT =
            RawAnimation.begin().thenLoop("animation.alice_doll.idle_sit");
    private static final RawAnimation FLY =
            RawAnimation.begin().thenLoop("animation.alice_doll.fly");

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    public AliceDollEntity(EntityType<? extends AliceDollEntity> type, Level level) {
        super(type, level);
        this.setPersistenceRequired();
        this.entityData.set(DATA_APPEARANCE, Appearance.randomFor(this.getUUID()).packed());
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.0D)
                .add(Attributes.FOLLOW_RANGE, 16.0D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_APPEARANCE, 0);
        builder.define(DATA_FLIGHT_ANIMATION, false);
    }

    /** The full seven-color and four-slot appearance currently used by this doll. */
    public Appearance appearance() {
        return Appearance.fromPacked(this.entityData.get(DATA_APPEARANCE));
    }

    /** Change the authoritative appearance; SynchedEntityData distributes it to tracking clients. */
    public void setAppearance(Appearance appearance) {
        this.entityData.set(DATA_APPEARANCE, Objects.requireNonNull(appearance, "appearance").packed());
    }

    /** Whether GeckoLib should play the in-flight animation for this projection. */
    public boolean isFlightAnimating() {
        return this.entityData.get(DATA_FLIGHT_ANIMATION);
    }

    /** Set the synchronized presentation state; this does not affect AI or movement. */
    public void setFlightAnimating(boolean flying) {
        if (this.isFlightAnimating() != flying) {
            this.entityData.set(DATA_FLIGHT_ANIMATION, flying);
        }
    }

    /** Projection entities are disposable; an ordinary summoned doll remains persistent. */
    public boolean isFlightProjection() {
        return this.getTags().contains(FLIGHT_PROJECTION_TAG);
    }

    @Override
    public boolean shouldBeSaved() {
        return super.shouldBeSaved() && !isFlightProjection();
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide && isFlightProjection()
                && this.level() instanceof ServerLevel serverLevel
                && !DollFlights.hasActiveLease(serverLevel, this.getUUID())) {
            this.discard();
            return;
        }
        super.tick();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt(APPEARANCE_TAG, this.entityData.get(DATA_APPEARANCE));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        int packed = tag.contains(APPEARANCE_TAG)
                ? tag.getInt(APPEARANCE_TAG)
                : Appearance.randomFor(this.getUUID()).packed();
        this.entityData.set(DATA_APPEARANCE, Appearance.fromPacked(packed).packed());
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "controller", 5,
                state -> state.setAndContinue(this.isFlightAnimating() ? FLY : IDLE_SIT)));
    }

    public enum ColorVariant {
        RED("red"), BLUE("blue"), GOLD("gold"), GREEN("green"), VIOLET("violet"), PINK("pink"), SILVER("silver");

        private final String textureName;

        ColorVariant(String textureName) {
            this.textureName = textureName;
        }

        public String textureName() {
            return this.textureName;
        }
    }

    public enum HairStyle { LONG, TWINTAILS, BOB }
    public enum CollarStyle { BOW, CAPE, BIB }
    public enum WaistStyle { APRON, BACK_BOW, WINDUP }
    public enum HeadwearStyle { RIBBON, FRILL, HAT, TWIN_BOWS }

    /** Independent model-author bone groups; each selection composes with the other three. */
    public record Appearance(ColorVariant color, HairStyle hair, CollarStyle collar,
                             WaistStyle waist, HeadwearStyle headwear) {
        private static final ColorVariant[] COLORS = ColorVariant.values();
        private static final HairStyle[] HAIR = HairStyle.values();
        private static final CollarStyle[] COLLARS = CollarStyle.values();
        private static final WaistStyle[] WAISTS = WaistStyle.values();
        private static final HeadwearStyle[] HEADWEAR = HeadwearStyle.values();

        public Appearance {
            Objects.requireNonNull(color, "color");
            Objects.requireNonNull(hair, "hair");
            Objects.requireNonNull(collar, "collar");
            Objects.requireNonNull(waist, "waist");
            Objects.requireNonNull(headwear, "headwear");
        }

        /** Reproducible across reloads; the packed value is also saved and synchronized. */
        public static Appearance randomFor(UUID uuid) {
            long seed = uuid.getMostSignificantBits() ^ Long.rotateLeft(uuid.getLeastSignificantBits(), 23);
            SplittableRandom random = new SplittableRandom(seed);
            return new Appearance(COLORS[random.nextInt(COLORS.length)], HAIR[random.nextInt(HAIR.length)],
                    COLLARS[random.nextInt(COLLARS.length)], WAISTS[random.nextInt(WAISTS.length)],
                    HEADWEAR[random.nextInt(HEADWEAR.length)]);
        }

        private int packed() {
            return this.color.ordinal()
                    | (this.hair.ordinal() << 3)
                    | (this.collar.ordinal() << 5)
                    | (this.waist.ordinal() << 7)
                    | (this.headwear.ordinal() << 9);
        }

        private static Appearance fromPacked(int packed) {
            return new Appearance(at(COLORS, packed & 0x7), at(HAIR, packed >>> 3 & 0x3),
                    at(COLLARS, packed >>> 5 & 0x3), at(WAISTS, packed >>> 7 & 0x3),
                    at(HEADWEAR, packed >>> 9 & 0x3));
        }

        private static <T> T at(T[] values, int index) {
            return values[index < values.length ? index : 0];
        }
    }
}
