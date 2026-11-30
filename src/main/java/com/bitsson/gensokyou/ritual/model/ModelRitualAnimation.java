package com.bitsson.gensokyou.ritual.model;

/** One local clock/clip context shared by mesh bones and real offering locators. No network state. */
public record ModelRitualAnimation(ModelRitualLayout layout, ModelRitualLayout.Clip clip, double seconds) {
    public static ModelRitualAnimation sample(ModelRitualLayout layout, String clip, double ticks) {
        if (!Double.isFinite(ticks)) throw new IllegalArgumentException("Non-finite animation time for " + layout.id());
        var selected = layout.clip(clip);
        return new ModelRitualAnimation(layout, selected, (ticks / 20) % selected.period());
    }
    public double[] position(ModelRitualLayout.Bone bone) { return bone.sample("position", seconds); }
    public double[] rotation(ModelRitualLayout.Bone bone) { return bone.sample("rotation", seconds); }
    public double[] scale(ModelRitualLayout.Bone bone) { return bone.sample("scale", seconds); }
    public ModelRitualLayout.Bone locator(int authoredId) {
        layout.slot(authoredId); // Bad bindings are content errors, not an invented slot.
        return clip.bones().stream().filter(b -> b.name().equals("slot_" + authoredId)).findFirst().orElseThrow(
                () -> new IllegalArgumentException("Missing slot locator " + authoredId + " in " + layout.id()));
    }
    public float offeringYaw(ModelRitualLayout.Bone locator) {
        return locator.tracks().containsKey("rotation") ? (float) rotation(locator)[1] : (float) (360 * seconds / clip.period());
    }
}
