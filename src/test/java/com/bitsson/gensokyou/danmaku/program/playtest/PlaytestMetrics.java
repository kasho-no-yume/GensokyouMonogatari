package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.network.ProgramRenderView;
import com.bitsson.gensokyou.danmaku.program.server.DanmakuWorldRuntime;
import java.lang.management.ManagementFactory;
import java.util.Map;

/** Opt-in measurements; never included in deterministic state, decision inputs or checkpoints. */
final class PlaytestMetrics {
    private long advanceNanos, collisionNanos, projectionNanos, peakHeapBytes, samples;
    private long longestLife, peakRetained, peakLive;
    private final long cycle;

    PlaytestMetrics(long cycle) { this.cycle = cycle; }
    DanmakuWorldRuntime.CollisionSink measure(PlaytestCollision collisions) {
        return (runtime, id, from, until) -> {
            long start = System.nanoTime();
            try { collisions.collide(runtime, id, from, until); }
            finally { collisionNanos += System.nanoTime() - start; }
        };
    }
    void advanced(long start) { advanceNanos += System.nanoTime() - start; }
    void projected(long start, ProgramRenderView.Snapshot view) {
        projectionNanos += System.nanoTime() - start;
        samples++;
        long cycleStart = 1 + (view.tick() - 1) / cycle * cycle;
        long retained = 0;
        for (var member : view.members()) {
            longestLife = Math.max(longestLife, member.lifetime());
            if (view.tick() - member.age() < cycleStart) retained++;
        }
        peakLive = Math.max(peakLive, view.members().size());
        peakRetained = Math.max(peakRetained, retained);
        peakHeapBytes = Math.max(peakHeapBytes, ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
    }
    Map<String, Long> report() {
        return Map.of("sampleTicks", samples, "runtimeNanos", advanceNanos - collisionNanos, "collisionNanos", collisionNanos,
                "projectionNanos", projectionNanos, "peakSampledHeapBytes", peakHeapBytes, "peakLive", peakLive,
                "peakRetained", peakRetained, "longestLife", longestLife);
    }
}
