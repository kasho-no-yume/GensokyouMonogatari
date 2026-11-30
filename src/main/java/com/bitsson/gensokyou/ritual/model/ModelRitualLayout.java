package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.block.RitualCoreBlock;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.behavior.WujinzangRecovery;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Shared immutable authoring output. Geometry, interactions, previews and migration use this layout. */
public final class ModelRitualLayout {
    public record Slot(int id, BlockPos cell, double x, double y, double z) {}
    public record Keyframe(double time, double x, double y, double z) {}
    public record Bone(String name, double x, double y, double z, boolean mesh, Map<String, List<Keyframe>> tracks) {
        public double[] sample(String channel, double seconds) {
            List<Keyframe> frames = tracks.get(channel);
            double fallback = channel.equals("scale") ? 1 : 0;
            if (frames == null || frames.isEmpty()) return new double[]{fallback, fallback, fallback};
            Keyframe a = frames.getFirst(), b = frames.getLast();
            for (int i = 1; i < frames.size(); i++) {
                if (seconds <= frames.get(i).time()) { a = frames.get(i - 1); b = frames.get(i); break; }
            }
            double t = b.time() == a.time() ? 0 : Math.clamp((seconds - a.time()) / (b.time() - a.time()), 0, 1);
            return new double[]{a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t, a.z() + (b.z() - a.z()) * t};
        }
    }
    public static final class Cell {
        private final BlockPos offset;
        private final int slot;
        private final JsonArray boxes, collision;
        private VoxelShape shape, collisionShape;
        private Cell(JsonObject data) {
            offset = pos(data.getAsJsonArray("offset")); slot = data.get("slot").getAsInt(); boxes = data.getAsJsonArray("boxes");
            collision = data.has("collision") ? data.getAsJsonArray("collision") : boxes;
        }
        public BlockPos offset() { return offset; }
        public int slot() { return slot; }
        public VoxelShape shape() {
            if (shape != null) return shape;
            return shape = buildShape(boxes);
        }
        public VoxelShape collisionShape() {
            if (collisionShape == null) collisionShape = collision == boxes ? shape() : buildShape(collision);
            return collisionShape;
        }
        private static VoxelShape buildShape(JsonArray boxes) {
            var grid = new BitSetDiscreteVoxelShape(8, 8, 8);
            for (JsonElement element : boxes) {
                JsonArray v = element.getAsJsonArray();
                for (int x = v.get(0).getAsInt() / 8; x < (v.get(3).getAsInt() + 7) / 8; x++)
                    for (int y = v.get(1).getAsInt() / 8; y < (v.get(4).getAsInt() + 7) / 8; y++)
                        for (int z = v.get(2).getAsInt() / 8; z < (v.get(5).getAsInt() + 7) / 8; z++) grid.fill(x, y, z);
            }
            List<VoxelShape> parts = new ArrayList<>();
            grid.forAllBoxes((x, y, z, X, Y, Z) -> parts.add(Shapes.box(x / 8d, y / 8d, z / 8d, X / 8d, Y / 8d, Z / 8d)), true);
            return Shapes.or(Shapes.empty(), parts.toArray(VoxelShape[]::new));
        }
    }

    private static final Map<Integer, ModelRitualLayout> CHINKON = new LinkedHashMap<>();
    private static final Map<Integer, ModelRitualLayout> KAGUTSUCHI = new LinkedHashMap<>();
    private static final Map<String, ModelRitualLayout> BY_ID = new LinkedHashMap<>();
    private static final List<ModelRitualLayout> ALL;
    static {
        for (int tier = 1; tier <= 5; tier++) {
            String name = tier == 1 ? "chinkon_monument" : "chinkon_monument_t" + tier;
            CHINKON.put(tier, read(name));
        }
        for (int tier = 0; tier <= 3; tier++) KAGUTSUCHI.put(tier, read("kagutsuchi_hearth" + (tier == 0 ? "" : "_t" + tier)));
        CHINKON.values().forEach(layout -> BY_ID.put(layout.id.toString(), layout));
        KAGUTSUCHI.values().forEach(layout -> BY_ID.put(layout.id.toString(), layout));
        ALL = List.copyOf(BY_ID.values());
    }
    private final ResourceLocation id, pattern;
    private final int version, level;
    private final double period;
    private final Map<BlockPos, Cell> cells;
    private final List<Slot> slots;
    private final List<Integer> slotOrder;
    private final List<Bone> bones;
    private final List<Bone> burningBones;
    private final double burningPeriod;
    private final ResourceLocation atlas, anchorBlock, partBlock, trayBlock, pedestalBlock;
    private final Set<BlockPos> clearance;
    private final String fingerprint;
    private final AABB bounds;
    private final int minCellX, maxCellX, minCellZ, maxCellZ;

