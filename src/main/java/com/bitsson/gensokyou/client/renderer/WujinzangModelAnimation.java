package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.ritual.model.ModelRitualAnimation;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;

import java.util.*;

/** Per-client/core clock. One-shot transitions finish before a queued reversal; no server ticks or packets. */
public final class WujinzangModelAnimation {
    private String phase;
    private double started, last;
    private ModelRitualLayout.Clip transition;

    public String phase() { return phase; }

    public ModelRitualAnimation sample(ModelRitualLayout layout, boolean enabled, double ticks) {
        if (!Double.isFinite(ticks)) throw new IllegalArgumentException("Non-finite vault animation time");
        if (phase == null || ticks < last - 2) {
            phase = enabled ? "active" : "idle";
            started = ticks;
            transition = null;
        }
        last = ticks;
        if (transition != null && ticks - started >= transition.period() * 20) {
            started += transition.period() * 20;
            phase = phase.equals("opening") ? "active" : "idle";
            transition = null;
        }
        if (transition == null && enabled != phase.equals("active")) {
            var previous = ModelRitualAnimation.sample(layout, phase, ticks - started);
            phase = enabled ? "opening" : "closing";
            transition = enter(layout.clip(phase), previous);
            started = ticks;
        }
        return transition == null ? ModelRitualAnimation.sample(layout, phase, ticks - started)
                : new ModelRitualAnimation(layout, transition, Math.clamp((ticks - started) / 20, 0, transition.period()));
    }

    private static ModelRitualLayout.Clip enter(ModelRitualLayout.Clip target, ModelRitualAnimation previous) {
        // Idle/active may be anywhere in their loop when toggled. Ease the first
        // quarter-second from that exact pose instead of snapping to frame zero.
        Map<String, ModelRitualLayout.Bone> old = new HashMap<>();
        previous.clip().bones().forEach(b -> old.put(b.name(), b));
        List<ModelRitualLayout.Bone> bones = new ArrayList<>();
        for (var bone : target.bones()) {
            var from = Objects.requireNonNull(old.get(bone.name()), "Missing vault bone " + bone.name());
            Map<String, List<ModelRitualLayout.Keyframe>> tracks = new LinkedHashMap<>(bone.tracks());
            for (String channel : List.of("position", "rotation", "scale")) {
                double[] source = from.sample(channel, previous.seconds()), start = bone.sample(channel, 0);
                if (channel.equals("rotation")) for (int axis = 0; axis < 3; axis++)
                    source[axis] = start[axis] + Math.IEEEremainder(source[axis] - start[axis], 360);
                if (Arrays.equals(source, start)) continue;
                double[] end = bone.sample(channel, .25);
                var frames = new ArrayList<ModelRitualLayout.Keyframe>();
                frames.add(new ModelRitualLayout.Keyframe(0, source[0], source[1], source[2]));
                frames.add(new ModelRitualLayout.Keyframe(.25, end[0], end[1], end[2]));
                bone.tracks().getOrDefault(channel, List.of()).stream().filter(f -> f.time() > .25).forEach(frames::add);
                tracks.put(channel, List.copyOf(frames));
            }
            bones.add(new ModelRitualLayout.Bone(bone.name(), bone.x(), bone.y(), bone.z(), bone.mesh(), Map.copyOf(tracks)));
        }
        return new ModelRitualLayout.Clip(target.period(), bones);
    }
}
