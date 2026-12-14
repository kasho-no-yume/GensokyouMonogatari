package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.network.DollFlightPayload.Sample;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;

/** A short playout buffer on the server's timeline. Packet arrival never restarts a lerp. */
final class DollFlightMotion {
    private record Key(long tick, Sample sample) { }

    private final ArrayDeque<Key> pending = new ArrayDeque<>();
    private Key current;
    private double cursor, lastFrame = Double.NaN;
    private int interval = 1;
    private float yaw;

    private Key last() { return pending.isEmpty() ? current : pending.getLast(); }
    Sample latest() { return last().sample; }
    float yaw() { return yaw; }
    boolean hovering() { return current.sample.hovering() && pending.isEmpty(); }

    void accept(long tick, Sample sample) {
        if (current == null) {
            current = new Key(tick, sample);
            cursor = tick - 2;
            yaw = sample.yaw();
            return;
        }
        Key previous = last();
        long gap = tick - previous.tick;
        if (gap <= 0) return;
        // A wake-up can be hours after the last hover. Only the final tick is movement.
        if (gap > 1 && previous.sample.hovering() || gap > 12) {
            pending.clear();
            current = new Key(tick - 1, previous.sample);
            cursor = tick - 2;
            interval = 1;
        } else if (!sample.hovering()) {
            interval = (int) gap;
        }
        pending.addLast(new Key(tick, sample));
        // Bound catch-up after a long frame or when returning from a loading screen.
        while (pending.size() > 12) current = pending.removeFirst();
    }

    Vec3 position(double frame) {
        double dt = Double.isNaN(lastFrame) ? 0 : Math.max(0, frame - lastFrame);
        lastFrame = frame;
        Key newest = last();
        // Run at exactly 1x through ordinary jitter. Ease back into the window after a burst or starvation.
        double lead = newest.tick - cursor;
        double rate = lead > interval + 2.5 ? Math.min(2, 1 + (lead - interval - 2.5) * .15)
                : lead < 1.5 && !newest.sample.hovering() ? .85 : 1;
        cursor = Math.min(newest.tick, cursor + dt * rate);
        while (!pending.isEmpty() && pending.getFirst().tick <= cursor) current = pending.removeFirst();
        var next = pending.peekFirst();
        Sample target = next == null || cursor < current.tick ? current.sample : next.sample;
        yaw = Mth.approachDegrees(yaw, target.yaw(), (float) (dt * 45));
        if (next == null || cursor <= current.tick) return current.sample.position();
        double progress = (cursor - current.tick) / (next.tick - current.tick);
        return current.sample.position().lerp(next.sample.position(), progress);
    }
}