    private ModelRitualLayout(JsonObject data) {
        id = ResourceLocation.parse(data.get("id").getAsString()); pattern = ResourceLocation.parse(data.get("pattern").getAsString());
        version = data.get("version").getAsInt(); level = data.get("level").getAsInt(); period = data.get("period").getAsDouble();
        atlas = ResourceLocation.parse(data.has("atlas") ? data.get("atlas").getAsString() : "gensokyou:block/chinkon_hanshou_atlas");
        anchorBlock = ResourceLocation.parse(data.has("anchor") ? data.get("anchor").getAsString() : "gensokyou:chinkon_monument");
        String family = data.has("blockFamily") ? data.get("blockFamily").getAsString() : "gensokyou:chinkon_monument";
        partBlock = ResourceLocation.parse(family + "_part"); trayBlock = ResourceLocation.parse(family + "_tray"); pedestalBlock = ResourceLocation.parse(family + "_pedestal");
        Map<BlockPos, Cell> map = new LinkedHashMap<>();
        for (JsonElement element : data.getAsJsonArray("cells")) {
            Cell cell = new Cell(element.getAsJsonObject());
            if (map.put(cell.offset(), cell) != null) throw new IllegalArgumentException("Duplicate model cell");
        }
        cells = Collections.unmodifiableMap(map);
        Set<BlockPos> empty = new LinkedHashSet<>();
        if (data.has("clearance")) for (JsonElement value : data.getAsJsonArray("clearance")) empty.add(pos(value.getAsJsonArray()));
        empty.removeAll(cells.keySet()); clearance = Collections.unmodifiableSet(empty);
        Set<BlockPos> extent = new HashSet<>(cells.keySet()); extent.addAll(clearance);
        minCellX = extent.stream().mapToInt(BlockPos::getX).min().orElse(0);
        maxCellX = extent.stream().mapToInt(BlockPos::getX).max().orElse(0);
        minCellZ = extent.stream().mapToInt(BlockPos::getZ).min().orElse(0);
        maxCellZ = extent.stream().mapToInt(BlockPos::getZ).max().orElse(0);
        List<Slot> positions = new ArrayList<>();
        for (JsonElement element : data.getAsJsonArray("slots")) {
            var s = element.getAsJsonObject(); var p = s.getAsJsonArray("position");
            positions.add(new Slot(s.get("id").getAsInt(), pos(s.getAsJsonArray("cell")), p.get(0).getAsDouble(), p.get(1).getAsDouble(), p.get(2).getAsDouble()));
        }
        slots = List.copyOf(positions);
        slotOrder = data.getAsJsonArray("slotOrder").asList().stream().map(JsonElement::getAsInt).toList();
        if (slots.size() != 4 || new HashSet<>(slotOrder).size() != 4) throw new IllegalArgumentException("Invalid slot map");
        bones = readBones(data.getAsJsonArray("bones"));
        JsonObject burning = data.has("animations") ? data.getAsJsonObject("animations").getAsJsonObject("burning") : null;
        burningBones = burning == null ? bones : readBones(burning.getAsJsonArray("bones"));
        burningPeriod = burning == null ? period : burning.get("period").getAsDouble();
        CompoundTag canonical = new CompoundTag(); canonical.putString("Layout", data.toString());
        fingerprint = WujinzangRecovery.fingerprint(canonical);
        if (data.has("bounds")) {
            var v = data.getAsJsonArray("bounds");
            bounds = new AABB(v.get(0).getAsDouble(), v.get(1).getAsDouble(), v.get(2).getAsDouble(),
                    v.get(3).getAsDouble(), v.get(4).getAsDouble(), v.get(5).getAsDouble());
        } else {
            // Keep the published Chinkon layout and fingerprint unchanged.
            double[] radii = {0, 1.6, 2.9, 4.4, 5.8, 7.6}; double[] heights = {0, 4.7, 7.7, 12.7, 18.8, 29.0};
            bounds = new AABB(Math.min(minCellX, .5 - radii[level]), Math.min(0, cells.keySet().stream().mapToInt(BlockPos::getY).min().orElse(0)), Math.min(minCellZ, .5 - radii[level]),
                    Math.max(maxCellX + 1, .5 + radii[level]), Math.max(heights[level], cells.keySet().stream().mapToInt(BlockPos::getY).max().orElse(0) + 1), Math.max(maxCellZ + 1, .5 + radii[level]));
        }
    }
    private static List<Bone> readBones(JsonArray values) {
        List<Bone> meshes = new ArrayList<>();
        for (JsonElement element : values) {
            var b = element.getAsJsonObject(); var p = b.getAsJsonArray("pivot");
            Map<String, List<Keyframe>> tracks = new HashMap<>();
            b.getAsJsonObject("tracks").entrySet().forEach(entry -> tracks.put(entry.getKey(), entry.getValue().getAsJsonArray().asList().stream().map(frame -> {
                var v = frame.getAsJsonArray(); return new Keyframe(v.get(0).getAsDouble(), v.get(1).getAsDouble(), v.get(2).getAsDouble(), v.get(3).getAsDouble());
            }).sorted(Comparator.comparingDouble(Keyframe::time)).toList()));
            meshes.add(new Bone(b.get("name").getAsString(), p.get(0).getAsDouble(), p.get(1).getAsDouble(), p.get(2).getAsDouble(), b.get("mesh").getAsBoolean(), Map.copyOf(tracks)));
        }
        return List.copyOf(meshes);
    }
    private static ModelRitualLayout read(String name) {
        try (var reader = new InputStreamReader(Objects.requireNonNull(ModelRitualLayout.class.getResourceAsStream("/data/gensokyou/model_rituals/" + name + ".json")), StandardCharsets.UTF_8)) {
            return new ModelRitualLayout(JsonParser.parseReader(reader).getAsJsonObject());
        } catch (java.io.IOException e) { throw new IllegalStateException("Cannot load model layout " + name, e); }
    }
    private static BlockPos pos(JsonArray v) { return new BlockPos(v.get(0).getAsInt(), v.get(1).getAsInt(), v.get(2).getAsInt()); }
    public static Collection<ModelRitualLayout> all() { return ALL; }
    public static ModelRitualLayout chinkon(int level) { return Objects.requireNonNull(CHINKON.get(level), "Unsupported model level"); }
    public static ModelRitualLayout kagutsuchi(int level) { return Objects.requireNonNull(KAGUTSUCHI.get(level), "Unsupported model level"); }
    public static ModelRitualLayout byId(String id) { return BY_ID.get(id); }
    /** Old ownership tags without an id belong exclusively to the published Chinkon layouts. */
    public static ModelRitualLayout persisted(String id, int tier, int version) {
        var layout = id.isEmpty() ? CHINKON.get(tier) : byId(id);
        return layout != null && layout.version == version && layout.level == tier ? layout : null;
    }
    public static ModelRitualLayout forMatch(RitualMatch match) {
        if (!match.isModel()) throw new IllegalArgumentException("template_changed");
        return all().stream().filter(l -> l.pattern.equals(match.patternId()) && l.level == match.level() && l.version == match.layoutVersion()).findFirst().orElseThrow(() -> new IllegalArgumentException("template_changed"));
    }
    public static ModelRitualLayout at(BlockState state) {
        if (state.is(ModBlocks.CHINKON_MONUMENT.get())) return chinkon(Math.max(1, state.getValue(RitualCoreBlock.TIER)));
        if (state.is(ModBlocks.KAGUTSUCHI_HEARTH.get())) return KAGUTSUCHI.get(state.getValue(RitualCoreBlock.TIER));
        return null;
    }
    public ResourceLocation id() { return id; }
    public ResourceLocation pattern() { return pattern; }
    public int level() { return level; }
    public int version() { return version; }
    public double period() { return period; }
    public String fingerprint() { return fingerprint; }
    public Map<BlockPos, Cell> cells() { return cells; }
    public List<Slot> slots() { return slots; }
    public Slot slot(int id) { return slots.stream().filter(s -> s.id() == id).findFirst().orElseThrow(); }
    public List<Integer> slotOrder() { return slotOrder; }
    public List<Bone> bones() { return bones; }
    public List<Bone> bones(boolean burning) { return burning ? burningBones : bones; }
    public double period(boolean burning) { return burning ? burningPeriod : period; }
    public ResourceLocation atlas() { return atlas; }
    public net.minecraft.world.item.Item coreItem() { return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id); }
    public BlockState anchorState() { return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(anchorBlock).defaultBlockState().setValue(RitualCoreBlock.TIER, level); }
    public AABB bounds() { return bounds; }
    public boolean chunksLoaded(net.minecraft.world.level.Level world, BlockPos anchor) {
        int minX = (anchor.getX() + minCellX) >> 4;
        int maxX = (anchor.getX() + maxCellX) >> 4;
        int minZ = (anchor.getZ() + minCellZ) >> 4;
        int maxZ = (anchor.getZ() + maxCellZ) >> 4;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++)
            if (!world.hasChunkAt(new BlockPos(x * 16, anchor.getY(), z * 16))) return false;
        return true;
    }
    public Map<BlockPos, BlockState> targets(BlockPos anchor) {
        Map<BlockPos, BlockState> result = new LinkedHashMap<>();
        clearance.forEach(offset -> result.put(anchor.offset(offset), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
        cells.values().forEach(cell -> result.put(anchor.offset(cell.offset()),
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(cell.slot() < 0 ? partBlock : trayBlock).defaultBlockState()));
        for (Slot s : slots) result.put(anchor.offset(s.cell()), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(pedestalBlock).defaultBlockState().setValue(com.bitsson.gensokyou.block.RitualPedestalBlock.TIER, level));
        result.put(anchor, anchorState());
        return result;
    }
    public CompoundTag structure() {
        CompoundTag tag = new CompoundTag(); tag.putString("Pattern", pattern.toString()); tag.putInt("Level", level);
        tag.putString("Representation", "model"); tag.putString("Layout", id.toString()); tag.putInt("LayoutVersion", version);
        tag.putString("Fingerprint", fingerprint); return tag;
    }
    public static ModelRitualLayout fromStructure(CompoundTag tag) {
        return all().stream().filter(l -> l.structure().equals(tag)).findFirst().orElseThrow(() -> new IllegalArgumentException("template_changed"));
    }
}
