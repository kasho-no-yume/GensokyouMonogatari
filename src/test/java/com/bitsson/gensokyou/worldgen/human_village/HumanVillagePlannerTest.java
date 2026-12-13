package com.bitsson.gensokyou.worldgen.human_village;

import com.bitsson.gensokyou.landmark.LocalLandmarkColors;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import org.junit.jupiter.api.Test;

import java.util.List;
import com.bitsson.gensokyou.network.HumanVillageLayoutSyncPayload;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

import static com.bitsson.gensokyou.worldgen.human_village.BuildingInstance.BuildingCategory.RESIDENTIAL;
import static org.junit.jupiter.api.Assertions.*;

class HumanVillagePlannerTest {
    @Test void actualHouseMembershipAndFullLaneReservations() {
        var layout = new GensokyoLayout(0);
        var districts = new java.util.ArrayList<VillageDistrict>();
        var plan = HumanVillagePlanner.basePlan(0, layout, districts, new OccupancyGrid(), new VillageSettlementField(layout));
        var space = new VillageClearance(plan, districts, layout);
        var seen = new java.util.HashSet<Integer>();
        var axes = new java.util.HashSet<String>();
        assertTrue(districts.stream().anyMatch(d -> d.homes().isEmpty()));
        assertTrue(districts.stream().anyMatch(d -> d.homes().size() == 1));
        for (var d : districts) {
            assertTrue(Math.abs(HumanVillagePlan.unpackX(d.id()) - d.x()) <= 3);
            assertTrue(Math.abs(HumanVillagePlan.unpackZ(d.id()) - d.z()) <= 3);
            for (int u = -d.end(); u <= d.end(); u++) for (int v = -d.gap()/2; v < d.gap()/2; v++)
                assertFalse(space.open(d.worldX(u,v), d.worldZ(u,v)));
            for (int i : d.homes()) {
                axes.add(d.quarter() + "/" + d.gap());
                var b = plan.buildings().get(i);
                assertTrue(seen.add(i) && !b.fixed() && b.category() == RESIDENTIAL);
                int u = d.along(b.doorWorldX(), b.doorWorldZ()), v = d.across(b.doorWorldX(), b.doorWorldZ());
                assertTrue(Math.abs(u) < d.end() && Math.abs(v) <= d.gap()/2 + 2);
                assertEquals(d.quarter() ? (v<0 ? "COUNTERCLOCKWISE_90" : "CLOCKWISE_90") : (v<0 ? "NONE" : "CLOCKWISE_180"), b.rotation().name());
                for (; v != 0; v -= Integer.signum(v)) assertFalse(space.open(d.worldX(u,v), d.worldZ(u,v)));
            }
        }
        assertEquals(6, axes.size());
        assertEquals(plan.buildings().stream().filter(b -> !b.fixed() && b.category()==RESIDENTIAL).count(), seen.size());
        for (var b : plan.buildings()) if (b.hasDoorAnchor()) assertTrue(space.fixed(b.doorWorldX(), b.doorWorldZ()));
        for (var c : plan.roadCells()) assertTrue(space.fixed(c.x(),c.z()));
        for (int x = 39; x <= 47; x++) assertTrue(space.fixed(x,100));
        assertTrue(space.fixed(-176,151) && space.fixed(-200,160));
    }
    @Test void originalBuildingOrderEntrancesAndPaving() throws Exception {
        var original = java.util.Map.of(
                0L, "8e6fe9f0a6ede1f1b4fac8401a1732095d8ed90ff22dc273979bcebf94af48df",
                1L, "257c49f6befc9280c7fa16bbf8d32881a90d1603123115171560e8ece9e0ef9c",
                42L, "316a9ff3cf7a7652a18c48a5553c92eaa6c7a3c259abbe2c419533464d2f838b");
        for (long seed : new long[]{0, 1, 42}) {
            var plan = VillageTestPlans.get(seed);
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            for (var b : plan.buildings()) digest.update(b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            for (var road : plan.roadCells()) digest.update(road.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String hash = java.util.HexFormat.of().formatHex(digest.digest());
            assertEquals(original.get(seed), hash, "baseline seed " + seed);
        }
    }
    @Test void buildingsRespectBoundariesSeparationRiverAndRadialDensity() {
        for(long seed:VillageTestPlans.SEEDS) {
            var plan=VillageTestPlans.get(seed); var layout=new GensokyoLayout(seed); var bs=plan.buildings();
            long homes=bs.stream().filter(b->b.category()==RESIDENTIAL).count();
            assertEquals(2,plan.layoutVersion());
            assertTrue(homes>=500 && homes<=HumanVillagePlan.MAX_BUILDINGS,"homes="+homes);
            assertTrue(bs.stream().anyMatch(b->b.category()==RESIDENTIAL && b.radius()>700));
            assertTrue(bs.stream().filter(b->b.category()==RESIDENTIAL && b.radius()>200).count()>homes*.6);
            var field=new VillageSettlementField(layout);
            var neighborhood=new java.util.HashMap<Long,java.util.List<BuildingInstance>>();
            for(var b:bs) if(b.category()==RESIDENTIAL) neighborhood.computeIfAbsent(
                    HumanVillagePlan.pack(((b.minX()+b.maxX())/2)>>7,((b.minZ()+b.maxZ())/2)>>7),key->new java.util.ArrayList<>()).add(b);
            long[] coverage=new long[3];
            long[] area=new long[3];
            int habitableSamples=0,settledSamples=0;
            var occupied=new OccupancyGrid();
            for(int x=-2200;x<=2000;x+=64) for(int z=-1900;z<=2000;z+=64) {
                if(!field.containsLot(x,z,1,1)) continue;
                double t=field.outward(x,z);area[t<.38?0:t<.72?1:2]+=4096;
                habitableSamples++;
                boolean settled=false;
                for(int cx=(x>>7)-2;cx<=(x>>7)+2;cx++) for(int cz=(z>>7)-2;cz<=(z>>7)+2;cz++) {
                    for(var b:neighborhood.getOrDefault(HumanVillagePlan.pack(cx,cz),List.of())) {
                        int dx=Math.max(0,Math.max(b.minX()-x,x-b.maxX())),dz=Math.max(0,Math.max(b.minZ()-z,z-b.maxZ()));
                        if(dx*dx+dz*dz<=96*96) settled=true;
                    }
                }
                if(settled) settledSamples++;
            }
            assertTrue(settledSamples>habitableSamples*.65,"settlement covers too little biome: "+settledSamples+"/"+habitableSamples);
            for(int i=0;i<bs.size();i++) {
                var b=bs.get(i);
                assertTrue(HumanVillagePlanner.isSafeFromBiomeEdge(layout,(b.minX()+b.maxX())/2,(b.minZ()+b.maxZ())/2));
                assertTrue(occupied.available(b.minX(),b.minZ(),b.rotSizeX(),b.rotSizeZ(),1),"overlapping lot "+b);
                occupied.occupy(b);
                for(int x=b.minX();x<=b.maxX();x++) for(int z=b.minZ();z<=b.maxZ();z++) {
                    if(!b.templateId().getPath().equals("hv_watermill")) assertTrue(VillageRoadRouter.streamDistance(x,z)>3,b+" intrudes stream at "+x+","+z);
                    double t=field.outward(x,z);
                    coverage[t<.38?0:t<.72?1:2]++;
                }
            }
            double core=(double)coverage[0]/area[0],middle=(double)coverage[1]/area[1],outer=(double)coverage[2]/area[2];
            assertTrue(core>.18,"inner area is still too empty: "+core);
            assertTrue(core>middle && middle>outer,"density="+core+","+middle+","+outer);
        }
    }
    @Test void fixedStageIsStableAndSeededOutskirtsVary() {
        var first=VillageTestPlans.get(0); var second=VillageTestPlans.get(1);
        assertEquals(fixedGeometry(first),fixedGeometry(second));
        assertNotEquals(first.buildings().stream().filter(b->!b.fixed()).toList(),second.buildings().stream().filter(b->!b.fixed()).toList());
        assertEquals(first,HumanVillagePlanner.plan(0));
    }
    @Test void planDimensionsMatchEveryExportedColorResource() throws Exception {
        for(var b:VillageTestPlans.get(0).buildings()) {
            try(var in=getClass().getResourceAsStream("/assets/gensokyou/landmark/"+b.templateId().getPath()+".local.bin")) {
                assertNotNull(in);var colors=LocalLandmarkColors.read(in);
                assertEquals(b.sizeX(),colors.sizeX());assertEquals(b.sizeY(),colors.sizeY());assertEquals(b.sizeZ(),colors.sizeZ());
                assertEquals(colors.placementPivot(b.minX(),b.minY(),b.minZ(),b.rotation()),b.placementPivot());
            }
        }
    }
    @Test void completeSnapshotIsBoundedAndBoundaryBufferFollowsTheBiome() {
        var plan=VillageTestPlans.get(42);
        var payload=new HumanVillageLayoutSyncPayload(plan.layoutVersion(),plan.buildings().stream().map(HumanVillageLayoutSyncPayload.InstanceEntry::of).toList());
        var buffer=new FriendlyByteBuf(Unpooled.buffer());
        try {
            HumanVillageLayoutSyncPayload.STREAM_CODEC.encode(buffer,payload);
            assertTrue(buffer.readableBytes()<262144,"layout packet bytes="+buffer.readableBytes());
            assertEquals(payload,HumanVillageLayoutSyncPayload.STREAM_CODEC.decode(buffer));
        } finally {buffer.release();}
        var field=new VillageSettlementField(new GensokyoLayout(42));
        for(var b:plan.buildings()) if(!b.fixed()) assertTrue(field.containsLot(b.minX(),b.minZ(),b.rotSizeX(),b.rotSizeZ()));
    }
    private static List<String> fixedGeometry(HumanVillagePlan p) {
        return p.buildings().stream().filter(BuildingInstance::fixed).map(b->b.templateId()+":"+b.minX()+","+b.minY()+","+b.minZ()+":"+b.rotation()).toList();
    }
}
