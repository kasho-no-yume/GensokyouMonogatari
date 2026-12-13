package com.bitsson.gensokyou.worldgen.human_village;

import net.minecraft.world.level.block.Rotation;

import java.util.*;
import java.util.function.IntBinaryOperator;

import static com.bitsson.gensokyou.worldgen.human_village.VillageLandscape.Piece;

/** Check the entire rotated volume before claiming any columns. Failed trials have no side effects. */
final class LandscapeLots {
    record Trial(String key, int x, int z, Rotation rotation, int district, int owner) {
        private int area() {
            var model = LandscapeTemplate.get(key);
            return model.width() * model.depth();
        }
    }
    // District indices are assigned in candidate-id order. Sort alternatives within one priority tier.
    static final Comparator<Trial> ORDER = Comparator.comparingInt(Trial::area).reversed()
            .thenComparingInt(Trial::district).thenComparingInt(Trial::x).thenComparingInt(Trial::z).thenComparing(Trial::key);
    private final VillageClearance space;
    private final VillageSettlementField field;
    private final IntBinaryOperator ground;
    final List<Piece> pieces = new ArrayList<>();
    final Map<String,Integer> rejected = new TreeMap<>();

    LandscapeLots(VillageClearance space, VillageSettlementField field, IntBinaryOperator ground) {
        this.space = space;
        this.field = field;
        this.ground = ground;
    }

    Piece choose(List<Trial> alternatives) {
        alternatives.sort(ORDER);
        for (var trial : alternatives) {
            Piece accepted = tryPlace(trial);
            if (accepted != null) return accepted;
        }
        return null;
    }

    Piece tryPlace(Trial t) {
        if (!space.open(t.x,t.z)) return reject("occupied");
        var model = LandscapeTemplate.get(t.key);
        var p = new Piece(t.key, t.x, ground.applyAsInt(t.x,t.z), t.z, t.rotation, t.district, t.owner);
        var box = model.bounds(p);
        for (int x = box.minX(); x <= box.maxX(); x++) for (int z = box.minZ(); z <= box.maxZ(); z++) {
            if (!space.open(x,z)) return reject(model.tree() ? "crown" : "footprint");
        }
        if (!field.containsLot(box.minX(),box.minZ(),box.maxX()-box.minX()+1,box.maxZ()-box.minZ()+1)) return reject("boundary");
        // y=0 is a surface inset, y=1 rests directly on natural ground. Large plots require a single contour.
        for (var c : model.cells()) {
            if (c.y() > 1) continue;
            int x = p.worldX(c.x(),c.z()), z = p.worldZ(c.x(),c.z());
            if (ground.applyAsInt(x,z) != p.y()) return reject("slope");
        }
        if (model.tree()) {
            for (int x = box.minX(); x <= box.maxX(); x++) for (int z = box.minZ(); z <= box.maxZ(); z++) {
                if (Math.abs(ground.applyAsInt(x,z) - p.y()) > 1) return reject("slope");
            }
        }
        for (int x = box.minX(); x <= box.maxX(); x++) for (int z = box.minZ(); z <= box.maxZ(); z++) space.occupy(x,z);
        pieces.add(p);
        return p;
    }

    private Piece reject(String reason) {
        rejected.merge(reason,1,Integer::sum);
        return null;
    }
}
