package com.bitsson.gensokyou.worldgen.forest;

import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.network.ForestSitesSyncPayload;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.worldgen.GensokyoLayoutDensity;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeDungeonLayout;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** Per-level, server-thread placement owner. Published geometry is immutable for worldgen worker reads. */
public final class ForestSites {
    private static final Map<ServerLevel, ForestSites> LEVELS = new ConcurrentHashMap<>();
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final ServerLevel level;
    private final ForestSiteData data;
    private final InverseRainStructure inverseRain;
    private final InverseRainExpedition expedition;
    private final List<ForestSitePlan.Placement> active;
    private final LinkedHashSet<Long> queue = new LinkedHashSet<>();
    private boolean placing;

    private ForestSites(ServerLevel level) {
        this.level = level;
        data = level.getDataStorage().computeIfAbsent(ForestSiteData.FACTORY, ForestSiteData.NAME);
        var saved = data.sites().stream().map(ForestSitePlan.Placement::site)
                .filter(s -> s.version() == ForestSiteManifest.Version.INVERSE_RAIN).findFirst();
        boolean preview = !data.planned() && !FMLEnvironment.production && Boolean.getBoolean("gensokyou.inverseRain");
        var tree = saved.orElse(null);
        InverseRainStructure verified = null;
        if (preview || tree != null) {
            var resources = level.getServer().getResourceManager();
            try {
                if (preview) try (var reader = resources.openAsReader(InverseRainStructure.LAYOUT)) {
                    tree = ForestSiteManifest.readInverseRain(reader);
                }
                var snapshot = InverseRainStructure.load(resources, level.getStructureManager(), tree);
                if (data.planned() && !data.inverseRainRevision().equals(snapshot.revision()))
                    throw new IllegalStateException("Inverse rain assets differ from the saved plan");
                verified = snapshot;
            } catch (Exception error) {
                LogUtils.getLogger().error("Cannot activate inverse_rain_v2; skipping placement and target", error);
            }
        }
        inverseRain = verified;
        if (!data.planned() && (!preview || verified != null)) plan(tree);
        active = data.sites().stream().filter(this::resourcesValid).toList();
        expedition = active.stream().filter(p -> p.site().version() == ForestSiteManifest.Version.INVERSE_RAIN)
                .findFirst().map(p -> new InverseRainExpedition(level, p, data, inverseRain)).orElse(null);
    }

    static void initialize(ServerLevel level) {
        if (level.dimension().equals(HakureiShrineLandmark.GENSOKYO_DIMENSION)) LEVELS.computeIfAbsent(level, ForestSites::new);
    }
    static ForestSites existing(ServerLevel level) { return LEVELS.get(level); }
    static void forget(ServerLevel level) { LEVELS.remove(level); }
    static void clear() { LEVELS.clear(); }

    /**
     * Verified, saved local-floor origin for alice, marisa, or tree. This is a lookup only:
     * it never initializes a plan, searches terrain, requests chunks, or backfills an old site.
     * A not-yet-visited tree may be returned: its complete footprint was verified during level initialization.
     */
    public static Optional<BlockPos> origin(ServerLevel level, String id) {
        return placement(level, id).map(ForestSitePlan.Placement::origin);
    }

    public static Optional<ForestSitePlan.Placement> placement(ServerLevel level, String id) {
        var sites = LEVELS.get(level);
        if (sites == null || id == null || !ForestSiteManifest.IDS.contains(id)) return Optional.empty();
        return sites.active.stream().filter(p -> p.site().id().equals(id)).findFirst();
    }

    public static Optional<InverseRainAnchors> inverseRainAnchors(ServerLevel level) {
        var sites = LEVELS.get(level);
        if (sites == null || sites.inverseRain == null || placement(level, "tree").isEmpty()) return Optional.empty();
        return Optional.of(sites.inverseRain.anchors());
    }

    public static Optional<InverseRainExpedition> expedition(ServerLevel level) {
        var sites = LEVELS.get(level);
        return sites == null ? Optional.empty() : Optional.ofNullable(sites.expedition);
    }

    public static Map<String, BlockPos> treeQuestAnchors(ServerLevel level) {
        return origin(level, "tree").map(origin -> inverseRainAnchors(level)
                .map(anchors -> anchors.questAnchors(origin)).orElseGet(() -> TreeDungeonLayout.anchors(origin)))
                .orElse(Map.of());
    }

