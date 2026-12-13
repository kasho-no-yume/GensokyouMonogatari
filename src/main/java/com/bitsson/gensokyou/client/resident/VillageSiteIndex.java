package com.bitsson.gensokyou.client.resident;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Loaded-chunk-only, budgeted source index for landscape features. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class VillageSiteIndex {
    public static final int SCAN_POSITIONS_PER_TICK = 4096;
    public static final int MAX_SOURCES = 256;
    public static final double INDEX_RADIUS = 72;
    private static final ResourceLocation VILLAGE_DIMENSION = Gensokyou.id("gensokyo");
    private static final Map<Block, VillageSiteDefinition> definitions = new HashMap<>();
    private static final Map<Long, ChunkWork> scanning = new HashMap<>();
    private static final Map<Long, LinkedHashMap<BlockPos, SiteSource>> chunks = new HashMap<>();
    private static final Set<Long> scanned = new HashSet<>();
    private static ClientLevel level;
    private static List<SiteSource> nearby = List.of();
    private static ResidentRoute.Point lastScanViewer;
    private static int resourceErrors;
    private static int budgetRejected;
    private static int scannedPositions;
    private static int recycled;

    private VillageSiteIndex() {}

    public static void install(VillageSiteCatalog.LoadResult catalog) {
        clearWorld();
        definitions.clear();
        resourceErrors = catalog.errors().size();
        for (var definition : catalog.definitions()) {
            Block block = BuiltInRegistries.BLOCK.get(definition.block());
            if (block == net.minecraft.world.level.block.Blocks.AIR
                    || !block.defaultBlockState().hasProperty(HorizontalDirectionalBlock.FACING)) {
                resourceErrors++;
                continue;
            }
            definitions.put(block, definition);
        }
    }

    public static List<SiteSource> tick(ClientLevel current, ResidentRoute.Point viewer) {
        if (level != current) {
            clearWorld();
            level = current;
        }
        if (current == null || !current.dimension().location().equals(VILLAGE_DIMENSION)) {
            nearby = List.of();
            return nearby;
        }
        var loaded = nearbyLoaded(current, viewer);
        if (lastScanViewer == null || lastScanViewer.distance(viewer) >= 8) {
            lastScanViewer = viewer;
            for (long key : loaded) scanning.putIfAbsent(key, new ChunkWork(key));
        }
        scanning.keySet().retainAll(loaded);
        scanned.retainAll(loaded);
        for (long key : chunks.keySet().stream().filter(key -> !loaded.contains(key)).toList()) removeChunk(key);
        for (long key : loaded) if (!scanned.contains(key) && !scanning.containsKey(key)) scanning.put(key, new ChunkWork(key));

        int remaining = SCAN_POSITIONS_PER_TICK;
        scannedPositions = 0;
        var todo = scanning.values().stream().sorted(Comparator.comparingDouble(work -> distanceToChunk(work.key, viewer))).toList();
        for (ChunkWork work : todo) {
            if (remaining == 0) break;
            LevelChunk chunk = loadedChunk(current, work.key);
            if (chunk == null) {
                scanning.remove(work.key);
                removeChunk(work.key);
                continue;
            }
            int spent = work.scan(chunk, remaining, viewer);
            remaining -= spent;
            scannedPositions += spent;
            if (work.done) {
                replaceChunk(work.key, List.copyOf(work.found));
                scanning.remove(work.key);
                scanned.add(work.key);
                enforceBudget(viewer);
            }
        }
        var candidates = allSources().stream().filter(source -> distanceSquared(source.position(), viewer) <= INDEX_RADIUS * INDEX_RADIUS)
                .sorted(Comparator.comparingDouble((SiteSource source) -> distanceSquared(source.position(), viewer))
                        .thenComparing(SiteSource::identity)).toList();
        nearby = candidates.stream().limit(MAX_SOURCES).toList();
        return nearby;
    }

    public static void blockChanged(ClientLevel changedLevel, BlockPos pos) {
        if (level != null && level != changedLevel) return;
        BlockPos keyPos = pos.immutable();
        var entries = chunks.get(ChunkPos.asLong(keyPos.getX() >> 4, keyPos.getZ() >> 4));
        SiteSource previous = entries == null ? null : entries.remove(keyPos);
        if (entries != null && entries.isEmpty()) chunks.remove(ChunkPos.asLong(keyPos.getX() >> 4, keyPos.getZ() >> 4));
        if (previous != null) invalidate(previous);
        var definition = definitions.get(changedLevel.getBlockState(keyPos).getBlock());
        if (definition != null && changedLevel.hasChunk(keyPos.getX() >> 4, keyPos.getZ() >> 4)) {
            Direction facing = changedLevel.getBlockState(keyPos).getValue(HorizontalDirectionalBlock.FACING);
            long chunk = ChunkPos.asLong(keyPos.getX() >> 4, keyPos.getZ() >> 4);
            chunks.computeIfAbsent(chunk, ignored -> new LinkedHashMap<>())
                    .put(keyPos, new SiteSource(chunk, keyPos, facing, definition));
            scanned.add(chunk);
        }
        VillageSiteResidents.blockChanged(keyPos, definition == null ? null : sourceAt(changedLevel, keyPos, definition));
        rebuildNearby();
    }

    private static SiteSource sourceAt(ClientLevel level, BlockPos pos, VillageSiteDefinition definition) {
        long chunk = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
        return new SiteSource(chunk, pos, level.getBlockState(pos).getValue(HorizontalDirectionalBlock.FACING), definition);
    }

    @SubscribeEvent public static void loaded(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ClientLevel client) || !client.dimension().location().equals(VILLAGE_DIMENSION)) return;
        long key = ChunkPos.asLong(event.getChunk().getPos().x, event.getChunk().getPos().z);
        scanned.remove(key);
        scanning.put(key, new ChunkWork(key));
    }

    @SubscribeEvent public static void unloaded(ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ClientLevel client) || !client.dimension().location().equals(VILLAGE_DIMENSION)) return;
        long key = ChunkPos.asLong(event.getChunk().getPos().x, event.getChunk().getPos().z);
        scanning.remove(key);
        scanned.remove(key);
        removeChunk(key);
        rebuildNearby();
    }

    public static String residentIdentity(SiteSource source, VillageSiteDefinition.Slot slot) {
        var pos = source.position();
        return "gensokyou:village_site/" + pos.getX() + "/" + pos.getY() + "/" + pos.getZ() + "/"
                + source.definition().kind() + "/" + slot.id();
    }
    public static String sourceIdentity(SiteSource source) {
        var pos = source.position();
        return "gensokyou:village_site/" + pos.getX() + "/" + pos.getY() + "/" + pos.getZ() + "/";
    }
    public static VillageSiteDefinition.Vec rotate(VillageSiteDefinition.Vec offset, Direction facing) {
        return switch (facing) {
            case SOUTH -> offset;
            case WEST -> new VillageSiteDefinition.Vec(-offset.z(), offset.y(), offset.x());
            case NORTH -> new VillageSiteDefinition.Vec(-offset.x(), offset.y(), -offset.z());
            case EAST -> new VillageSiteDefinition.Vec(offset.z(), offset.y(), -offset.x());
            default -> throw new IllegalArgumentException("horizontal direction required");
        };
    }
    public static ResidentRoute.Point worldPoint(BlockPos origin, VillageSiteDefinition.Vec offset, Direction facing) {
        var rotated = rotate(offset, facing);
        return new ResidentRoute.Point(origin.getX() + .5 + rotated.x(), origin.getY() + rotated.y(),
                origin.getZ() + .5 + rotated.z());
    }

    public static List<SiteSource> activeSources() { return nearby; }
    public static int discoveredCount() { return allSources().size(); }
    public static int resourceErrorCount() { return resourceErrors; }
    public static int budgetRejected() { return budgetRejected; }
    public static int scannedPositions() { return scannedPositions; }
    public static int recycledCount() { return recycled; }
    public static void recycled() { recycled++; }

    private static Set<Long> nearbyLoaded(ClientLevel current, ResidentRoute.Point viewer) {
        Set<Long> result = new HashSet<>();
        int cx = (int) Math.floor(viewer.x()) >> 4, cz = (int) Math.floor(viewer.z()) >> 4;
        for (int x = cx - 6; x <= cx + 6; x++) for (int z = cz - 6; z <= cz + 6; z++) {
            long key = ChunkPos.asLong(x, z);
            if (distanceToChunk(key, viewer) <= 88 * 88 && current.hasChunk(x, z)) result.add(key);
        }
        return result;
    }
    private static double distanceToChunk(long key, ResidentRoute.Point p) {
        double minX = ChunkPos.getX(key) * 16.0, minZ = ChunkPos.getZ(key) * 16.0;
        double dx = Math.max(0, Math.max(minX - p.x(), p.x() - minX - 16));
        double dz = Math.max(0, Math.max(minZ - p.z(), p.z() - minZ - 16));
        return dx * dx + dz * dz;
    }
    private static double distanceSquared(BlockPos pos, ResidentRoute.Point p) {
        double dx = pos.getX() + .5 - p.x(), dy = pos.getY() + .5 - p.y(), dz = pos.getZ() + .5 - p.z();
        return dx * dx + dy * dy + dz * dz;
    }
    private static LevelChunk loadedChunk(ClientLevel level, long key) {
        int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
        if (!level.hasChunk(x, z)) return null;
        return level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
    }
    private static List<SiteSource> allSources() { return chunks.values().stream().flatMap(map -> map.values().stream()).toList(); }
    private static void replaceChunk(long key, List<SiteSource> sources) {
        LinkedHashMap<BlockPos, SiteSource> next = new LinkedHashMap<>();
        sources.stream().sorted(Comparator.comparingLong(source -> source.position().asLong()))
                .forEach(source -> next.put(source.position(), source));
        var old = chunks.getOrDefault(key, new LinkedHashMap<>());
        old.values().forEach(source -> { if (!source.equals(next.get(source.position()))) invalidate(source); });
        if (next.isEmpty()) chunks.remove(key); else chunks.put(key, next);
    }
    private static void enforceBudget(ResidentRoute.Point viewer) {
        var ranked = allSources().stream().sorted(Comparator.comparingDouble((SiteSource source) -> distanceSquared(source.position(), viewer))
                .thenComparing(SiteSource::identity)).toList();
        if (ranked.size() <= MAX_SOURCES) return;
        Set<String> keep = ranked.stream().limit(MAX_SOURCES).map(SiteSource::identity).collect(java.util.stream.Collectors.toSet());
        for (long key : List.copyOf(chunks.keySet())) {
            var entries = chunks.get(key);
            if (entries == null) continue;
            entries.values().removeIf(source -> {
                if (keep.contains(source.identity())) return false;
                invalidate(source);
                budgetRejected++;
                return true;
            });
            if (entries.isEmpty()) chunks.remove(key);
        }
    }
    private static void removeChunk(long key) {
        var removed = chunks.remove(key);
        if (removed != null) removed.values().forEach(VillageSiteIndex::invalidate);
        nearby = nearby.stream().filter(source -> source.chunkKey() != key).toList();
    }
    private static void invalidate(SiteSource source) {
        String prefix = sourceIdentity(source);
        ClientResidents.invalidateSiteSource(prefix);
        VillageSiteResidents.forgetSource(prefix);
        ClientVillageAmbience.forgetSource(prefix);
        recycled++;
    }
    private static void rebuildNearby() {
        var player = net.minecraft.client.Minecraft.getInstance().player;
        if (player == null) { nearby = List.of(); return; }
        var position = player.position();
        var viewer = new ResidentRoute.Point(position.x, position.y, position.z);
        nearby = allSources().stream().filter(source -> distanceSquared(source.position(), viewer) <= INDEX_RADIUS * INDEX_RADIUS)
                .sorted(Comparator.comparingDouble((SiteSource source) -> distanceSquared(source.position(), viewer))
                        .thenComparing(SiteSource::identity)).limit(MAX_SOURCES).toList();
    }
    public static void clearWorld() {
        chunks.values().stream().flatMap(map -> map.values().stream()).toList().forEach(VillageSiteIndex::invalidate);
        scanning.clear(); scanned.clear(); chunks.clear(); nearby = List.of(); level = null; lastScanViewer = null;
        budgetRejected = 0; scannedPositions = 0;
        VillageSiteResidents.clear(); ClientVillageAmbience.clear();
    }

    public record SiteSource(long chunkKey, BlockPos position, Direction facing, VillageSiteDefinition definition) {
        public SiteSource { position = position.immutable(); }
        public String identity() { return position.getX() + "," + position.getY() + "," + position.getZ() + "/" + definition.kind(); }
    }
    private static final class ChunkWork {
        final long key;
        final TreeSet<SiteSource> found = new TreeSet<>(Comparator.comparingDouble((SiteSource source) -> distanceSquared(source.position(), rankingViewer))
                .thenComparingInt(source -> source.position().getX()).thenComparingInt(source -> source.position().getY())
                .thenComparingInt(source -> source.position().getZ()));
        ResidentRoute.Point rankingViewer = new ResidentRoute.Point(0, 0, 0);
        int section, local, sectionCount = -1;
        int rejected;
        boolean comparatorInitialized;
        boolean checked;
        ChunkWork(long key) { this.key = key; }
        int scan(LevelChunk chunk, int budget, ResidentRoute.Point viewer) {
            int used = 0;
            if (!comparatorInitialized) { rankingViewer = viewer; comparatorInitialized = true; }
            LevelChunkSection[] sections = chunk.getSections();
            sectionCount = sections.length;
            while (section < sections.length && used < budget) {
                LevelChunkSection data = sections[section];
                if (!checked) {
                    checked = true;
                    if (!data.maybeHas(state -> definitions.containsKey(state.getBlock()))) { advanceSection(); continue; }
                }
                int index = local, x = index & 15, z = index >> 4 & 15, y = index >> 8 & 15;
                var state = data.getBlockState(x, y, z);
                var definition = definitions.get(state.getBlock());
                local++;
                used++;
                if (definition != null) {
                    Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
                    int worldY = chunk.getMinSection() * 16 + section * 16 + y;
                    BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + x, worldY, chunk.getPos().getMinBlockZ() + z);
                    if (distanceSquared(pos, rankingViewer) <= INDEX_RADIUS * INDEX_RADIUS) {
                        found.add(new SiteSource(key, pos, facing, definition));
                        if (found.size() > MAX_SOURCES) { found.pollLast(); rejected++; }
                    }
                }
                if (local == 4096) advanceSection();
            }
            done = section >= sections.length;
            return used;
        }
        boolean done;
        void advanceSection() { section++; local = 0; checked = false; }
    }

}
