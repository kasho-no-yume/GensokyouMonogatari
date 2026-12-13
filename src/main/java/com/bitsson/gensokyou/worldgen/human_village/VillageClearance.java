package com.bitsson.gensokyou.worldgen.human_village;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.google.gson.Gson;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

/** Horizontal reservations are deliberately conservative: even the eaves and high crowns stay off streets. */
final class VillageClearance {
    private static final byte LANE = 1, FIXED = 2, TAKEN = 3, WALL = 4;
    private final OccupancyGrid grid = new OccupancyGrid();
    private record Stage(int slots, int feet, int[][] rows) {}
    private static final Stage STAGE = readStage();

    private static Stage readStage() {
        try (var input = VillageClearance.class.getResourceAsStream("/data/gensokyou/village_landscape/stage.json");
             var reader = new InputStreamReader(Objects.requireNonNull(input), StandardCharsets.UTF_8)) {
            Stage stage = new Gson().fromJson(reader, Stage.class);
            if (stage.slots != 116 || stage.feet != 72) throw new IllegalStateException("Invalid village stage");
            return stage;
        } catch (IOException ex) { throw new IllegalStateException(ex); }
    }

    VillageClearance(HumanVillagePlan plan, List<VillageDistrict> reservations, GensokyoLayout layout) {
        for (var d : reservations) {
            for (int u = -d.end()-2; u <= d.end()+2; u++) {
                for (int v = -d.gap()/2; v < d.gap()/2; v++) grid.set(d.worldX(u,v), d.worldZ(u,v), LANE);
            }
            for (int id : d.homes()) {
                var b = plan.buildings().get(id);
                int u = d.along(b.doorWorldX(), b.doorWorldZ());
                int v = d.across(b.doorWorldX(), b.doorWorldZ());
                for (; v != 0; v -= Integer.signum(v)) {
                    for (int i = u-1; i <= u+1; i++) grid.set(d.worldX(i,v), d.worldZ(i,v), LANE);
                }
            }
        }
        for (var b : plan.buildings()) {
            if (b.hasDoorAnchor()) {
                int r = b.fixed() ? 3 : 1;
                reserve(b.doorWorldX()-r, b.doorWorldZ()-r, b.doorWorldX()+r, b.doorWorldZ()+r);
            }
        }
        for (int[] row : STAGE.rows) reserve(row[1], row[0], row[2], row[0]);
        // Cover both the paving and the one-column rail/lantern shoulder used by placeRoadFurniture.
        for (var road : plan.roadCells()) {
            int r = road.fixed() || road.type() == HumanVillagePlan.RoadType.L4_BRIDGE ? 1 : 0;
            reserve(road.x()-r, road.z()-r, road.x()+r, road.z()+r);
        }
        for (int x = -346; x <= 6; x++) {
            int z = (int)Math.round(GensokyoLayout.villageStreamCenterZ(x));
            reserve(x, z-5, x, z+5);
        }
        reserve(-205, 152, -194, 175);
        reserve(-186, 145, -168, 168);
        for (int x = GensokyoLayout.HAKUREI_ROAD_END_X; x < GensokyoLayout.HAKUREI_ROAD_START_X; x++) {
            int z = (int)Math.round(layout.hakureiRoadCenterZ(x));
            reserve(x, z-7, x, z+7);
        }
        for (var b : plan.buildings()) {
            for (int x=b.minX();x<=b.maxX();x++) for (int z=b.minZ();z<=b.maxZ();z++) grid.set(x,z,WALL);
        }
    }

    private void reserve(int x0, int z0, int x1, int z1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) grid.set(x,z,FIXED);
    }

    boolean open(int x, int z) { return grid.get(x,z) == OccupancyGrid.EMPTY; }
    boolean fixed(int x, int z) {
        byte value = grid.get(x,z);
        return value == FIXED || value == WALL;
    }
    boolean wall(int x, int z) { return grid.get(x,z) == WALL; }
    boolean lane(int x, int z) { return grid.get(x,z) == LANE; }
    void occupy(int x, int z) { grid.set(x,z,TAKEN); }
}
