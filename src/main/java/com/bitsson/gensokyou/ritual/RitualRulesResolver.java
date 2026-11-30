package com.bitsson.gensokyou.ritual;

import com.bitsson.gensokyou.ritual.model.ModelRituals;
import java.util.Optional;

/** Representation boundary: model rules are authoritative; old pattern metadata is legacy-only. */
public final class RitualRulesResolver {
    public static Optional<RitualRules> forMatch(RitualMatch match) {
        if (match.isModel()) return Optional.of(ModelRituals.registry().rules(match));
        return RitualPatternLoader.byId(match.patternId()).map(pattern -> pattern);
    }
    private RitualRulesResolver() {}
}
