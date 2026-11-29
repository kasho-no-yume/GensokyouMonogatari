package com.bitsson.gensokyou.ritual.behavior;

import java.util.LinkedHashSet;
import java.util.Set;

/** Position identity is independent of the presentation/segment order. */
public final class VaultPositions {
    private VaultPositions() {}

    public record Difference(Set<Long> retained, Set<Long> leaving, Set<Long> entering) {}

    public static Difference difference(long[] previous, long[] current) {
        Set<Long> old = set(previous);
        Set<Long> next = set(current);
        Set<Long> retained = new LinkedHashSet<>(old);
        retained.retainAll(next);
        Set<Long> leaving = new LinkedHashSet<>(old);
        leaving.removeAll(next);
        Set<Long> entering = new LinkedHashSet<>(next);
        entering.removeAll(old);
        return new Difference(Set.copyOf(retained), Set.copyOf(leaving), Set.copyOf(entering));
    }

    public static Set<Long> set(long[] positions) {
        Set<Long> result = new LinkedHashSet<>();
        for (long position : positions) result.add(position);
        return result;
    }

    public static Set<Long> chunks(long[] positions, long core) {
        Set<Long> result = new LinkedHashSet<>();
        for (long position : positions) result.add(chunk(position));
        result.add(chunk(core));
        return result;
    }

    private static long chunk(long position) {
        int x = (int) (position >> 38) >> 4;
        int z = (int) (position << 26 >> 38) >> 4;
        return (x & 0xffffffffL) | ((z & 0xffffffffL) << 32);
    }
}
