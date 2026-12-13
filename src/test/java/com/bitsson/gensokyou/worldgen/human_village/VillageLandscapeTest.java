package com.bitsson.gensokyou.worldgen.human_village;

import com.bitsson.gensokyou.network.HumanVillageLayoutSyncPayload;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static com.bitsson.gensokyou.worldgen.human_village.HumanVillagePlan.pack;
import static com.bitsson.gensokyou.worldgen.human_village.VillageLandscape.*;
import static org.junit.jupiter.api.Assertions.*;

class VillageLandscapeTest {
    private static final Path REPORT = Path.of("build/village-landscape");
    private static final Set<String> SITES = Set.of("well","rest_tree","stall","field_path","flowers","chimney","chime");

    @Test void allSevenFamiliesFitNarrowLanesAndCanMoveBehindTheHouse() {
        var plan = VillageTestPlans.get(42);
        var narrow = new HashSet<String>();
        var rear = new HashSet<String>();
        var seen = new HashSet<Integer>();
        for (var piece : plan.landscape().pieces()) {
            if (piece.owner()<0 || !seen.add(piece.owner())) continue;
            var house = plan.buildings().get(piece.owner());
            var lane = plan.landscape().districts().get(piece.district()).lane();
            String family = switch (piece.key()) {
                case "firewood", "jar" -> "plain";
                case "wash", "drying", "washboard" -> "laundry";
                case "plum_l", "pine_r", "flowerbed" -> "gardener";
                case "garden_4", "grain" -> "farmer";
                case "indigo", "carpenter", "potter", "kiln" -> "artisan";
                case "goods", "curtain" -> "merchant";
                case "poor", "kindling" -> "modest";
                default -> null; // Smaller wall decoration after a rejected trial.
            };
            if (family==null) continue;
            var bounds = LandscapeTemplate.get(piece.key()).bounds(piece);
            if (lane.gap()==4) {
                for (int x=bounds.minX();x<=bounds.maxX();x++) for (int z=bounds.minZ();z<=bounds.maxZ();z++) {
                    int v=lane.across(x,z);
                    assertTrue(Math.abs(lane.along(x,z))>lane.end() || v < -2 || v >= 2);
                }
                narrow.add(family);
            }
            boolean behind = switch (house.rotation()) {
                case NONE -> bounds.maxZ()<house.minZ();
                case CLOCKWISE_90 -> bounds.minX()>house.maxX();
                case CLOCKWISE_180 -> bounds.minZ()>house.maxZ();
                case COUNTERCLOCKWISE_90 -> bounds.maxX()<house.minX();
            };
            if (behind) rear.add(family);
        }
        assertEquals(7,narrow.size(),narrow.toString());
        assertEquals(narrow,rear);
        assertTrue(Collections.disjoint(plan.landscape().emptyYards(),seen));
    }

