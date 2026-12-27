package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Offline census. Follow the physical control line even after a fold, so its destination
 * cannot change which routes count as continuously eligible. Distances are in blocks. */
record BambooCoverage(int nodeSizeChunks, int eligibleNodes, List<Integer> degreeCounts, double meanDirections,
                      int singleEdgeSwaps, int mergedSwaps, int missedIn, int missedOut, List<Sample> straight) {
    record Sample(int distance, int routes, int misses, double missRate, Map<Integer, Integer> firstHitBlocks) {}

    static BambooCoverage measure(BambooPlanner planner, BambooPlanner.Result result) {
        var plan = result.plan();
        int size = plan.nodeSizeChunks();
        var nodes = planner.eligibleNodes(size, plan.groups());
        var center = GensokyoLayout.Region.BAMBOO;
        int[] degrees = new int[5];
        int[] lengths = {4, 8, 16, 32};
        int[][] hits = new int[lengths.length][lengths[lengths.length - 1] + 1];
        int directions = 0;
        for (Cell node : nodes) {
            int degree = 0;
            int dx = node.x() * 16 + size * 8 - center.landmarkX();
            int dz = node.z() * 16 + size * 8 - center.landmarkZ();
            boolean wild = dx * dx + dz * dz >= 512 * 512;
            for (Axis axis : Axis.values()) for (int sign : new int[]{-1, 1}) {
                Cell from = node;
                int first = 0;
                for (int step = 1, sample = 0; sample < lengths.length; step++) {
                    Cell next = axis.advance(from, sign * size);
                    if (!nodes.contains(next)) break;
                    if (first == 0 && plan.faceIndex(sign < 0 ? from : next, axis, sign) >= 0) {
                        first = step;
                        if (step == 1) degree++;
                    }
                    if (!wild) break;
                    if (step == lengths[sample]) hits[sample++][first]++;
                    from = next;
                }
            }
            degrees[degree]++;
            directions += degree;
        }
        if (directions != result.directions() || directions * size != 4 * plan.swaps().stream().mapToInt(BambooPlan.Swap::length).sum())
            throw new AssertionError("Bamboo graph, face index and saved cuts disagree");
        var samples = new ArrayList<Sample>();
        for (int i = 0; i < lengths.length; i++) {
            int count = Arrays.stream(hits[i]).sum();
            var first = new TreeMap<Integer, Integer>();
            for (int step = 1; step <= lengths[i]; step++) {
                if (hits[i][step] > 0) first.put((step * 16 - 8) * size, hits[i][step]);
            }
            samples.add(new Sample(16 * size * lengths[i], count, hits[i][0], (double) hits[i][0] / Math.max(1, count), first));
        }
        return new BambooCoverage(size, nodes.size(), Arrays.stream(degrees).boxed().toList(), (double) directions / nodes.size(),
                directions / 4, plan.swaps().size(), result.routes().missedIn(), result.routes().missedOut(), List.copyOf(samples));
    }
}