    /** Debug travel is the only eager path. Finish just the destination chunk before testing collision. */
    public static Optional<BlockPos> prepareEntrance(ServerLevel level) {
        var entrance = inverseRainAnchors(level).map(a -> a.feet().get("entrance"));
        if (entrance.isEmpty()) return Optional.empty();
        var pos = origin(level, "tree").orElseThrow().offset(entrance.get());
        var chunk = new ChunkPos(pos);
        level.getChunk(chunk.x, chunk.z);
        return LEVELS.get(level).populate(chunk) ? Optional.of(pos) : Optional.empty();
    }

    /** Shared with natural-feature placement. The v2 margin follows branches and roots. */
    public static boolean reservesColumn(ServerLevel level, int x, int z, int margin) {
        var sites = LEVELS.get(level);
        if (sites == null) return false;
        margin = Math.max(0, margin);
        for (var p : sites.data.sites()) if (p.column(x, z, margin)) {
            if (p.site().version() == ForestSiteManifest.Version.V1 || sites.inverseRain == null
                    || sites.inverseRain.terrain().reserves(x - p.origin().getX(), z - p.origin().getZ(), margin)) return true;
        }
        return false;
    }

    /** Includes functional vanilla/mod blocks and empty interior space, but never unrelated player rituals. */
    public static boolean isProtected(ServerLevel level, BlockPos pos) {
        var sites = LEVELS.get(level);
        if (sites == null) return false;
        for (var p : sites.data.sites()) if (p.contains(pos) && sites.protects(p, pos)) return true;
        return false;
    }

    private boolean protects(ForestSitePlan.Placement p, BlockPos pos) {
        return p.site().version() == ForestSiteManifest.Version.V1 || inverseRain == null
                || inverseRain.terrain().protects(pos.getX() - p.origin().getX(), pos.getY() - p.origin().getY(),
                pos.getZ() - p.origin().getZ());
    }

    public static boolean inverseRainProtected(ServerLevel level, BlockPos pos) {
        var sites = LEVELS.get(level);
        if (sites == null) return false;
        for (var p : sites.data.sites()) if (p.site().version() == ForestSiteManifest.Version.INVERSE_RAIN && p.contains(pos))
            return sites.protects(p, pos);
        return false;
    }

    public static boolean staticPool(ServerLevel level, BlockPos pos) {
        var sites = LEVELS.get(level);
        if (sites == null) return false;
        for (var p : sites.data.sites()) if (p.site().version() == ForestSiteManifest.Version.INVERSE_RAIN && p.contains(pos)) {
            return sites.inverseRain == null || sites.inverseRain.terrain().pool(pos.getX() - p.origin().getX(),
                    pos.getY() - p.origin().getY(), pos.getZ() - p.origin().getZ());
        }
        return false;
    }

    private void plan(ForestSiteManifest.Site tree) {
        try (var reader = level.getServer().getResourceManager().openAsReader(ForestSiteManifest.RESOURCE)) {
            var manifest = ForestSiteManifest.read(reader).stream()
                    .map(site -> tree != null && site.id().equals("tree") ? tree : site).toList();
            // Do not clear terrain or publish telescope targets when any author resource is incomplete.
            for (var site : manifest) if (!resourcesValid(new ForestSitePlan.Placement(site, BlockPos.ZERO))) return;
            var source = level.getChunkSource();
            var layout = GensokyoLayoutDensity.layoutOf(source.randomState().sampler().continentalness());
            var candidates = ForestSitePlan.resolve(level.getSeed(), layout, manifest, this::estimatedGround,
                    level.getMinBuildHeight(), level.getMaxBuildHeight(), p -> terrainValid(p) && freshFootprint(p));
            for (var site : manifest) if (candidates.stream().noneMatch(p -> p.site().id().equals(site.id())))
                LogUtils.getLogger().warn("No supported, in-forest location found for forest site {}", site.id());
            for (var p : candidates) {
                LogUtils.getLogger().info("Forest site {} floor origin {} layout={}", p.site().id(), p.origin(), p.site().version().key);
            }
            data.plan(candidates, inverseRain == null ? "" : inverseRain.revision());
        } catch (Exception error) {
            LogUtils.getLogger().error("Could not resolve forest landmark sites; no forest terrain will be changed", error);
        }
    }

