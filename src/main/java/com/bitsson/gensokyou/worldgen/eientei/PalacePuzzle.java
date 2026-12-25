package com.bitsson.gensokyou.worldgen.eientei;

import java.util.Locale;

/** One small value per puzzle per visitor. Completed states latch across visits. */
enum PalacePuzzle {
    COMPASS(3, 1, 0, 3, 2), EARS(3),
    MEDICINE(4, 2, 1, 3, 1, 2), STARS(4), EIRIN(4),
    BOWL(5, 2), BRANCH(5), ROBE(5), DRAGON(5, 3, 0, 1, 2), SWALLOW(5, 3, 1, 4, 0, 2);

    final String id = name().toLowerCase(Locale.ROOT);
    final int tier;
    private final int[] answer;

    PalacePuzzle(int tier, int... answer) {
        this.tier = tier;
        this.answer = answer;
    }

    static PalacePuzzle of(String id) {
        return valueOf(id.toUpperCase(Locale.ROOT));
    }

    int total() {
        return switch (this) {
            case EIRIN -> 1;
            case BRANCH, STARS, EARS, ROBE -> 3;
            default -> answer.length;
        };
    }

    int count(int state) {
        return switch (this) {
            case BRANCH -> Integer.bitCount(state & 7);
            case MEDICINE, STARS -> {
                int correct = 0;
                for (int i = 0; i < total(); i++) if (dial(state, i) == (this == MEDICINE ? answer[i] : 2)) correct++;
                yield correct;
            }
            default -> state;
        };
    }

    boolean solved(int state) {
        return count(state) == total();
    }

    // Four doses per flask, three phases per epicycle. The initial phases are staggered.
    int dial(int state, int i) {
        int value = (state >> (2*i)) & 3;
        return this == STARS ? (value+i)%3 : value;
    }

    private int turn(int state, int i) {
        int shift = 2*i;
        int next = (((state >> shift) & 3)+1) % (this == STARS ? 3 : 4);
        return (state & ~(3 << shift)) | (next << shift);
    }

    int activate(int state, int value) {
        if (solved(state)) return state;
        return switch (this) {
            case MEDICINE -> turn(state, value);
            case STARS -> turn(turn(state, value), (value+1)%3);
            case BRANCH -> state | (1 << value);
            case COMPASS, BOWL, DRAGON, SWALLOW -> {
                if (state < 0 || state >= answer.length) yield 0;
                if (value == answer[state]) yield state+1;
                if (state > 0 && value == answer[state-1]) yield state; // held use
                yield 0;
            }
            default -> throw new IllegalStateException("No hand control for " + id);
        };
    }
}