    @Test void resolvedCoverageAndLandscapeBudgetsBySeed() throws Exception {
        Files.createDirectories(REPORT);
        for (long seed : new long[]{0,1,42}) {
            var plan = VillageTestPlans.get(seed);
            var landscape = plan.landscape();
            var counts = new TreeMap<String,Integer>();
            var homes = new HashSet<Integer>();
            var owners = new HashSet<Integer>();
            var themes = new TreeMap<Theme,Integer>();
            var sites = new TreeMap<String,String>();
            var vicinity = new HashMap<Long,List<Piece>>();
            var lines = new ArrayList<String>();
            lines.add("id,x,z,axis,gap,theme,outward,homes,tree,node");
            var byOwner = new HashMap<Integer,List<String>>();
            var byGroup = new HashMap<Integer,List<Piece>>();
            var layout = new GensokyoLayout(seed);
            var space = new VillageClearance(plan,landscape.districts().stream().map(District::lane).toList(),layout);
            for (var p : landscape.pieces()) {
                var model = LandscapeTemplate.get(p.key());
                var district = landscape.districts().get(p.district());
                assertFalse(district.lane().homes().isEmpty());
                var box = model.bounds(p);
                for (int x=box.minX(); x<=box.maxX(); x++) for (int z=box.minZ(); z<=box.maxZ(); z++) {
                    assertTrue(space.open(x,z),p::toString);
                    space.occupy(x,z);
                }
                if (p.owner()>=0) {
                    assertTrue(district.lane().homes().contains(p.owner()));
                    assertEquals(plan.buildings().get(p.owner()).rotation(),p.rotation());
                    assertFalse(landscape.emptyYards().contains(p.owner()));
                    byOwner.computeIfAbsent(p.owner(), id -> new ArrayList<>()).add(p.key());
                }
                counts.merge(p.key(),1,Integer::sum);
                if (model.tree() || model.node()) vicinity.computeIfAbsent(pack(p.x()>>5,p.z()>>5),k -> new ArrayList<>()).add(p);
                if (district.lane().peripheral()) byGroup.computeIfAbsent(p.district(),k->new ArrayList<>()).add(p);
                if (p.key().startsWith("willow") || p.key().equals("bank")) assertTrue(VillageRoadRouter.streamDistance(p.x(),p.z())<=13);
                for (var c : model.cells()) if (SITES.contains(c.part()) && !sites.containsKey(c.part())) {
                    sites.put(c.part(),p.worldX(c.x(),c.z())+","+(p.y()+c.y())+","+p.worldZ(c.x(),c.z())+" "+p.rotation()+" "+p.key());
                }
            }
            int groups=0, trees=0, nodes=0;
            for (var district : landscape.districts()) {
                var d = district.lane();
                if (d.homes().isEmpty()) { assertEquals(Theme.VACANT,district.theme()); continue; }
                if (district.theme()==Theme.WATER) assertTrue(VillageRoadRouter.streamDistance(d.x(),d.z())<=28);
                themes.merge(district.theme(),1,Integer::sum);
                boolean tree=false, node=false;
                for (int x=(d.x()>>5)-1; x<=(d.x()>>5)+1; x++) for (int z=(d.z()>>5)-1; z<=(d.z()>>5)+1; z++) {
                    for (var p : vicinity.getOrDefault(pack(x,z),List.of())) {
                        if (Math.hypot(p.x()-d.x(),p.z()-d.z())>32) continue;
                        var model = LandscapeTemplate.get(p.key());
                        tree |= model.tree(); node |= model.node();
                    }
                }
                lines.add(d.id()+","+d.x()+","+d.z()+","+(d.quarter()?"Z":"X")+","+d.gap()+","+district.theme()+","+d.outward()+","+d.homes().size()+","+tree+","+node);
                if (!d.peripheral()) continue;
                groups++;
                if (tree) trees++;
                if (node) nodes++;
                homes.addAll(d.homes());
                List<String> previous = null;
                for (int id : d.homes()) {
                    var set = byOwner.get(id);
                    if (set != null) {
                        owners.add(id);
                        assertTrue(set.size()<=3);
                        assertNotEquals(previous,set,"adjacent households in "+d.id());
                    }
                    previous = set;
                }
            }
            Files.write(REPORT.resolve("districts-"+seed+".csv"),lines);
            long empty = homes.stream().filter(landscape.emptyYards()::contains).count();
            var packet = new HumanVillageLayoutSyncPayload(plan.layoutVersion(),plan.buildings().stream().map(HumanVillageLayoutSyncPayload.InstanceEntry::of).toList());
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            int bytes;
            try { HumanVillageLayoutSyncPayload.STREAM_CODEC.encode(buf,packet); bytes=buf.readableBytes(); }
            finally { buf.release(); }
            int earth = probe(plan,layout);
            var summary = "seed="+seed+" groups="+groups+" trees="+trees+" nodes="+nodes+" homes="+homes.size()+" furnished="+owners.size()+" empty="+empty
                    +" earth="+earth+" ms="+VillageTestPlans.MILLIS.get(seed)+" buildings="+plan.buildings().size()+" packet="+bytes
                    +" nbtBefore="+size(plan.withLandscape(NONE))+" nbtAfter="+size(plan)+"\n"+themes+"\n"+counts+"\n"+sites;
            Files.writeString(REPORT.resolve("coverage-"+seed+".txt"),summary);
            System.out.println(summary);
            assertEquals(SITES,sites.keySet());
            assertEquals(7,themes.size());
            assertTrue(trees>=groups*.60 && nodes>=groups*.25 && owners.size()>=homes.size()*.5 && empty>=homes.size()*.05,summary);
            assertTrue(bytes<262144);
            assertTrue(counts.keySet().containsAll(List.of("wash","firewood","flowerpot","basket","indigo","prayer","kiln","bank")));
            for (String key : List.of("well","jizo","rest_tree","garden","paddy","stall"))
                assertTrue(byGroup.values().stream().flatMap(List::stream).anyMatch(p->p.key().startsWith(key)),key);
            for (Theme theme : List.of(Theme.FOREST,Theme.FARM)) assertTrue(byGroup.entrySet().stream().anyMatch(e ->
                    landscape.districts().get(e.getKey()).theme()==theme && e.getValue().stream().filter(p->p.owner()==-1
                            && (theme==Theme.FARM?p.key().startsWith("fruit"):LandscapeTemplate.get(p.key()).tree())).count()>=3));
            assertTrue(earth>=64*3,summary);
        }
    }

