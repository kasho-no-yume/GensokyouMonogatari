package com.bitsson.gensokyou.worldgen.human_village;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.world.level.block.Rotation;

import java.util.*;
import java.util.function.IntBinaryOperator;

import static com.bitsson.gensokyou.worldgen.human_village.HumanVillagePlan.pack;
import static com.bitsson.gensokyou.worldgen.human_village.LandscapeLots.Trial;
import static com.bitsson.gensokyou.worldgen.human_village.VillageLandscape.*;
import static com.bitsson.gensokyou.worldgen.human_village.VillageLandscape.Theme.*;

/** Independent streams keep changes to one layer from consuming randomness from another. */
final class VillageLandscapePlanner {
    private final HumanVillagePlan base;
    private final List<District> districts;
    private final LandscapeLots lots;
    private final Set<Integer> empty = new HashSet<>();
    private final long seed;

    VillageLandscapePlanner(HumanVillagePlan base, List<VillageDistrict> lanes, GensokyoLayout layout,
                            VillageSettlementField field, IntBinaryOperator ground) {
        this.base = base;
        seed = base.worldSeed() ^ 0x48564c3100000000L;
        districts = lanes.stream().sorted(Comparator.comparingLong(VillageDistrict::id))
                .map(d -> new District(d,theme(d))).toList();
        lots = new LandscapeLots(new VillageClearance(base,lanes,layout),field,ground);
    }

    HumanVillagePlan plan() {
        bank();
        for (int i=0; i<districts.size(); i++) if (active(i)) commons(i);
        for (int i=0; i<districts.size(); i++) if (active(i)) households(i);
        for (int i=0; i<districts.size(); i++) if (active(i)) country(i);
        for (int i=0; i<districts.size(); i++) if (active(i)) plant(i);
        var plan = base.withLandscape(new VillageLandscape(VERSION,districts,lots.pieces,empty));
        var result = VillageWalkability.restoreAccess(plan);
        com.mojang.logging.LogUtils.getLogger().info("Village landscape seed={} pieces={} rejected={} withdrawn={}",
                base.worldSeed(),result.landscape().pieces().size(),lots.rejected,lots.pieces.size()-result.landscape().pieces().size());
        return result;
    }

    private boolean active(int i) { return districts.get(i).theme() != VACANT; }
    private SplittableRandom random(long id, int stream) {
        return new SplittableRandom(HashCommon.murmurHash3(seed ^ id ^ (stream * 0x9e3779b97f4a7c15L)));
    }

    private Theme theme(VillageDistrict d) {
        if (d.homes().isEmpty()) return VACANT;
        if (VillageRoadRouter.streamDistance(d.x(),d.z()) <= 28) return WATER;
        // 96x88 cells span roughly two adjacent lanes in each direction. Use the unjittered center.
        long cell = pack(Math.floorDiv(HumanVillagePlan.unpackX(d.id())+200,96),Math.floorDiv(HumanVillagePlan.unpackZ(d.id())-100,88));
        int roll = random(cell,1).nextInt(100);
        if (roll < 22) return TOWN;
        if (d.outward() < .38) return roll < 59 ? MARKET : roll < 80 ? ARTISAN : GARDEN;
        if (d.outward() < .72) return roll < 38 ? ARTISAN : roll < 62 ? GARDEN : roll < 73 ? MARKET : roll < 92 ? FARM : FOREST;
        return roll < 62 ? FARM : roll < 92 ? FOREST : GARDEN;
    }

    private static Rotation towardLane(VillageDistrict d, int side) {
        if (d.quarter()) return side < 0 ? Rotation.COUNTERCLOCKWISE_90 : Rotation.CLOCKWISE_90;
        return side < 0 ? Rotation.NONE : Rotation.CLOCKWISE_180;
    }

    private Trial local(int i, String key, int u, int v) {
        var d = districts.get(i).lane();
        return new Trial(key,d.worldX(u,v),d.worldZ(u,v),towardLane(d,v),i,-1);
    }

