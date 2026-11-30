package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.ritual.RitualRenderState;
import com.bitsson.gensokyou.ritual.model.*;
import net.minecraft.resources.ResourceLocation;
import java.util.Map;

/** Built-in CLIENT content bindings. Common layout/render algorithms do not know business kind/mask. */
public final class ModelRitualAnimations {
    private static final ModelRitualAnimationSelector SELECTOR = new ModelRitualAnimationSelector(ModelRituals.registry(),
            Map.of(ResourceLocation.parse("gensokyou:kagutsuchi_hearth"), ModelRitualAnimations::flameClip));
    public static String flameClip(RitualRenderState state) {
        return state.enabled() && state.kind() == RitualRenderState.KIND_KAGUTSUICHI
                && (state.movingMask() & RitualRenderState.MASK_KAGUTSUCHI_BURNING) != 0 ? "burning" : "idle";
    }
    public static ModelRitualAnimation runtime(ModelRitualLayout layout, RitualCoreBlockEntity core, double ticks) {
        return SELECTOR.sample(layout, core == null ? null : core.renderState(), ticks);
    }
    public static ModelRitualAnimation preview(ModelRitualLayout layout, double ticks) {
        return ModelRitualAnimation.sample(layout, "idle", ticks);
    }
    private ModelRitualAnimations() {}
}
