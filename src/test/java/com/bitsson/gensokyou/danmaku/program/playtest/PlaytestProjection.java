package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.bitsson.gensokyou.danmaku.program.ops.CollisionProfile;
import com.bitsson.gensokyou.danmaku.program.ops.Pattern;
import com.bitsson.gensokyou.danmaku.program.preview.PreviewExport;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Current render fields only. This private renderer transport is not a PLAYER_VIEW observation. */
final class PlaytestProjection {
    private final Map<Pattern.Style, Integer> indexes = new LinkedHashMap<>();
    private final List<Object> styles = new ArrayList<>();
    private int style(Pattern.Style style) {
        return indexes.computeIfAbsent(style, key -> { styles.add(PreviewExport.visualStyle(key)); return styles.size() - 1; });
    }
    static Object capture(PlaytestSession session) { return new PlaytestProjection().packet(session); }

    private Object packet(PlaytestSession session) {
        var o = session.observe();
        var view = session.projection();
        var members = new ArrayList<Object>();
        view.members().stream().sorted(Comparator.comparing(m -> PlaytestJson.encode(m.id()))).forEach(m -> {
            boolean laser = m.collisionProfile() instanceof CollisionProfile.Laser;
            var entry = new LinkedHashMap<String, Object>();
            entry.put("token", PlaytestJson.digest(m.id()).substring(0, 24));
            entry.put("style", style(m.style())); entry.put("laser", laser);
            entry.put("visible", m.visible()); entry.put("damaging", m.damaging());
            entry.put("age", m.age()); entry.put("life", m.lifetime());
            entry.put("sample", List.of(o.tick(), m.position().x(), m.position().y(), m.position().z(),
                    m.alpha(), m.brightness(), m.sizeMultiplier(), m.beamLength(),
                    m.direction().x(), m.direction().y(), m.direction().z()));
            members.add(entry);
        });
        var warnings = view.warnings().stream().map(w -> Map.of("src", vec(w.source()), "dir", vec(w.direction()),
                "style", style(w.style()), "laser", w.collisionProfile() instanceof CollisionProfile.Laser,
                "beam", w.collisionProfile() instanceof CollisionProfile.Laser laser ? laser.maxLength() : 0)).toList();
        var billboards = view.billboards().stream().map(b -> Map.of("t", o.tick(), "pos", vec(b.position()),
                "texture", b.presentation().texture(), "size", b.presentation().size(),
                "tint", String.format(java.util.Locale.ROOT, "#%06X", b.presentation().tint() & 0xFFFFFF),
                "angle", b.presentation().visualAngleRadians().at(b.age()))).toList();
        var guides = view.guides().stream().map(g -> Map.of("t", o.tick(), "p", g.points().stream().map(PlaytestProjection::vec).toList())).toList();
        var scenario = session.scenario();
        return Map.ofEntries(Map.entry("authorityTick", o.tick()), Map.entry("projectionRevision", view.revision()),
                Map.entry("observationId", o.observationId()), Map.entry("controlEpoch", o.controlEpoch()),
                Map.entry("role", scenario.role()), Map.entry("styles", styles), Map.entry("renderer", PreviewExport.renderAssets()),
                Map.entry("members", members), Map.entry("warnings", warnings), Map.entry("guides", guides), Map.entry("billboards", billboards),
                Map.entry("scene", Map.of("boss", vec(session.lastBoundary().bossPose().frame().origin()), "stub", vec(o.player().feet()),
                        "stubEyes", vec(o.player().eyes(scenario.motion())), "groundTop", scenario.groundTop(),
                        "fov", 70, "obstacles", scenario.obstacles())), Map.entry("renderingNotCovered", PlaytestObservation.MISSING));
    }
    private static List<Double> vec(Vec3 v) { return List.of(v.x(), v.y(), v.z()); }
}