    private void bank() {
        for (int x=-329; x<=0; x+=11) {
            var r = random(x,2);
            int px = x+r.nextInt(5), shore = (int)Math.round(GensokyoLayout.villageStreamCenterZ(px));
            for (int side : new int[]{-1,1}) {
                int pz = shore+side*10;
                int best = -1, distance = Integer.MAX_VALUE;
                for (int i=0;i<districts.size();i++) if (active(i)) {
                    var d = districts.get(i).lane();
                    int delta = Math.abs(px-d.x()) + Math.abs(pz-d.z());
                    if (delta < distance) { best=i; distance=delta; }
                }
                if (best < 0) continue;
                var facing = side < 0 ? Rotation.NONE : Rotation.CLOCKWISE_180;
                if (r.nextInt(3) != 0) lots.tryPlace(new Trial(r.nextBoolean()?"willow_l":"willow_r",px,pz,facing,best,-1));
                for (int off : new int[]{-4,1,4}) lots.tryPlace(new Trial("bank",px+off,shore+side*r.nextInt(7,12),facing,best,-1));
            }
        }
    }

    private void commons(int i) {
        var district = districts.get(i);
        var d = district.lane();
        var r = random(d.id(),3);
        String side = r.nextBoolean()?"_l":"_r";
        boolean seated = false;
        if (r.nextInt(100) < (district.theme()==MARKET ? 68 : 46)) {
            String preferred = switch (district.theme()) {
                case MARKET -> "stall_" + pick(r,"dango","books","fish","umbrella");
                case FOREST -> r.nextBoolean()?"jizo":"rest_tree"+side;
                case FARM, TOWN -> r.nextBoolean()?"well":"rest_tree"+side;
                default -> pick(r,"well","jizo","rest_tree"+side);
            };
            var node = flank(i,preferred,r,12);
            if (node == null && !preferred.equals("jizo")) node = flank(i,"jizo",r,6);
            seated = node != null && node.key().startsWith("rest_tree");
        }
        var trees = random(d.id(),4);
        if (seated || trees.nextInt(100) < 16) return;
        String shape = switch (district.theme()) {
            case FARM -> "fruit";
            case GARDEN -> trees.nextBoolean()?"pine":"plum";
            case FOREST -> "zelkova";
            default -> pick(trees,"zelkova","fruit","pine","zelkova");
        };
        String branch = trees.nextBoolean()?"_r":"_l";
        if (flank(i,shape+branch,trees,14) == null) flank(i,"fruit"+branch,trees,14);
    }

    private Piece flank(int i, String key, SplittableRandom r, int attempts) {
        var d = districts.get(i).lane();
        int sign = r.nextBoolean()?1:-1, start = r.nextBoolean()?1:-1;
        for (int n=0; n<attempts; n++) {
            int u = n < 6 ? d.end()+r.nextInt(1,6) : r.nextInt(1,21);
            int v = n < 6 ? d.gap()/2+r.nextInt(2,8) : r.nextInt(16,26);
            if (u*u+v*v>32*32) continue;
            var p = lots.tryPlace(local(i,key,(n%2==0?start:-start)*u,((n&2)==0?sign:-sign)*v));
            if (p != null) return p;
        }
        return null;
    }

    private enum Family {
        PLAIN(25, TOWN, "firewood jar", "flowerpot bench poor prayer"),
        WASH(15, WATER, "wash drying washboard", "basin basket"),
        GARDENER(15, GARDEN, "plum_l pine_r flowerbed", "stone lantern flowerpot"),
        FARMER(15, FARM, "garden_4 grain", "basket hay crate"),
        CRAFT(10, ARTISAN, "indigo carpenter potter kiln", "kindling vase crate"),
        SHOP(8, MARKET, "goods curtain", "parasol lantern newspaper"),
        MODEST(7, FOREST, "poor kindling", "");

        final int weight;
        final Theme theme;
        final String[] main, extra;
        Family(int weight,Theme theme,String main,String extra) {
            this.weight=weight; this.theme=theme; this.main=main.split(" "); this.extra=extra.split(" ");
        }
        static Family draw(Theme theme, SplittableRandom r) {
            if (r.nextInt(100)<45) for (var f : values()) if (f.theme==theme) return f;
            int roll = r.nextInt(95);
            for (var f : values()) if ((roll-=f.weight)<0) return f;
            throw new AssertionError();
        }
    }

