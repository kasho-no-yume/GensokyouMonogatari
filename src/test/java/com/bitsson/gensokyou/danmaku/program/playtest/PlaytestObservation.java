package com.bitsson.gensokyou.danmaku.program.playtest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Explicit allowlist for the experimental observation surface; render transport is a separate resource. */
final class PlaytestObservation {
    static final List<String> MISSING = List.of("boss-model-occlusion", "lighting", "audio-cues", "card-specific-screen-effects");
    private PlaytestObservation() {}

    static Object current(PlaytestSession session) { return current(session, session.observe()); }

    static Object current(PlaytestSession session, PlaytestSession.Observation o) {
        return current(session, o, true);
    }
    private static Object current(PlaytestSession session, PlaytestSession.Observation o, boolean includeFrame) {
        if (session.scenario().role() == Role.DIAGNOSTIC) return o;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("version", o.version()); result.put("tick", o.tick()); result.put("observationId", o.observationId());
        result.put("controlEpoch", o.controlEpoch()); result.put("controller", o.controller());
        result.put("status", o.status()); result.put("reason", o.reason()); result.put("role", o.role());
        result.put("programHash", o.programHash()); result.put("calibration", o.calibration());
        result.put("player", o.player()); result.put("input", o.input());
        result.put("eyes", o.player().eyes(session.scenario().motion()));
        result.put("projectionRevision", o.projectionRevision());
        var confirmed = session.frame();
        result.put("frame", includeFrame && confirmed != null && confirmed.observationId().equals(o.observationId()) ? confirmed : null);
        result.put("activeEvaluation", o.activeEvaluation());
        result.put("priorKnowledge", o.priorKnowledge());
        // Every field here is also painted into the captured first-person HUD.
        result.put("hud", Map.of("inArena", o.inArena(), "contactTicks", o.contactTicks(), "hitOpportunities", o.hitOpportunities()));
        result.put("directionHints", List.of());
        result.put("renderingNotCovered", MISSING);
        return result;
    }

    static Object result(PlaytestSession session, PlaytestSession.Result value) {
        if (session.scenario().role() == Role.DIAGNOSTIC) return value;
        // Own contact feedback has no member identity, impact coordinate, tags, radius, sweep or future plan.
        return Map.of("observation", current(session, value.observation(), false), "inputEffectiveTick", value.inputEffectiveTick(),
                "advancedTicks", value.advancedTicks(), "contacts", value.contacts().stream()
                        .filter(c -> c.kind().equals("CONTACT") && PLAYER.toString().equals(c.player()))
                        .map(c -> Map.of("tick", c.tick(), "kind", c.kind(), "hitOpportunity", c.hitOpportunity())).toList());
    }
}
