package com.bitsson.gensokyou.ritual;

import com.bitsson.gensokyou.ritual.model.ModelRituals;
import java.util.Optional;

/** Business rules belong to the registered model definition. */
public final class RitualRulesResolver {
    public static Optional<RitualRules> forMatch(RitualMatch match) {
        return Optional.of(ModelRituals.registry().rules(match));
    }
    public static Optional<RitualRules> forPattern(net.minecraft.resources.ResourceLocation id) {
        return ModelRituals.registry().definitions().stream()
                .filter(definition -> definition.pattern().equals(id))
                .map(definition -> definition.rules()).findFirst();
    }
    private RitualRulesResolver() {}
}