    private static int size(HumanVillagePlan plan) throws IOException {
        var data = new HumanVillageSavedData(); data.setPlan(plan);
        var output = new ByteArrayOutputStream();
        NbtIo.writeCompressed(data.save(new CompoundTag(),null),output);
        return output.size();
    }

    /** Dry all-earth starting surface. The integrated probe additionally checks actual biome and heightmap. */
    private static int probe(HumanVillagePlan plan, GensokyoLayout layout) {
        var index = new LandscapeChunks(plan,layout);
        var earth = new HashSet<Long>();
        for (int[] off : new int[][]{{256,0},{0,256},{-256,0}}) {
            var chunk = new ChunkPos((-200+off[0])>>4,(100+off[1])>>4);
            for (int x=chunk.getMinBlockX();x<=chunk.getMaxBlockX();x++) for (int z=chunk.getMinBlockZ();z<=chunk.getMaxBlockZ();z++) earth.add(pack(x,z));
            index.emit(chunk,new LandscapeChunks.Sink() {
                @Override public void surface(int x,int z,String material) { earth.remove(pack(x,z)); }
                @Override public void voxel(int x,int y,int z,String key,Rotation r) { earth.remove(pack(x,z)); }
            });
        }
        for (var b : plan.buildings()) earth.removeIf(k -> b.containsColumn(HumanVillagePlan.unpackX(k),HumanVillagePlan.unpackZ(k)));
        for (var c : plan.roadCells()) if (c.type()!=HumanVillagePlan.RoadType.EARTH) earth.remove(c.key());
        return earth.size();
    }

    @Test void siteOffsetsFollowVisibleComponentsInAllOrientations() throws IOException {
        var fixtures = JsonParser.parseString(Files.readString(Path.of("design/human_village_landscape/rotation-fixtures.json"))).getAsJsonArray();
        assertEquals(28,fixtures.size());
        for (var entry : fixtures) {
            var fixture = entry.getAsJsonObject();
            var kind = fixture.get("kind").getAsString();
            var definition = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/gensokyou/village_sites/"+kind+".json"))).getAsJsonObject();
            assertEquals(1,definition.get("version").getAsInt());
            assertEquals("gensokyou:village_"+kind,definition.get("block").getAsString());
            int r = List.of("south","west","north","east").indexOf(fixture.get("facing").getAsString());
            var p = new Piece(kind,15,72,-1,Rotation.values()[r],0,-1);
            for (var e : definition.getAsJsonArray("slots")) {
                var slot = e.getAsJsonObject();
                var expect = fixture.getAsJsonObject("points").getAsJsonArray(slot.get("id").getAsString());
                for (int i=0;i<expect.size();i++) {
                    var offset = slot.has("points")?slot.getAsJsonArray("points").get(i).getAsJsonArray():slot.getAsJsonArray("offset");
                    int x=offset.get(0).getAsInt(),y=offset.get(1).getAsInt(),z=offset.get(2).getAsInt();
                    assertEquals("["+p.worldX(x,z)+","+(72+y)+","+p.worldZ(x,z)+"]",expect.get(i).toString());
                    if (kind.equals("well") && x==1) assertEquals(List.of("[16,72,0]","[14,72,0]","[14,72,-2]","[16,72,-2]").get(r),expect.get(i).toString());
                }
            }
        }
    }
}
