package com.bitsson.gensokyou.worldgen.human_village;

import com.bitsson.gensokyou.registry.LandmarkBlocks;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.registry.VillageBlocks;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;

import java.io.IOException;
import java.util.*;
import java.util.function.Function;

import static com.bitsson.gensokyou.worldgen.human_village.VillageLandscape.*;

/** Stateless placement within each slice. Neither lookup nor placement needs the neighboring terrain. */
final class LandscapeChunks {
    private static final int RADIUS = 39;
    private static final class Slice {
        final List<VillageDistrict> lanes = new ArrayList<>();
        final List<Piece> pieces = new ArrayList<>();
        final List<Piece> shadows = new ArrayList<>();
    }
    private final Long2ObjectOpenHashMap<Slice> slices = new Long2ObjectOpenHashMap<>();
    private final VillageClearance clearance;
    private final long seed;
    private ResourceManager source;
    private Map<String, LandscapeTemplate> resources = Map.of();

    LandscapeChunks(HumanVillagePlan plan, GensokyoLayout layout) {
        this.seed = plan.worldSeed();
        if (plan.landscape().version() == 0) { clearance = null; return; }
        var lanes = plan.landscape().districts().stream().map(District::lane).toList();
        clearance = new VillageClearance(plan,lanes,layout);
        for (var d : lanes) {
            if (d.homes().isEmpty()) continue;
            for (int cx = (d.x()-RADIUS)>>4; cx <= (d.x()+RADIUS)>>4; cx++) {
                for (int cz = (d.z()-RADIUS)>>4; cz <= (d.z()+RADIUS)>>4; cz++) slice(cx,cz).lanes.add(d);
            }
        }
        for (var piece : plan.landscape().pieces()) {
            var model = LandscapeTemplate.get(piece.key());
            var box = model.bounds(piece);
            for (int cx = box.minX()>>4; cx <= box.maxX()>>4; cx++) for (int cz = box.minZ()>>4; cz <= box.maxZ()>>4; cz++) {
                slice(cx,cz).pieces.add(piece);
            }
            if (model.tree()) for (int cx = (piece.x()-5)>>4; cx <= (piece.x()+5)>>4; cx++) {
                for (int cz = (piece.z()-5)>>4; cz <= (piece.z()+5)>>4; cz++) slice(cx,cz).shadows.add(piece);
            }
        }
        for (var s : slices.values()) s.pieces.sort(Comparator.comparingInt(p -> LandscapeTemplate.get(p.key()).layer()));
    }

    private Slice slice(int cx, int cz) {
        return slices.computeIfAbsent(ChunkPos.asLong(cx,cz), (long k) -> new Slice());
    }
    boolean uses(ChunkPos chunk) { return slices.containsKey(chunk.toLong()); }

    boolean preflight(ChunkPos chunk, ResourceManager manager) {
        var s = slices.get(chunk.toLong());
        if (s == null || s.pieces.isEmpty()) return true;
        if (manager != source) {
            var id = ResourceLocation.fromNamespaceAndPath("gensokyou", LandscapeTemplate.FILE);
            try (var reader = manager.openAsReader(id)) {
                resources = LandscapeTemplate.read(reader);
                source = manager;
            } catch (IOException | RuntimeException e) {
                LogUtils.getLogger().error("Village landscape {} {} missing or invalid {}",chunk,s.pieces.getFirst().key(),id,e);
                return false;
            }
        }
        boolean valid = validate(chunk, resources::get);
        if (!valid) source = null;
        return valid;
    }

    boolean validate(ChunkPos chunk, Function<String, LandscapeTemplate> lookup) {
        var s = slices.get(chunk.toLong());
        if (s != null) for (var piece : s.pieces) {
            if (!LandscapeTemplate.get(piece.key()).equals(lookup.apply(piece.key()))) {
                LogUtils.getLogger().error("Missing or mismatched village landscape {} in {}", piece.key(),chunk);
                return false;
            }
        }
        return true;
    }

