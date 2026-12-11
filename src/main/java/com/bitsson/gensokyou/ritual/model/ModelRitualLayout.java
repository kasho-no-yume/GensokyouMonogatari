package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.block.RitualCoreBlock;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;

import java.util.*;

/** Shared immutable authoring output. Geometry, interactions, previews and migration use this layout. */
public final class ModelRitualLayout {
    public record Slot(int id, BlockPos cell, double x, double y, double z) {}
    public record Keyframe(double time, double x, double y, double z) {}
    public record Clip(double period, List<Bone> bones) {
        public Clip { bones = List.copyOf(bones); }
    }
    public record Bone(String name, double x, double y, double z, boolean mesh, Map<String, List<Keyframe>> tracks) {
        public double[] sample(String channel, double seconds) {
            List<Keyframe> frames = tracks.get(channel);
            double fallback = channel.equals("scale") ? 1 : 0;
            if (frames == null || frames.isEmpty()) return new double[]{fallback, fallback, fallback};
            // Smooth authored clips can contain baked 20 Hz tracks. Locate the
            // same bracketing keys without a per-frame linear walk over them.
            int low = 1, high = frames.size() - 1;
            while (low < high) {
                int mid = (low + high) >>> 1;
                if (seconds <= frames.get(mid).time()) high = mid; else low = mid + 1;
            }
            Keyframe b = frames.get(Math.min(low, frames.size() - 1));
            Keyframe a = frames.get(Math.max(0, Math.min(low - 1, frames.size() - 1)));
            double t = b.time() == a.time() ? 0 : Math.clamp((seconds - a.time()) / (b.time() - a.time()), 0, 1);
            return new double[]{a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t, a.z() + (b.z() - a.z()) * t};
        }
    }
    public static final class Cell {
        private final BlockPos offset;
        private final int slot;
        private final JsonArray boxes, collision;
        private final Map<Integer, List<AABB>> offeringHits;
        private final Cell authored;
        private final int turns;
        private VoxelShape shape, collisionShape;
        Cell(BlockPos offset, int slot, JsonArray boxes, JsonArray collision) {
            this(offset, slot, boxes, collision, Map.of());
        }
        Cell(BlockPos offset, int slot, JsonArray boxes, JsonArray collision, Map<Integer, List<AABB>> offeringHits) {
            authored = this; turns = 0;
            this.offset = offset; this.slot = slot; this.boxes = boxes; this.collision = collision;
            this.offeringHits = Map.copyOf(offeringHits);
        }
        private Cell(Cell source, int turns) {
            authored = source; this.turns = turns;
            offset = ModelRitualOrientation.rotate(source.offset, turns); slot = source.slot;
            boxes = source.boxes; collision = source.collision;
            Map<Integer, List<AABB>> hits = new LinkedHashMap<>();
            source.offeringHits.forEach((slot, boxes) -> hits.put(slot, boxes.stream()
                    .map(box -> ModelRitualOrientation.box(box, turns)).toList()));
            offeringHits = Map.copyOf(hits);
        }
        public BlockPos offset() { return offset; }
        public int slot() { return slot; }
        public Map<Integer, List<AABB>> offeringHits() { return offeringHits; }
        /** Only called on interaction. Mixed tray cells have no arbitrary single-slot capability. */
        public int slotAt(double x, double y, double z) {
            if (offeringHits.isEmpty()) return slot;
            int found = -1;
            for (var entry : offeringHits.entrySet()) for (var box : entry.getValue()) {
                if (x >= box.minX - 1e-6 && x <= box.maxX + 1e-6
                        && y >= box.minY - 1e-6 && y <= box.maxY + 1e-6
                        && z >= box.minZ - 1e-6 && z <= box.maxZ + 1e-6) {
                    if (found >= 0 && found != entry.getKey()) return -1;
                    found = entry.getKey();
                }
            }
            return found;
        }
        public VoxelShape shape() {
            if (shape != null) return shape;
            return shape = turns == 0 ? buildShape(boxes) : rotateShape(authored.shape());
        }
        public VoxelShape collisionShape() {
            if (collisionShape == null) collisionShape = collision == boxes ? shape()
                    : turns == 0 ? buildShape(collision) : rotateShape(authored.collisionShape());
            return collisionShape;
        }
        private VoxelShape rotateShape(VoxelShape source) {
            return Shapes.or(Shapes.empty(), source.toAabbs().stream()
                    .map(box -> Shapes.create(ModelRitualOrientation.box(box, turns))).toArray(VoxelShape[]::new));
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

    private final ResourceLocation id, pattern;
    private final int version, level;
    private final Map<BlockPos, Cell> cells;
    private final List<Slot> slots;
    private final Map<Integer, Slot> slotsById;
    private final List<Integer> slotOrder;
    private final Map<String, Clip> clips;
    private final ResourceLocation atlas, anchorBlock, partBlock, trayBlock, pedestalBlock;
    private final Set<BlockPos> clearance;
    private final String fingerprint;
    private final AABB bounds;
    private final int minCellX, maxCellX, minCellZ, maxCellZ;
    private final ModelRitualLayout authored;
    private final Direction facing;
    private final ModelRitualLayout[] orientations;

    ModelRitualLayout(ModelRitualLayoutLoader.Decoded data) {
        authored = this; facing = Direction.NORTH; orientations = new ModelRitualLayout[4]; orientations[0] = this;
        id = data.id(); pattern = data.pattern(); version = data.version(); level = data.level();
        atlas = data.atlas(); anchorBlock = data.anchor(); partBlock = data.part(); trayBlock = data.tray(); pedestalBlock = data.pedestal();
        cells = data.cells(); clearance = data.clearance(); slots = data.slots(); slotOrder = data.slotOrder();
        clips = data.clips(); fingerprint = data.fingerprint(); bounds = data.bounds();
        Map<Integer, Slot> index = new HashMap<>(); slots.forEach(slot -> index.put(slot.id(), slot)); slotsById = Map.copyOf(index);
        Set<BlockPos> extent = new HashSet<>(cells.keySet()); extent.addAll(clearance);
        minCellX = extent.stream().mapToInt(BlockPos::getX).min().orElse(0);
        maxCellX = extent.stream().mapToInt(BlockPos::getX).max().orElse(0);
        minCellZ = extent.stream().mapToInt(BlockPos::getZ).min().orElse(0);
        maxCellZ = extent.stream().mapToInt(BlockPos::getZ).max().orElse(0);
    }
    private ModelRitualLayout(ModelRitualLayout source, Direction facing) {
        authored = source; this.facing = facing; orientations = source.orientations;
        id = source.id; pattern = source.pattern; version = source.version; level = source.level;
        atlas = source.atlas; anchorBlock = source.anchorBlock; partBlock = source.partBlock;
        trayBlock = source.trayBlock; pedestalBlock = source.pedestalBlock;
        fingerprint = source.fingerprint; clips = source.clips; slotOrder = source.slotOrder;
        int turns = ModelRitualOrientation.turns(facing);
        Map<BlockPos, Cell> rotated = new LinkedHashMap<>();
        for (var cell : source.cells.values()) {
            var offset = ModelRitualOrientation.rotate(cell.offset(), turns);
            rotated.put(offset, new Cell(cell, turns));
        }
        cells = Collections.unmodifiableMap(rotated);
        clearance = source.clearance.stream().map(p -> ModelRitualOrientation.rotate(p, turns))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        slots = source.slots.stream().map(slot -> {
            var position = ModelRitualOrientation.vector(new net.minecraft.world.phys.Vec3(slot.x(), slot.y(), slot.z()), turns);
            return new Slot(slot.id(), ModelRitualOrientation.rotate(slot.cell(), turns), position.x, position.y, position.z);
        }).toList();
        Map<Integer, Slot> index = new HashMap<>(); slots.forEach(slot -> index.put(slot.id(), slot)); slotsById = Map.copyOf(index);
        bounds = ModelRitualOrientation.box(source.bounds, turns);
        Set<BlockPos> extent = new HashSet<>(cells.keySet()); extent.addAll(clearance);
        minCellX = extent.stream().mapToInt(BlockPos::getX).min().orElse(0);
        maxCellX = extent.stream().mapToInt(BlockPos::getX).max().orElse(0);
        minCellZ = extent.stream().mapToInt(BlockPos::getZ).min().orElse(0);
        maxCellZ = extent.stream().mapToInt(BlockPos::getZ).max().orElse(0);
    }
    public ModelRitualLayout authored() { return authored; }
    public Direction facing() { return facing; }
    public ModelRitualLayout facing(Direction direction) {
        int index = ModelRitualOrientation.turns(direction);
        synchronized (orientations) {
            if (orientations[index] == null) orientations[index] = new ModelRitualLayout(authored, direction);
            return orientations[index];
        }
    }
    public static Collection<ModelRitualLayout> all() { return ModelRituals.registry().all(); }
    /** Temporary source-compatible content helpers; no second map or lookup implementation. */
    public static ModelRitualLayout chinkon(int level) { return ModelRituals.current("gensokyou:chinkon_monument", level); }
    public static ModelRitualLayout kagutsuchi(int level) { return ModelRituals.current("gensokyou:kagutsuchi_hearth", level); }
    public static ModelRitualLayout byId(String id) { return ModelRituals.registry().byId(id); }
    /** Old ownership tags without an id belong exclusively to the published Chinkon layouts. */
    public static ModelRitualLayout persisted(String id, int tier, int version) {
        return ModelRituals.registry().persisted(id, tier, version);
    }
    public static ModelRitualLayout forMatch(RitualMatch match) {
        return ModelRituals.registry().forMatch(match);
    }
    public static Optional<ModelRitualLayout> forPattern(ResourceLocation pattern, int level) {
        return all().stream().filter(layout -> layout.pattern().equals(pattern) && layout.level() == level).findFirst();
    }
    public static ModelRitualLayout at(BlockState state) {
        return ModelRituals.registry().at(state);
    }
    public ResourceLocation id() { return id; }
    public ResourceLocation pattern() { return pattern; }
    public int level() { return level; }
    public int version() { return version; }
    public double period() { return clip("idle").period(); }
    public String fingerprint() { return fingerprint; }
    public Map<BlockPos, Cell> cells() { return cells; }
    public Set<BlockPos> clearance() { return clearance; }
    /** Horizontal occupancy including placement clearance, used by migration preflight. */
    public int radiusXZ() {
        return Math.max(Math.max(Math.abs(minCellX), Math.abs(maxCellX)),
                Math.max(Math.abs(minCellZ), Math.abs(maxCellZ)));
    }
    public List<Slot> slots() { return slots; }
    public Slot slot(int id) { return Objects.requireNonNull(slotsById.get(id), "Unknown authored slot " + id); }
    public List<Integer> slotOrder() { return slotOrder; }
    public int logicalSlot(int authoredId) { return slotOrder.indexOf(authoredId); }
    public Slot logicalSlotAt(int index) { return slot(slotOrder.get(index)); }
    public List<BlockPos> pedestalPositions(BlockPos anchor) {
        return slotOrder.stream().map(id -> anchor.offset(slot(id).cell())).toList();
    }
    public Set<String> clipNames() { return clips.keySet(); }
    public Clip clip(String name) {
        var clip = clips.get(name);
        if (clip == null && name.equals("burning")) clip = clips.get("idle");
        if (clip == null) throw new IllegalArgumentException("Unknown clip " + name + " in " + id);
        return clip;
    }
    public List<Bone> bones() { return clip("idle").bones(); }
    public List<Bone> bones(boolean burning) { return clip(burning ? "burning" : "idle").bones(); }
    public double period(boolean burning) { return clip(burning ? "burning" : "idle").period(); }
    public ResourceLocation atlas() { return atlas; }
    ResourceLocation anchorBlockId() { return anchorBlock; }
    ResourceLocation partBlockId() { return partBlock; }
    ResourceLocation trayBlockId() { return trayBlock; }
    ResourceLocation pedestalBlockId() { return pedestalBlock; }
    public net.minecraft.world.item.Item coreItem() { return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(Objects.requireNonNull(ModelRituals.registry().item(id), "Unregistered layout " + id)); }
    public net.minecraft.world.item.ItemStack coreStack() {
        var stack = new net.minecraft.world.item.ItemStack(coreItem());
        stack.set(com.bitsson.gensokyou.registry.ModDataComponents.MODEL_RITUAL_LAYOUT.get(), id);
        return stack;
    }
    public BlockState anchorState() { return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(anchorBlock).defaultBlockState()
            .setValue(RitualCoreBlock.TIER, level).setValue(ModelRitualOrientation.FACING, facing); }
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
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(cell.slot() < 0 && cell.offeringHits().isEmpty() ? partBlock : trayBlock).defaultBlockState()));
        for (Slot s : slots) result.put(anchor.offset(s.cell()), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(pedestalBlock).defaultBlockState().setValue(com.bitsson.gensokyou.block.RitualPedestalBlock.TIER, level));
        result.replaceAll((pos, state) -> state.hasProperty(ModelRitualOrientation.FACING)
                ? state.setValue(ModelRitualOrientation.FACING, facing) : state);
        result.put(anchor, anchorState());
        return result;
    }
    public CompoundTag structure() {
        CompoundTag tag = new CompoundTag(); tag.putString("Pattern", pattern.toString()); tag.putInt("Level", level);
        tag.putString("Representation", "model"); tag.putString("Layout", id.toString()); tag.putInt("LayoutVersion", version);
        tag.putString("Fingerprint", fingerprint);
        if (facing != Direction.NORTH) tag.putString("Facing", facing.getName());
        return tag;
    }
    public static ModelRitualLayout fromStructure(CompoundTag tag) {
        var layout = byId(tag.getString("Layout"));
        if (tag.contains("Facing")) {
            var direction = Direction.byName(tag.getString("Facing"));
            if (direction == null || direction.getAxis().isVertical()) throw new IllegalArgumentException("template_changed");
            if (layout != null) layout = layout.facing(direction);
        }
        if (layout == null || !layout.structure().equals(tag)) throw new IllegalArgumentException("template_changed");
        return layout;
    }
}
