package com.bitsson.gensokyou.client.model;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.entity.AliceDollEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.animation.AnimationState;

import java.util.List;

/** GeckoLib model and independent optional-bone visibility for the authored doll variants. */
public class AliceDollGeoModel extends GeoModel<AliceDollEntity> {
    private static final ResourceLocation MODEL = Gensokyou.id("geo/entity/alice_doll.geo.json");
    private static final ResourceLocation ANIMATION = Gensokyou.id("animations/entity/alice_doll.animation.json");
    private static final List<String> HAIR_BONES = List.of("hair_long", "hair_twintails", "hair_bob");
    private static final List<String> COLLAR_BONES = List.of("collar_bow", "collar_cape", "collar_bib");
    private static final List<String> WAIST_BONES = List.of("waist_apron", "waist_back_bow", "waist_windup");
    private static final List<String> HEADWEAR_BONES = List.of(
            "headwear_ribbon", "headwear_frill", "headwear_hat", "headwear_twin_bows");

    @Override
    public ResourceLocation getModelResource(AliceDollEntity animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(AliceDollEntity animatable) {
        return Gensokyou.id("textures/entity/doll/alice_doll_"
                + animatable.appearance().color().textureName() + ".png");
    }

    @Override
    public ResourceLocation getAnimationResource(AliceDollEntity animatable) {
        return ANIMATION;
    }

    @Override
    public void setCustomAnimations(AliceDollEntity doll, long instanceId, AnimationState<AliceDollEntity> state) {
        super.setCustomAnimations(doll, instanceId, state);
        AliceDollEntity.Appearance appearance = doll.appearance();
        selectBone(HAIR_BONES, appearance.hair().ordinal());
        selectBone(COLLAR_BONES, appearance.collar().ordinal());
        selectBone(WAIST_BONES, appearance.waist().ordinal());
        selectBone(HEADWEAR_BONES, appearance.headwear().ordinal());
    }

    private void selectBone(List<String> alternatives, int selected) {
        for (int i = 0; i < alternatives.size(); i++) {
            int boneIndex = i;
            getBone(alternatives.get(i)).ifPresent((GeoBone bone) -> bone.setHidden(boneIndex != selected));
        }
    }
}
