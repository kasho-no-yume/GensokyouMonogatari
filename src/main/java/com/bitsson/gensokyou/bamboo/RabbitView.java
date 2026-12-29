package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.LinkedHashSet;
import java.util.List;

/** A camera can see a real position through more than one window of a short loop. */
final class RabbitView {
    interface Sight {
        boolean clear(Vec3 start, Vec3 end);
        boolean covered(Vec3 eye, Vec3 center);
    }

    private final BambooPlan plan;
    private final Frustum frustum;
    private final Sight sight;
    private final List<Vec3> eyes;
    private final int range;
    final double forwardX, forwardZ;

    RabbitView(BambooPlan plan, Vec3 eye, Vector3f look, Frustum frustum, List<List<FoldSight.Pane>> layers, int range, Sight sight) {
        this.plan = plan;
        this.frustum = frustum;
        this.sight = sight;
        // The fog bound is the ray length at full opacity, plus the body's bounding radius.
        this.range = range + 1;
        double horizontal = Math.max(.001, Math.hypot(look.x, look.z));
        forwardX = look.x / horizontal;
        forwardZ = look.z / horizontal;
        frustum.prepare(0, 0, 0);
        var origins = new LinkedHashSet<Vec3>();
        origins.add(eye);
        for (var layer : layers) for (var pane : layer) {
            var face = plan.faces().get(pane.id());
            origins.add(eye.add(pane.dx() + face.dx(), 0, pane.dz() + face.dz()));
        }
        eyes = List.copyOf(origins);
    }

    /** Be conservative for insertion/removal: even an ear in a second view vetoes a spawn. */
    boolean blind(Vec3 feet) {
        var center = feet.add(0, .5, 0);
        for (var eye : eyes) {
            if (eye.distanceToSqr(center) > (double) range * range) continue;
            var delta = center.subtract(eye);
            if (!frustum.isVisible(new AABB(delta, delta).inflate(.62))) continue;
            // Only a proven full occluder on the camera's own sheet is safe to hide behind.
            if (!sight.covered(eyes.getFirst(), eyes.getFirst().add(delta))) return false;
        }
        return true;
    }

    /** A sighting requires a clear ray to the moving body, through the correct sequence of cuts. */
    boolean seen(Vec3 feet) {
        var chest = feet.add(0, .32, 0);
        for (var eye : eyes) {
            if (eye.distanceToSqr(chest) > 18 * 18) continue;
            var d = chest.subtract(eye);
            if (!frustum.isVisible(new AABB(d, d))) continue;
            var origin = eyes.getFirst();
            var from = origin;
            if (plan != null) {
                var path = plan.trace(FoldSpace.point(origin), d.x, d.z);
                if (path.end().distance(FoldSpace.point(chest)) > 1e-5) continue;
                for (var crossing : path.crossings()) {
                    var face = crossing.face();
                    double t = (face.plane() - face.axis().normal(origin.x, origin.z)) / face.axis().normal(d.x, d.z);
                    var hit = origin.add(d.scale(t));
                    if (!sight.clear(from, hit)) { from = null; break; }
                    from = hit.add(face.dx(), 0, face.dz());
                    origin = origin.add(face.dx(), 0, face.dz());
                }
            }
            if (from != null && sight.clear(from, chest)) return true;
        }
        return false;
    }
}