    interface Sink {
        void surface(int x, int z, String material);
        void voxel(int x, int y, int z, String material, Rotation facing);
    }

    void place(ChunkPos chunk, ServerLevel level) {
        emit(chunk, new Sink() {
            @Override public void surface(int x, int z, String material) {
                int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR,x,z)-1;
                var pos = new BlockPos(x,y,z);
                var state = level.getBlockState(pos);
                if ((state.is(LandmarkBlocks.PACKED_EARTH.get()) || state.is(ModBlocks.GENSOKYO_GRASS_BLOCK.get()))
                        && level.getBlockState(pos.above()).isAir()) {
                    HumanVillageStreamPlacer.set(level,x,y,z,VillageBlocks.state(material,Rotation.NONE));
                }
            }
            @Override public void voxel(int x,int y,int z,String part,Rotation rotation) {
                HumanVillageStreamPlacer.set(level,x,y,z,VillageBlocks.state(part,rotation));
            }
        });
    }

    void emit(ChunkPos chunk, Sink out) {
        var s = slices.get(chunk.toLong());
        if (s == null) return;
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                if (clearance.fixed(x,z)) continue;
                String surface = surface(s,x,z);
                if (surface != null) out.surface(x,z,surface);
            }
        }
        for (var p : s.pieces) for (var c : LandscapeTemplate.get(p.key()).cells()) {
            int x = p.worldX(c.x(),c.z()), z = p.worldZ(c.x(),c.z());
            if ((x>>4) == chunk.x && (z>>4) == chunk.z) out.voxel(x,p.y()+c.y(),z,c.part(),p.rotation());
        }
    }

    private String surface(Slice s, int x, int z) {
        VillageDistrict nearest = null;
        int dist = RADIUS * RADIUS;
        for (var d : s.lanes) {
            int dx = d.x()-x, dz = d.z()-z, r = dx*dx+dz*dz;
            if (r < dist) { nearest = d; dist = r; }
        }
        double river = VillageRoadRouter.streamDistance(x,z);
        double noise = noise(x,z,9)*.74 + noise(x,z,3)*.26;
        if (river < 10 + noise*4) return noise < .43 ? "pebbles" : "moss";
        if (nearest == null || dist > (30+noise*9)*(30+noise*9)) return null;
        int edge = Math.abs(nearest.across(x,z)*2+1);
        if (clearance.lane(x,z)) return edge <= 3 || noise < .61 ? null : "trodden";
        for (var p : s.shadows) {
            int dx=p.x()-x, dz=p.z()-z;
            if (dx*dx+dz*dz <= 5+noise*15) return noise > .36 ? "leaves" : "moss";
        }
        boolean wall = clearance.wall(x+1,z) || clearance.wall(x-1,z) || clearance.wall(x,z+1) || clearance.wall(x,z-1);
        if (wall && noise > .49 && value(x,z) > .22) return "moss";
        if (edge < nearest.gap()+2+noise*4 && Math.abs(nearest.along(x,z)) <= nearest.end()+3) return "trodden";
        double cutoff = .75 - nearest.outward()*.54;
        if (noise < cutoff-.06) return null;
        if (noise < cutoff) return "trodden";
        if (noise > .79) return "pebbles";
        return "grass";
    }

    private double noise(int x, int z, int step) {
        int u = Math.floorDiv(x,step), v = Math.floorDiv(z,step);
        double a = Math.floorMod(x,step)/(double)step, b = Math.floorMod(z,step)/(double)step;
        return (value(u,v)*(1-a)+value(u+1,v)*a)*(1-b) + (value(u,v+1)*(1-a)+value(u+1,v+1)*a)*b;
    }

    private double value(int u, int v) {
        return (it.unimi.dsi.fastutil.HashCommon.murmurHash3(seed ^ HumanVillagePlan.pack(u,v) ^ 0x4847563101L) >>> 11) * 0x1.0p-53;
    }
}