    private int groundHeight(int x, int z) {
        var source = level.getChunkSource();
        return source.getGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, source.randomState()) - 1;
    }

    private int estimatedGround(int x, int z) {
        // Gensokyo's signed terrain field is surfaceY - y, with Y-independent terrain noise.
        // Querying it at zero avoids running the generator's full 384-block column for every candidate/apron voxel.
        double height = level.getChunkSource().randomState().router().finalDensity()
                .compute(new DensityFunction.SinglePointContext(x, 0, z));
        return (int) Math.ceil(height) - 1;
    }

    private boolean terrainValid(ForestSitePlan.Placement p) {
        // Check actual generator heights after the inexpensive analytic search, before publishing any origin.
        for (int ix = 0; ix <= 8; ix++) for (int iz = 0; iz <= 8; iz++) {
            int x = p.minX() + (p.maxX() - p.minX()) * ix / 8;
            int z = p.minZ() + (p.maxZ() - p.minZ()) * iz / 8;
            int ground = groundHeight(x, z);
            if (ground <= com.bitsson.gensokyou.worldgen.GensokyoLayout.SEA_LEVEL + 2
                    || Math.abs(ground - p.origin().getY()) > (p.site().id().equals("tree") ? 20 : 14)) return false;
        }
        return true;
    }

    private boolean freshFootprint(ForestSitePlan.Placement p) {
        // Read stored chunk headers/data through the I/O worker; this does not load or generate chunks.
        // Include the grading apron, so new work cannot damage the edge of a player's existing chunk.
        var reads = new ArrayList<CompletableFuture<Boolean>>();
        for (int x = (p.minX() - ForestSitePlan.APRON) >> 4; x <= (p.maxX() + ForestSitePlan.APRON) >> 4; x++) {
            for (int z = (p.minZ() - ForestSitePlan.APRON) >> 4; z <= (p.maxZ() + ForestSitePlan.APRON) >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) != null) return false;
                reads.add(level.getChunkSource().chunkMap.read(new ChunkPos(x, z)).thenApply(Optional::isEmpty));
            }
        }
        CompletableFuture.allOf(reads.toArray(CompletableFuture[]::new)).join();
        return reads.stream().allMatch(CompletableFuture::join);
    }

    private boolean resourcesValid(ForestSitePlan.Placement p) {
        if (p.site().version() == ForestSiteManifest.Version.INVERSE_RAIN) return inverseRain != null;
        for (var piece : p.site().pieces()) {
            var template = level.getStructureManager().get(piece.template()).orElse(null);
            if (template == null) {
                LogUtils.getLogger().error("Missing forest template {}", piece.template()); return false;
            }
            var size = template.getSize();
            if (size.getX() < 1 || size.getY() < 1 || size.getZ() < 1
                    || !p.site().bounds().contains(piece.x() + size.getX() - 1, piece.y() + size.getY() - 1, piece.z() + size.getZ() - 1)) {
                LogUtils.getLogger().error("Forest template {} exceeds its site bounds", piece.template()); return false;
            }
        }
        return true;
    }

    void enqueue(ChunkPos chunk) {
        if (expedition != null) expedition.loaded(chunk);
        if (!data.placed(chunk.toLong()) && active.stream().anyMatch(p -> p.intersects(chunk, ForestSitePlan.APRON))) queue.add(chunk.toLong());
    }

    void sent(ChunkPos chunk) {
        if (expedition == null) return;
        expedition.changed(chunk);
        // An entrance ticket can expire between Load and FULL, then be replaced by player tracking
        // without a second Load. Sent proves the chunk is ready. Retry only unreceipted v2 chunks.
        if (!data.placed(chunk.toLong()) && active.stream().anyMatch(p -> p.site().version() == ForestSiteManifest.Version.INVERSE_RAIN
                && p.intersects(chunk, ForestSitePlan.APRON))) queue.add(chunk.toLong());
    }

    void tick() {
        // One loaded chunk per tick, never the full tree or adjacent chunks.
        if (!queue.isEmpty()) {
            long key = queue.removeFirst();
            int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
            if (level.getChunkSource().getChunkNow(x, z) != null) populate(new ChunkPos(key));
            else if (level.getChunkSource().hasChunk(x, z)) queue.add(key); // still promoting, yield to other chunks
        }
        if (expedition != null) expedition.tick();
    }

    boolean populate(ChunkPos chunk) {
        if (data.placed(chunk.toLong())) return true;
        if (placing || level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null) return false;
        var sites = active.stream().filter(p -> p.intersects(chunk, ForestSitePlan.APRON)).toList();
        if (sites.isEmpty()) return false;
        // Preflight before any clearing. Failed placements stay unreceipted and retry on the next load.
        if (sites.stream().anyMatch(p -> !resourcesValid(p))) return false;
        placing = true;
        try {
            for (var site : sites) {
                prepare(site, chunk);
                if (!site.intersects(chunk, 0)) continue;
                var clip = new BoundingBox(Math.max(chunk.getMinBlockX(), site.minX()), site.minY(), Math.max(chunk.getMinBlockZ(), site.minZ()),
                        Math.min(chunk.getMaxBlockX(), site.maxX()), site.maxY(), Math.min(chunk.getMaxBlockZ(), site.maxZ()));
                var settings = new StructurePlaceSettings().setBoundingBox(clip).setIgnoreEntities(true).setKnownShape(true)
                        .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
                for (var piece : site.site().pieces()) {
                    var template = site.site().version() == ForestSiteManifest.Version.INVERSE_RAIN
                            ? inverseRain.templates().get(piece.template()) : level.getStructureManager().get(piece.template()).orElseThrow();
                    var pivot = piece.pivot(site.origin());
                    var size = template.getSize();
                    if (pivot.getX() > clip.maxX() || pivot.getX() + size.getX() - 1 < clip.minX()
                            || pivot.getZ() > clip.maxZ() || pivot.getZ() + size.getZ() - 1 < clip.minZ()) continue;
                    if (!template.placeInWorld(level, pivot, pivot, settings,
                            RandomSource.create(level.getSeed() ^ site.origin().asLong() ^ piece.template().hashCode()), FLAGS)) return false;
                }
            }
            data.mark(chunk.toLong());
            if (expedition != null) expedition.loaded(chunk);
            return true;
        } finally { placing = false; }
    }

    private void prepare(ForestSitePlan.Placement p, ChunkPos chunk) {
        var mask = p.site().version() == ForestSiteManifest.Version.INVERSE_RAIN ? inverseRain.terrain() : null;
        for (int x = Math.max(chunk.getMinBlockX(), p.minX() - ForestSitePlan.APRON); x <= Math.min(chunk.getMaxBlockX(), p.maxX() + ForestSitePlan.APRON); x++) {
            for (int z = Math.max(chunk.getMinBlockZ(), p.minZ() - ForestSitePlan.APRON); z <= Math.min(chunk.getMaxBlockZ(), p.maxZ() + ForestSitePlan.APRON); z++) {
                double distance = mask == null
                        ? Math.hypot(Math.max(0, Math.max(p.minX() - x, x - p.maxX())), Math.max(0, Math.max(p.minZ() - z, z - p.maxZ())))
                        : mask.distance(x - p.origin().getX(), z - p.origin().getZ());
                if (distance >= ForestSitePlan.APRON) continue;
                int natural = estimatedGround(x, z);
                double blend = Math.clamp(distance / ForestSitePlan.APRON, 0, 1);
                blend = blend * blend * (3 - 2 * blend);
                int surface = (int) Math.round(p.origin().getY() + (natural - p.origin().getY()) * blend);
                int top = Math.min(level.getMaxBuildHeight() - 1,
                        Math.max(surface + 1, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1));
                for (int y = surface + 1; y <= top; y++) set(x, y, z, Blocks.AIR.defaultBlockState());
                // Terrain is graded, not a raised rectangular stone plinth. Template foundations/air replace it below.
                for (int y = surface; y >= Math.min(natural, surface) - 2; y--)
                    set(x, y, z, (y == surface ? ModBlocks.FOREST_HUMUS : ModBlocks.GENSOKYO_DIRT).get().defaultBlockState());
            }
        }
    }

    private void set(int x, int y, int z, BlockState state) {
        var pos = new BlockPos(x, y, z);
        if (!level.getBlockState(pos).equals(state)) level.setBlock(pos, state, FLAGS);
    }

    void sync(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, ForestSitesSyncPayload.of(active));
        if (expedition != null) expedition.forget(player);
    }
    List<ForestSitePlan.Placement> placements() { return active; }
    ForestSiteData data() { return data; }
}