    private void households(int i) {
        var district = districts.get(i);
        String last = "";
        for (int owner : district.lane().homes()) {
            var house = base.buildings().get(owner);
            long id = pack(house.minX(),house.minZ());
            if (random(id,5).nextInt(100)<7) { empty.add(owner); continue; }
            var r = random(id,6);
            Family family = Family.draw(district.theme(),r);
            String key = pick(r,family.main);
            if (key.equals(last)) key = family.main[(Arrays.asList(family.main).indexOf(key)+1)%family.main.length];
            boolean front = family==Family.SHOP;
            var placed = attach(i,owner,key,front,family==Family.FARMER,r);
            if (placed == null) {
                String small = switch (family) {
                    case SHOP -> "newspaper";
                    case GARDENER -> "flowerpot";
                    case WASH -> "basin";
                    case FARMER -> "basket";
                    case CRAFT -> "crate";
                    case PLAIN, MODEST -> last.equals("kindling")?"poor":"kindling";
                };
                if (small.equals(last)) small = "jar";
                placed = attach(i,owner,small,front,false,r);
            }
            if (placed == null) continue;
            last = placed.key();
            if (family==Family.MODEST) continue;
            var detail = random(id,7);
            int count = detail.nextInt(3);
            int start = detail.nextInt(family.extra.length);
            for (int j=0;j<count;j++) {
                String extra = family.extra[(start+j)%family.extra.length];
                if (!extra.equals(last)) attach(i,owner,extra,front,false,detail);
            }
        }
    }

    private Piece attach(int district, int owner, String key, boolean front, boolean rear, SplittableRandom r) {
        var b = base.buildings().get(owner);
        var model = LandscapeTemplate.get(key);
        int side = r.nextBoolean() ? 1 : -1;
        // Relative to the door. Across a narrow lane, use only what the facade setback already affords.
        int[] priority = rear ? new int[]{2,1,0} : front ? new int[]{0,1,2} : new int[]{1,0,2};
        for (int location : priority) for (int n=0; n<2; n++) {
            int s = n==0 ? side : -side;
            int dx = s * Math.max(2, b.sizeX()/2-model.width()/2-r.nextInt(2));
            int dz = location==0 ? model.depth()/2 : -b.sizeZ()-1-(model.depth()-1)/2;
            if (location==1) {
                dx = s * (b.sizeX()/2+1+model.width()/2);
                dz = -r.nextInt(2,b.sizeZ()-1);
            }
            int x = b.doorWorldX()+Piece.offsetX(b.rotation(),dx,dz), z = b.doorWorldZ()+Piece.offsetZ(b.rotation(),dx,dz);
            var placed = lots.tryPlace(new Trial(key,x,z,b.rotation(),district,owner));
            if (placed != null) return placed;
        }
        return null;
    }

    private void country(int i) {
        var district = districts.get(i);
        var d = district.lane();
        if (d.outward()<.49) return;
        var r = random(d.id(),8);
        if (district.theme()==FARM && r.nextInt(4)!=0) {
            var options = new ArrayList<Trial>();
            for (String key : List.of("paddy_14","paddy_12","garden_7","garden_5","garden_4")) {
                for (int n=0;n<6;n++) {
                    int u = (n%2==0?1:-1)*r.nextInt(11,32);
                    int v = ((n&2)==0?-1:1)*r.nextInt(12,32);
                    options.add(local(i,key,u,v));
                }
            }
            var p = lots.choose(options);
            if (p!=null && p.key().startsWith("paddy")) return;
        }
        if (district.theme()!=FOREST && district.theme()!=FARM && r.nextInt(5)!=0) return;
        int u = r.nextInt(-21,22), v = r.nextBoolean()?25:-25;
        boolean orchard = district.theme()==FARM;
        int count = 0;
        for (int n=0;n<9;n++) {
            String shape = orchard ? "fruit" : pick(r,"pine","zelkova","fruit");
            int a = u+(n%3-1)*8+r.nextInt(-1,2), b = v+(n/3-1)*8+r.nextInt(-1,2);
            if (lots.tryPlace(local(i,shape+(r.nextBoolean()?"_l":"_r"),a,b))!=null) count++;
        }
        if (count >= 3) lots.tryPlace(local(i,orchard?"basket":"shrine_notice",u+4,v+4));
    }

    private void plant(int i) {
        var d = districts.get(i).lane();
        var r = random(d.id(),9);
        int attempts = d.gap()==4 ? 4 : 9;
        for (int n=0;n<attempts;n++) {
            int u = r.nextInt(-26,27), v = (r.nextBoolean()?-1:1) * r.nextInt(d.gap()/2+2,27);
            lots.tryPlace(local(i,pick(r,"meadow","verge","hedge","verge"),u,v));
        }
    }

    private static String pick(SplittableRandom r,String... choices) { return choices[r.nextInt(choices.length)]; }
}
