package com.bitsson.gensokyou.worldgen.human_village;

import java.util.BitSet;
import java.util.HashSet;
import java.util.Set;
import static com.bitsson.gensokyou.worldgen.human_village.HumanVillagePlan.*;

/** On-demand planar clearance check, independent of paving. Not a runtime terrain/collision proof. */
public final class VillageWalkability {
    private VillageWalkability() {}
    static boolean sufficient(HumanVillagePlan plan, Set<Long> visited) {
        int homes = 0, reached = 0;
        for (var b : plan.buildings()) {
            boolean hit = visited.contains(pack(b.doorWorldX(), b.doorWorldZ()));
            if (b.category() == BuildingInstance.BuildingCategory.SPECIAL_LANDMARK && !hit) return false;
            if (b.category() == BuildingInstance.BuildingCategory.RESIDENTIAL) {
                homes++;
                if (hit) reached++;
            }
        }
        return reached * 10 >= homes * 9;
    }

    /** On failure, restore the original routes to the lost doors, removing only pieces touching those paths. */
    static HumanVillagePlan restoreAccess(HumanVillagePlan plan) {
        var reached = reachableDoors(plan);
        if (sufficient(plan, reached)) return plan;
        var landscape = plan.landscape();
        var paths = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        flood(plan.withLandscape(VillageLandscape.NONE), reached, paths);
        var kept = new java.util.ArrayList<VillageLandscape.Piece>();
        for (var p : landscape.pieces()) {
            boolean conflict = LandscapeTemplate.get(p.key()).cells().stream().anyMatch(c -> c.solid()
                    && paths.contains(pack(p.worldX(c.x(), c.z()), p.worldZ(c.x(), c.z()))));
            if (!conflict) kept.add(p);
            else com.mojang.logging.LogUtils.getLogger().warn("Withdrawing village landscape {}", p);
        }
        var result = plan.withLandscape(new VillageLandscape(landscape.version(), landscape.districts(), kept, landscape.emptyYards()));
        if (!sufficient(result, reachableDoors(result))) throw new IllegalStateException("Village entrances unreachable after rollback");
        return result;
    }

    public static Set<Long> reachableDoors(HumanVillagePlan plan) {
        return flood(plan, Set.of(), null);
    }

    private static Set<Long> flood(HumanVillagePlan plan, Set<Long> reached, Set<Long> paths) {
        if(plan.buildings().isEmpty()) return Set.of();
        int minX=plan.buildings().stream().mapToInt(b->b.minX()).min().orElse(-200)-24;
        int maxX=plan.buildings().stream().mapToInt(b->b.maxX()).max().orElse(-200)+24;
        int minZ=plan.buildings().stream().mapToInt(b->b.minZ()).min().orElse(100)-24;
        int maxZ=plan.buildings().stream().mapToInt(b->b.maxZ()).max().orElse(100)+24;
        int width=maxX-minX+1,depth=maxZ-minZ+1,size=width*depth;
        var blocked=new BitSet(size);
        for(var b:plan.buildings()) {
            if(b.publicPassage()) continue;
            for(int z=b.minZ();z<=b.maxZ();z++) blocked.set((z-minZ)*width+b.minX()-minX,(z-minZ)*width+b.maxX()-minX+1);
        }
        for(int x=-345;x<=5;x++) for(int z=125;z<=190;z++) {
            if(x>=minX && x<=maxX && z>=minZ && z<=maxZ && HumanVillageStreamPlacer.waterColumn(x,z)) blocked.set((z-minZ)*width+x-minX);
        }
        for(var c:plan.roadCells()) if(c.type()==RoadType.L4_BRIDGE) blocked.clear((c.z()-minZ)*width+c.x()-minX);
        for (var piece : plan.landscape().pieces()) for (var c : LandscapeTemplate.get(piece.key()).cells()) {
            if (!c.solid()) continue;
            int x = piece.worldX(c.x(), c.z()), z = piece.worldZ(c.x(), c.z());
            if (x >= minX && x <= maxX && z >= minZ && z <= maxZ) blocked.set((z-minZ)*width+x-minX);
        }
        int start=(100-minZ)*width-185-minX;
        if(start<0 || start>=size || blocked.get(start)) return Set.of();
        var visited=new BitSet(size); int[] queue=new int[size];int head=0,tail=0;
        byte[] back = paths == null ? null : new byte[size];
        visited.set(start);queue[tail++]=start;
        while(head<tail) {
            int p=queue[head++],x=p%width,z=p/width;
            int prev = tail;
            if(x>0) tail=offer(p-1,blocked,visited,queue,tail);
            if(x+1<width) tail=offer(p+1,blocked,visited,queue,tail);
            if(z>0) tail=offer(p-width,blocked,visited,queue,tail);
            if(z+1<depth) tail=offer(p+width,blocked,visited,queue,tail);
            if (back != null) for (int i = prev; i < tail; i++) {
                int delta = p - queue[i];
                back[queue[i]] = (byte)(delta == width ? 2 : delta == -width ? -2 : delta);
            }
        }
        var result=new HashSet<Long>();
        for(var b:plan.buildings()) if(b.hasDoorAnchor() && visited.get((b.doorWorldZ()-minZ)*width+b.doorWorldX()-minX)) {
            result.add(pack(b.doorWorldX(),b.doorWorldZ()));
            if (back != null && !reached.contains(pack(b.doorWorldX(),b.doorWorldZ()))) {
                com.mojang.logging.LogUtils.getLogger().warn("Restoring entrance {},{}", b.doorWorldX(),b.doorWorldZ());
                int p = (b.doorWorldZ()-minZ)*width+b.doorWorldX()-minX;
                while (paths.add(pack(minX + p%width, minZ + p/width)) && p != start) {
                    int step = back[p];
                    p += Math.abs(step) == 2 ? step/2 * width : step;
                }
            }
        }
        return Set.copyOf(result);
    }
    private static int offer(int p,BitSet blocked,BitSet visited,int[] queue,int tail) {
        if(!blocked.get(p) && !visited.get(p)) {visited.set(p);queue[tail++]=p;}
        return tail;
    }
}
