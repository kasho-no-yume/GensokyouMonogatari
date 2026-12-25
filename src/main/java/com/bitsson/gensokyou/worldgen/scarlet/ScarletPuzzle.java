package com.bitsson.gensokyou.worldgen.scarlet;

import java.util.Locale;

/** Sequence puzzles store a prefix length; mirror seals can be visited in any order. */
enum ScarletPuzzle {
    PENDULUM(3, 0, 1, 2), ELEMENTS(3, 0, 1, 2, 3, 4),
    GEAR(4, 0, 1, 2, 3, 4), MIST(4, 0, 4, 8), MIRROR(5, 0, 1, 2, 3), BEAM(5, 0);

    final int tier;
    final String id;
    private final int[] sequence;

    ScarletPuzzle(int tier, int... sequence) {
        this.tier = tier;
        this.id = name().toLowerCase(Locale.ROOT);
        this.sequence = sequence;
    }

    static ScarletPuzzle of(String name) {
        return valueOf(name.toUpperCase(Locale.ROOT));
    }

    int count(int state) { return this == MIRROR ? Integer.bitCount(state & 15) : state; }
    int total() { return sequence.length; }
    boolean solved(int state) { return count(state) == total(); }

    int activate(int state, int value) {
        if (solved(state)) return state;
        if (this == MIRROR) return state | (1 << value);
        if (state < 0 || state >= total()) return 0;
        if (sequence[state] == value) return state + 1;
        // Holding use on the last lamp should not erase a correct sequence.
        if (state > 0 && sequence[state - 1] == value) return state;
        return value == sequence[0] ? 1 : 0;
    }
}
