package com.bitsson.gensokyou.worldgen.human_village;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.bitsson.gensokyou.worldgen.human_village.VillageLandscape.*;
import static org.junit.jupiter.api.Assertions.*;

class LandscapeChunksTest {
    private static final GensokyoLayout LAYOUT = new GensokyoLayout(42);
    private static final VillageDistrict LANE = new VillageDistrict(42,-25,8,false,4,3,.25,List.of(0));
    private static final Piece TREE = new Piece("rest_tree_r",-3,71,24,Rotation.NONE,0,-1);
    private static final Piece FIELD = new Piece("paddy_12",15,71,48,Rotation.CLOCKWISE_90,0,-1);

    private static HumanVillagePlan fixture() {
        var b = new BuildingInstance(ResourceLocation.parse("gensokyou:hv_machiya_v01"), BuildingInstance.BuildingCategory.RESIDENTIAL,
                -29,71,-5,9,12,10,Rotation.NONE,1,-25,71,5,true,false,1,3);
        var lane = new District(LANE,Theme.TOWN);
        return new HumanVillagePlan(2,42,List.of(b),List.of(),Set.of(),new VillageLandscape(1,List.of(lane),
                List.of(TREE,FIELD,new Piece("jar",-29,71,5,Rotation.NONE,0,0)), Set.of()));
    }

    @Test void obstructedCrownFallsBackAndRollbackRestoresTheOriginalDoor() {
        var plan = fixture();
        var space = new VillageClearance(plan,List.of(LANE),LAYOUT);
        var field = new VillageSettlementField(LAYOUT);
        var lots = new LandscapeLots(space,field,(x,z) -> x == -69 ? 72 : 71);
        var choices = new ArrayList<>(List.of(new LandscapeLots.Trial("fruit_l",-15,13,Rotation.NONE,0,-1),
                new LandscapeLots.Trial("zelkova_l",-15,13,Rotation.NONE,0,-1)));
        assertEquals("fruit_l",lots.choose(choices).key());
        assertEquals(1,lots.rejected.get("crown"));
        assertTrue(space.open(-19,13));
        assertNull(lots.tryPlace(new LandscapeLots.Trial("paddy_12",-70,18,Rotation.NONE,0,-1)));
        assertEquals(1,lots.rejected.get("slope"));
        assertNotNull(lots.tryPlace(new LandscapeLots.Trial("garden_4",-60,18,Rotation.NONE,0,-1)));
        assertNull(lots.tryPlace(new LandscapeLots.Trial("well",4480,230,Rotation.NONE,0,-1)));
        var b = plan.buildings().getFirst();
        var core = new BuildingInstance(b.templateId(),b.category(),-190,71,88,9,12,10,b.rotation(),1,-186,71,98,true,false,1,3);
        var blocked = new HumanVillagePlan(2,42,List.of(core),List.of(),Set.of(),new VillageLandscape(1,List.of(),
                List.of(new Piece("jar",-186,71,98,Rotation.NONE,0,-1)), Set.of()));
        assertTrue(VillageWalkability.reachableDoors(blocked).isEmpty());
        var restored = VillageWalkability.restoreAccess(blocked);
        assertTrue(restored.landscape().pieces().isEmpty());
        assertEquals(Set.of(HumanVillagePlan.pack(-186,98)),VillageWalkability.reachableDoors(restored));
    }

    @Test void missingOrWrongTemplateLeavesCrownChunkRetryable() {
        var data = new HumanVillageSavedData();
        data.setPlan(fixture());
        var index = new LandscapeChunks(data.plan(),LAYOUT);
        var crown = new ChunkPos(0,1);
        assertTrue(index.uses(crown));
        assertTrue(index.uses(new ChunkPos(-3,1)),"surface-only");
        assertFalse(new LandscapeChunks(data.plan().withLandscape(NONE),null).uses(crown));
        assertFalse(index.validate(crown,k -> null));
        assertFalse(index.validate(crown,k -> LandscapeTemplate.get("jar")));
        assertFalse(data.hasChunk(crown.toLong()));
        assertTrue(index.validate(crown,LandscapeTemplate::get));
        var placed = place(List.of(crown));
        assertTrue(placed.containsValue("zelkova:NONE"));
        assertFalse(placed.containsValue("bark:NONE"));
    }

    @Test void crossBoundarySlicesSurviveAnyOrderAndMidwaySave() {
        var order = new ArrayList<ChunkPos>();
        for (int x=-5;x<4;x++) for (int z=-2;z<5;z++) order.add(new ChunkPos(x,z));
        var reference = place(order);
        assertEquals("jar:NONE",reference.get(new BlockPos(-29,72,5)));
        for (var p : List.of(TREE,FIELD)) for (var c : LandscapeTemplate.get(p.key()).cells()) {
            var at = new BlockPos(p.worldX(c.x(),c.z()),p.y()+c.y(),p.worldZ(c.x(),c.z()));
            assertEquals(c.part()+":"+p.rotation(),reference.get(at));
        }
        Collections.reverse(order);
        assertEquals(reference,place(order));
        Collections.shuffle(order,new Random(401));
        order.addAll(List.copyOf(order));
        assertEquals(reference,place(order));
    }

    private static Map<BlockPos,String> place(List<ChunkPos> order) {
        var data = new HumanVillageSavedData();
        data.setPlan(fixture());
        var index = new LandscapeChunks(data.plan(),LAYOUT);
        var world = new HashMap<BlockPos,String>();
        for (int i=0;i<order.size();i++) {
            if (i==order.size()/2) {
                data = HumanVillageSavedData.load(data.save(new CompoundTag(),null),null);
                assertEquals(fixture(),data.plan());
                index = new LandscapeChunks(data.plan(),LAYOUT);
            }
            var chunk = order.get(i);
            if (!index.uses(chunk) || data.hasChunk(chunk.toLong())) continue;
            assertTrue(index.validate(chunk,LandscapeTemplate::get));
            index.emit(chunk,new LandscapeChunks.Sink() {
                @Override public void surface(int x,int z,String s) {
                    assertEquals(chunk,new ChunkPos(x>>4,z>>4));
                    assertNull(world.put(new BlockPos(x,71,z),s));
                }
                @Override public void voxel(int x,int y,int z,String key,Rotation rotation) {
                    assertEquals(chunk,new ChunkPos(x>>4,z>>4));
                    assertFalse(LANE.across(x,z)>=-2 && LANE.across(x,z)<2 && Math.abs(LANE.along(x,z))<=LANE.end());
                    world.put(new BlockPos(x,y,z),key+":"+rotation);
                }
            });
            data.markChunk(chunk.toLong());
        }
        return world;
    }
}
