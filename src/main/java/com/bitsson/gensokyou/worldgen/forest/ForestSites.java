package com.bitsson.gensokyou.worldgen.forest;

import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.network.ForestSitesSyncPayload;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.worldgen.GensokyoLayoutDensity;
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
    private final List<ForestSitePlan.Placement> active;
    private final LinkedHashSet<Long> queue = new LinkedHashSet<>();
    private boolean placing;

    private ForestSites(ServerLevel level) {
        this.level = level;
        data = level.getDataStorage().computeIfAbsent(ForestSiteData.FACTORY, ForestSiteData.NAME);
        if (!data.planned()) plan();
        active = data.sites().stream().filter(this::resourcesValid).toList();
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
        var sites = LEVELS.get(level);
        if (sites == null || id == null || !ForestSiteManifest.IDS.contains(id)) return Optional.empty();
        return sites.active.stream().filter(p -> p.site().id().equals(id)).map(ForestSitePlan.Placement::origin).findFirst();
    }

    /** Shared with natural-feature placement. Margin is measured outside the full author-owned bounds. */
    public static boolean reservesColumn(ServerLevel level, int x, int z, int margin) {
        var sites = LEVELS.get(level);
        return sites != null && sites.data.sites().stream().anyMatch(p -> p.column(x, z, Math.max(0, margin)));
    }

    /** Includes functional vanilla/mod blocks and empty interior space, but never unrelated player rituals. */
    public static boolean isProtected(ServerLevel level, BlockPos pos) {
        var sites = LEVELS.get(level);
        return sites != null && sites.data.sites().stream().anyMatch(p -> p.contains(pos));
    }

    private void plan() {
        try (var reader = level.getServer().getResourceManager().openAsReader(ForestSiteManifest.RESOURCE)) {
            var manifest = ForestSiteManifest.read(reader);
            // Do not clear terrain or publish telescope targets when any author resource is incomplete.
            for (var site : manifest) if (!resourcesValid(new ForestSitePlan.Placement(site, BlockPos.ZERO))) return;
            var source = level.getChunkSource();
            var layout = GensokyoLayoutDensity.layoutOf(source.randomState().sampler().continentalness());
            var candidates = ForestSitePlan.resolve(level.getSeed(), layout, manifest, this::estimatedGround,
                    level.getMinBuildHeight(), level.getMaxBuildHeight(), p -> terrainValid(p) && freshFootprint(p));
            for (var site : manifest) if (candidates.stream().noneMatch(p -> p.site().id().equals(site.id())))
                LogUtils.getLogger().warn("No supported, in-forest location found for forest site {}", site.id());
            for (var p : candidates) {
                LogUtils.getLogger().info("Forest site {} floor origin {}", p.site().id(), p.origin());
            }
            data.plan(candidates);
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
        if (!data.placed(chunk.toLong()) && active.stream().anyMatch(p -> p.intersects(chunk, ForestSitePlan.APRON))) queue.add(chunk.toLong());
    }

    void tick() {
        // One loaded chunk per tick, never the full tree or adjacent chunks.
        if (queue.isEmpty()) return;
        var iterator = queue.iterator(); long key = iterator.next(); iterator.remove();
        if (level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key)) != null)
            populate(new ChunkPos(key));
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
                    var template = level.getStructureManager().get(piece.template()).orElseThrow();
                    var pivot = piece.pivot(site.origin());
                    var size = template.getSize();
                    if (pivot.getX() > clip.maxX() || pivot.getX() + size.getX() - 1 < clip.minX()
                            || pivot.getZ() > clip.maxZ() || pivot.getZ() + size.getZ() - 1 < clip.minZ()) continue;
                    if (!template.placeInWorld(level, pivot, pivot, settings,
                            RandomSource.create(level.getSeed() ^ site.origin().asLong() ^ piece.template().hashCode()), FLAGS)) return false;
                }
            }
            data.mark(chunk.toLong());
            return true;
        } finally { placing = false; }
    }

    private void prepare(ForestSitePlan.Placement p, ChunkPos chunk) {
        for (int x = Math.max(chunk.getMinBlockX(), p.minX() - ForestSitePlan.APRON); x <= Math.min(chunk.getMaxBlockX(), p.maxX() + ForestSitePlan.APRON); x++) {
            for (int z = Math.max(chunk.getMinBlockZ(), p.minZ() - ForestSitePlan.APRON); z <= Math.min(chunk.getMaxBlockZ(), p.maxZ() + ForestSitePlan.APRON); z++) {
                double distance = Math.hypot(Math.max(0, Math.max(p.minX() - x, x - p.maxX())), Math.max(0, Math.max(p.minZ() - z, z - p.maxZ())));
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

    void sync(ServerPlayer player) { PacketDistributor.sendToPlayer(player, ForestSitesSyncPayload.of(active)); }
    List<ForestSitePlan.Placement> placements() { return active; }
    ForestSiteData data() { return data; }
}
