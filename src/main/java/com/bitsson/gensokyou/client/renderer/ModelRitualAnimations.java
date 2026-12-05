package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.ritual.RitualRenderState;
import com.bitsson.gensokyou.ritual.behavior.BousenBehavior;
import com.bitsson.gensokyou.ritual.model.*;
import net.minecraft.resources.ResourceLocation;
import java.util.Map;

/** Built-in CLIENT content bindings. Common layout/render algorithms do not know business kind/mask. */
public final class ModelRitualAnimations {
    private static final Map<RitualCoreBlockEntity, WujinzangModelAnimation> VAULT_CLOCKS = new java.util.WeakHashMap<>();
    private static final java.util.Set<String> REPLACED_FLAMES = java.util.Set.of(
            "t0_fire_tongues", "t1_blaze_crown", "t2_fire_plume", "t3_solar_flare");
    private static final ModelRitualAnimationSelector SELECTOR = new ModelRitualAnimationSelector(ModelRituals.registry(),
            Map.of(ResourceLocation.parse("gensokyou:kagutsuchi_hearth"), ModelRitualAnimations::flameClip,
                     ResourceLocation.parse("gensokyou:resonance_relay"), ModelRitualAnimations::relayClip,
                     ResourceLocation.parse("gensokyou:bafang_guiyuan"), ModelRitualAnimations::bafangClip,
                     ResourceLocation.parse("gensokyou:kami_no_megumi"), ModelRitualAnimations::graceClip,
                     ResourceLocation.parse("gensokyou:bousen_circle"), ModelRitualAnimations::bousenClip,
                     ResourceLocation.parse("gensokyou:barrier_break_circle"), ModelRitualAnimations::barrierClip));
    public static String flameClip(RitualRenderState state) {
        return state.enabled() && state.kind() == RitualRenderState.KIND_KAGUTSUICHI
                && (state.movingMask() & RitualRenderState.MASK_KAGUTSUCHI_BURNING) != 0 ? "burning" : "idle";
    }

    public static String relayClip(RitualRenderState state) {
        return state.enabled() && state.kind() == RitualRenderState.KIND_RELAY ? "active" : "idle";
    }

    public static String bafangClip(RitualRenderState state) {
        return state.enabled() && state.kind() == RitualRenderState.KIND_BAFANG ? "active" : "idle";
    }

    public static String graceClip(RitualRenderState state) {
        return state.enabled() && state.kind() == RitualRenderState.KIND_KAMI_NO_MEGUMI
                ? "blessing" : "idle";
    }

    public static String bousenClip(RitualRenderState state) {
        int lit = Long.bitCount(state.movingMask());
        return state.enabled() && state.kind() == RitualRenderState.KIND_BOUSEN
                && BousenBehavior.isProducing(lit, BousenBehavior.lanternCapacity(state.tier()))
                ? "active" : "idle";
    }
    public static ModelRitualAnimation runtime(ModelRitualLayout layout, RitualCoreBlockEntity core, double ticks) {
        RitualRenderState state = core == null ? null : core.renderState();
        if (layout.pattern().equals(com.bitsson.gensokyou.ritual.RitualBehaviors.WUJINZANG)) {
            if (state == null || state.kind() != RitualRenderState.KIND_WUJINZANG) return preview(layout, ticks);
            return VAULT_CLOCKS.computeIfAbsent(core, ignored -> new WujinzangModelAnimation()).sample(layout, state.enabled(), ticks);
        }
        return SELECTOR.sample(layout, state, animationTicks(state, ticks));
    }
    public static double animationTicks(RitualRenderState state, double ticks) {
        if (state != null && state.kind() == RitualRenderState.KIND_BARRIER_BREAK && state.enabled()) {
            double elapsed = state.barrierOpeningStartTick() < 0 ? ticks
                    : Math.max(0, ticks - state.barrierOpeningStartTick());
            if (state.barrierOpening()) return Math.clamp(elapsed, 0, state.maxY() - 1.0e-4);
            return state.barrierOpeningStartTick() < 0 ? ticks : Math.max(0, elapsed - state.maxY());
        }
        if (state != null && state.kind() == RitualRenderState.KIND_KAMI_NO_MEGUMI && state.enabled()) {
            return Math.clamp(ticks - state.kamiNoMegumiStartTick(), 0,
                    state.kamiNoMegumiDurationTicks() - 1.0e-4);
        }
        return ticks;
    }
    public static String barrierClip(RitualRenderState state) {
        if (state.kind() != RitualRenderState.KIND_BARRIER_BREAK || !state.enabled()) return "idle";
        return state.barrierOpening() ? "opening" : "open_idle";
    }
    public static ModelRitualAnimation preview(ModelRitualLayout layout, double ticks) {
        return ModelRitualAnimation.sample(layout, "idle", ticks);
    }
    public static String wujinzangPhase(RitualCoreBlockEntity core) {
        var clock = VAULT_CLOCKS.get(core);
        return clock == null ? "idle" : clock.phase();
    }
    public static boolean visible(ModelRitualLayout layout, ModelRitualLayout.Bone bone) {
        return !layout.pattern().equals(com.bitsson.gensokyou.ritual.RitualBehaviors.KAGUTSUICHI)
                || !REPLACED_FLAMES.contains(bone.name());
    }
    private ModelRitualAnimations() {}
}
