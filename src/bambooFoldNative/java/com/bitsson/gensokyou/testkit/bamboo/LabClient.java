package com.bitsson.gensokyou.testkit.bamboo;

import com.bitsson.gensokyou.bamboo.FoldClient;
import com.bitsson.gensokyou.bamboo.FoldSpace;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;

import java.util.TreeSet;

final class LabClient {
    static boolean initial(Minecraft mc) { return false; }
    static float partial(Minecraft mc) { return mc.getTimer().getGameTimeDeltaPartialTick(false); }
    static HitResult remote(Minecraft mc) { return mc.hitResult; }
    static boolean ready(Minecraft mc) { return FoldClient.ready(1); }
    static String details(Minecraft mc) {
        var plan = FoldSpace.plan(mc.level);
        if (plan == null) return " ordinary";
        StringBuilder result = new StringBuilder();
        var ids = new TreeSet<Integer>();
        plan.forEachExit(mc.player.getX(), mc.player.getZ(), 20, ids::add);
        for (int id : ids) {
            result.append(" face=").append(id).append(" ready=").append(FoldClient.ready(id))
                    .append(" inverse=").append(FoldClient.ready(id ^ 3));
            if (!FoldClient.ready(id)) {
                result.append(" neighbors=");
                for (var pos : FoldSpace.columns(plan.faces().get(id))) {
                    int count = 0;
                    for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                        if (mc.level.getChunkSource().hasChunk(pos.x + dx, pos.z + dz)) count++;
                    result.append(count);
                }
            }
        }
        return result.toString();
    }
}
