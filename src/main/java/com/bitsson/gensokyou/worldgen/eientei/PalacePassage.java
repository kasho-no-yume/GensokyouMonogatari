package com.bitsson.gensokyou.worldgen.eientei;

/** Swept northbound crossings. No ground/flight distinction and no credit for arriving past a screen. */
public enum PalacePassage {
    EARS(151, 8, 155), ROBE(74, 14, 87);

    private final int first, stride;
    final int start;

    PalacePassage(int first, int stride, int start) {
        this.first = first;
        this.stride = stride;
        this.start = start;
    }

    public int row(int i) { return first-i*stride; }

    public boolean open(long time, int i) {
        return Math.floorMod(time-40L*i, 120) < 60;
    }

    static final class Run {
        final PalacePassage passage;
        private int passed;
        private double x, z = Double.NaN;

        Run(PalacePassage passage) {
            this.passage = passage;
        }

        /** Returns -1 on rewind, 0..2 in progress, 3 once clear. */
        int step(double nextX, double nextZ, double radius, long time) {
            if (Double.isNaN(z) && nextZ < passage.row(0)+.5) return -1;
            while (passed < 3 && nextZ < passage.row(passed)+.5) {
                double t = (z-passage.row(passed)-.5)/(z-nextZ);
                double hit = x+(nextX-x)*t;
                if (passage == EARS) {
                    double lane = switch (passed) { case 0 -> 10.5; case 1 -> -9.5; default -> .5; };
                    if (Math.abs(hit-lane)+radius > 2.5) return -1;
                } else if (Math.abs(hit-.5)+radius > 10.5 || !passage.open(time, passed)) return -1;
                passed++;
            }
            x = nextX;
            z = nextZ;
            return passed;
        }
    }
}
