package com.bitsson.gensokyou.client.resident;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.worldgen.human_village.HumanVillageSpawns;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The level reference owns a single generation of section cursors, sources and presentations. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class VillageSiteIndex {
    public static final int SCAN_POSITIONS_PER_TICK = 4096, MAX_SOURCES = 256;
    public static final double INDEX_RADIUS = 72;
    static final String PREFIX = "gensokyou:village_site/";
    private static final ResourceLocation DIMENSION = Gensokyou.id("gensokyo");
    private static final VillageSiteScan scan = new VillageSiteScan(VillageSiteIndex::invalidate);
    private static Map<Block, VillageSiteDefinition> definitions = Map.of();
    private static ClientLevel level;
    private static List<SiteSource> nearby = List.of();
    private static int resourceErrors, recycled;

    private VillageSiteIndex() {}

    static void install(VillageSiteCatalog.LoadResult catalog) {
        var table = new HashMap<Block,VillageSiteDefinition>();
        for (var definition : catalog.definitions()) table.put(BuiltInRegistries.BLOCK.get(definition.block()), definition);
        clearWorld();
        definitions = Map.copyOf(table);
        resourceErrors = catalog.errors().size();
    }

    static List<SiteSource> tick(ClientLevel current, ResidentRoute.Point viewer) {
        if (level != current) {
            clearWorld();
            level = current;
        }
        if (current == null || !current.dimension().location().equals(DIMENSION) || definitions.isEmpty()) return List.of();
        Map<Long,VillageSiteScan.Section> loaded = new HashMap<>();
        int minY = Math.max(current.getMinSection(), (int) Math.floor(viewer.y() - INDEX_RADIUS) >> 4);
        int maxY = Math.min(current.getMaxSection() - 1, (int) Math.floor(viewer.y() + INDEX_RADIUS) >> 4);
        int cx = (int) Math.floor(viewer.x()) >> 4, cz = (int) Math.floor(viewer.z()) >> 4;
        for (int x = cx - 5; x <= cx + 5; x++) for (int z = cz - 5; z <= cz + 5; z++) {
            var chunk = current.getChunkSource().getChunk(x,z,ChunkStatus.FULL,false);
            if (chunk == null) continue;
            for (int y = minY; y <= maxY; y++) {
                long key = SectionPos.asLong(x,y,z);
                if (VillageSiteScan.sectionDistance(key,viewer) > INDEX_RADIUS * INDEX_RADIUS) continue;
                var section = chunk.getSection(y - current.getMinSection());
                if (section.getBiomes().maybeHas(b -> b.is(HumanVillageSpawns.BIOME)))
                    loaded.put(key,new LoadedSection(x*16,y*16,z*16,section));
            }
        }
        nearby = scan.tick(loaded, viewer, SCAN_POSITIONS_PER_TICK);
        return nearby;
    }

    private record LoadedSection(int x, int y, int z, LevelChunkSection section) implements VillageSiteScan.Section {
        public boolean hasMarkers() { return section.maybeHas(state -> definitions.containsKey(state.getBlock())); }
        public SiteSource read(int local) {
            int dx = local & 15, dz = local >> 4 & 15, dy = local >> 8;
            var state = section.getBlockState(dx,dy,dz);
            var definition = definitions.get(state.getBlock());
            if (definition == null || !section.getNoiseBiome(dx>>2,dy>>2,dz>>2).is(HumanVillageSpawns.BIOME)) return null;
            return source(new BlockPos(x+dx,y+dy,z+dz), state, definition);
        }
    }

    private static SiteSource source(BlockPos pos, BlockState state, VillageSiteDefinition definition) {
        return new SiteSource(ChunkPos.asLong(pos), pos, state.getValue(HorizontalDirectionalBlock.FACING), definition);
    }

    public static void blockChanged(ClientLevel client, BlockPos pos, BlockState oldState, BlockState state) {
        if (level != client || oldState == state || !client.dimension().location().equals(DIMENSION)) return;
        var definition = definitions.get(state.getBlock());
        if (definition != null || definitions.containsKey(oldState.getBlock())) {
            if (definitions.containsKey(oldState.getBlock())) ClientResidents.invalidateSiteSource(prefix(pos));
            scan.changed(pos, definition == null ? null : source(pos,state,definition));
        }
        VillageSiteResidents.blockChanged(pos);
    }

    @SubscribeEvent public static void unloaded(ChunkEvent.Unload event) {
        if (level == null || event.getLevel() != level) return;
        long key = event.getChunk().getPos().toLong();
        scan.unload(key);
        nearby = nearby.stream().filter(s -> s.chunkKey() != key).toList();
        VillageSiteResidents.unload(key);
        ClientResidents.unloadSiteChunk(key);
    }

    static String prefix(BlockPos pos) { return PREFIX + pos.getX() + "/" + pos.getY() + "/" + pos.getZ() + "/"; }
    static String residentIdentity(SiteSource source, VillageSiteDefinition.Slot slot) {
        return sourceIdentity(source) + slot.id();
    }
    static String sourceIdentity(SiteSource source) {
        return prefix(source.position()) + source.definition().kind() + "/" + source.definition().variant() + "/";
    }
    static VillageSiteDefinition.Vec rotate(VillageSiteDefinition.Vec offset, Direction facing) {
        return switch (facing) {
            case SOUTH -> offset;
            case WEST -> new VillageSiteDefinition.Vec(-offset.z(), offset.y(), offset.x());
            case NORTH -> new VillageSiteDefinition.Vec(-offset.x(), offset.y(), -offset.z());
            case EAST -> new VillageSiteDefinition.Vec(offset.z(), offset.y(), -offset.x());
            default -> throw new IllegalArgumentException("horizontal direction required");
        };
    }
    static ResidentRoute.Point worldPoint(BlockPos origin, VillageSiteDefinition.Vec offset, Direction facing) {
        var rotated = rotate(offset, facing);
        return new ResidentRoute.Point(origin.getX() + .5 + rotated.x(), origin.getY() + rotated.y(), origin.getZ() + .5 + rotated.z());
    }
    static double distanceSquared(BlockPos pos, ResidentRoute.Point p) {
        double dx = pos.getX() + .5 - p.x(), dy = pos.getY() + .5 - p.y(), dz = pos.getZ() + .5 - p.z();
        return dx*dx + dy*dy + dz*dz;
    }
    public static List<SiteSource> activeSources() { return nearby; }
    static List<String> nearbySourceStatus(int limit) {
        return nearby.stream().limit(limit).map(source -> {
            var p = source.position();
            return "场所样本：" + source.definition().kind() + "/" + source.definition().variant()
                    + " @ " + p.getX() + "," + p.getY() + "," + p.getZ() + " facing=" + source.facing().getName();
        }).toList();
    }
    public static int discoveredCount() { return scan.size(); }
    public static int resourceErrorCount() { return resourceErrors; }
    public static int budgetRejected() { return scan.rejected(); }
    public static int scannedPositions() { return scan.reads(); }
    public static int pendingCount() { return scan.pending(); }
    public static int recycledCount() { return recycled; }

    private static void invalidate(SiteSource source) {
        String prefix = sourceIdentity(source);
        ClientResidents.invalidateSiteSource(prefix);
        VillageSiteResidents.forgetSource(prefix);
        ClientVillageAmbience.forgetSource(prefix);
        recycled++;
    }
    static void clearWorld() {
        scan.clear(); nearby = List.of(); level = null;
        ClientResidents.siteResourcesReloaded();
        ClientVillageAmbience.clear();
    }

    public record SiteSource(long chunkKey, BlockPos position, Direction facing, VillageSiteDefinition definition) {
        public SiteSource { position = position.immutable(); }
        public String identity() { return sourceIdentity(this); }
    }
}
