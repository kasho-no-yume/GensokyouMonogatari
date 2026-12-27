package com.bitsson.gensokyou.worldgen.forest;

import com.bitsson.gensokyou.registry.MechanismBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

import static com.bitsson.gensokyou.worldgen.forest.ForestSiteManifest.INVERSE_RAIN_BOUNDS;

/** A single preflight snapshot, shared by all chunk placements for the lifetime of the level. */
record InverseRainStructure(InverseRainAnchors anchors, Map<ResourceLocation, StructureTemplate> templates,
                            InverseRainTerrain terrain, String revision, InverseRainStation station, InverseRainSurvey survey) {
    static final ResourceLocation LAYOUT = ResourceLocation.parse("gensokyou:forest_landmarks/inverse_rain_v2/layout.json");
    static final ResourceLocation ANCHORS = ResourceLocation.parse("gensokyou:forest_landmarks/inverse_rain_v2/anchors.json");

    static InverseRainStructure load(ResourceProvider resources, StructureTemplateManager manager,
                                      ForestSiteManifest.Site site) throws IOException {
        MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
        var json = new String(read(resources, ANCHORS), StandardCharsets.UTF_8).replace("\r\n", "\n");
        digest.update(json.getBytes(StandardCharsets.UTF_8));
        var anchors = InverseRainAnchors.read(new StringReader(json));
        var templates = new HashMap<ResourceLocation, StructureTemplate>();
        var terrain = new InverseRainTerrain();
        var b = INVERSE_RAIN_BOUNDS;
        var cells = new BlockState[b.sizeX() * b.sizeZ() * b.sizeY()];
        int total = 0;
        for (var piece : site.pieces()) {
            var path = piece.template().withPrefix("structure/").withSuffix(".nbt");
            byte[] bytes = read(resources, path);
            digest.update(bytes);
            var tag = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.create(32L << 20));
            var size = tag.getList("size", Tag.TAG_INT);
            int sx = size.getInt(0), sy = size.getInt(1), sz = size.getInt(2);
            if (size.size() != 3 || sx < 1 || sx > 32 || sy < 1 || sy > 32 || sz < 1 || sz > 32
                    || !b.contains(piece.x() + sx - 1, piece.y() + sy - 1, piece.z() + sz - 1)
                    || tag.contains("palettes") || !tag.getList("entities", Tag.TAG_COMPOUND).isEmpty())
                throw new IOException("Invalid inverse rain piece " + path);
            var palette = tag.getList("palette", Tag.TAG_COMPOUND);
            var states = new BlockState[palette.size()];
            for (int i = 0; i < states.length; i++) {
                var entry = palette.getCompound(i);
                var id = ResourceLocation.parse(entry.getString("Name"));
                var state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry);
                if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(id) || state.hasBlockEntity()
                        || id.getPath().equals("forest_water_dial") || state.is(Blocks.STRUCTURE_VOID)
                        || state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT))
                    throw new IOException("Invalid inverse rain block " + id);
                states[i] = state;
            }
            var blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
            if (blocks.isEmpty()) throw new IOException("Empty inverse rain piece " + path);
            for (int i = 0; i < blocks.size(); i++) {
                var block = blocks.getCompound(i);
                var pos = block.getList("pos", Tag.TAG_INT);
                int u = pos.getInt(0), v = pos.getInt(1), w = pos.getInt(2);
                if (pos.size() != 3 || u < 0 || u >= sx || v < 0 || v >= sy || w < 0 || w >= sz || block.contains("nbt"))
                    throw new IOException("Invalid inverse rain voxel in " + path);
                int x = piece.x() + u, y = piece.y() + v, z = piece.z() + w;
                int index = index(x, y, z);
                if (cells[index] != null) throw new IOException("Overlapping inverse rain pieces at " + new BlockPos(x, y, z));
                int stateId = block.getInt("state");
                if (!block.contains("state", Tag.TAG_INT) || stateId < 0 || stateId >= states.length)
                    throw new IOException("Invalid inverse rain palette index in " + path);
                var state = states[stateId];
                cells[index] = state;
                terrain.include(x, y, z, state);
            }
            total += blocks.size();
            templates.put(piece.template(), manager.readStructure(tag));
        }
        if (total != 169_308) throw new IOException("Incomplete inverse rain tree: " + total + " cells");
        for (var p : anchors.feet().values()) {
            var floor = at(cells, p.below());
            if (floor.isAir() || !floor.getFluidState().isEmpty() || !at(cells, p).isAir() || !at(cells, p.above()).isAir())
                throw new IOException("Blocked inverse rain landing " + p);
        }
        var station = InverseRainStation.from(anchors);
        for (var entry : anchors.interact().entrySet()) {
            var expected = switch (entry.getKey()) {
                case "gate_0", "gate_1", "gate_2" -> MechanismBlocks.WHEEL.get();
                case "flower" -> MechanismBlocks.FLOWER.get();
                case "bridge_calibration", "telescope", "archive" -> station.control(BlockPos.ZERO, entry.getValue()).block();
                default -> throw new IOException("Unknown interaction " + entry.getKey());
            };
            if (!at(cells, entry.getValue()).is(expected))
                throw new IOException("Missing interaction " + entry.getKey());
        }
        var gates = anchors.gates();
        for (int i = 0; i < 3; i++) for (int h = 0; h < 3; h++) {
            var indicator = h == InverseRainProgress.Water.INITIAL.level(i) ? MechanismBlocks.FLOAT.get() : MechanismBlocks.TRACK.get();
            var mark = h == InverseRainProgress.Water.TARGET.level(i) ? MechanismBlocks.MARK.get() : MechanismBlocks.TRACK.get();
            if (!at(cells, gates.slot(i, h)).is(indicator) || !at(cells, gates.mark(i, h)).is(mark))
                throw new IOException("Incorrect inverse rain gauge " + i + " at height " + h);
        }
        InverseRainWell.verify(anchors);
        if (!at(cells, InverseRainWell.RETURN.below()).is(MechanismBlocks.RETURN.get()))
            throw new IOException("Missing rainwell return tile");
        for (var p : InverseRainSteps.CELLS.keySet()) {
            if (!at(cells, p).isAir() || !terrain.protects(p.getX(), p.getY(), p.getZ()))
                throw new IOException("Invalid rainwell shelf at " + p);
        }
        terrain.finish();
        return new InverseRainStructure(anchors, Map.copyOf(templates), terrain, HexFormat.of().formatHex(digest.digest()),
                station, new InverseRainSurvey(cells, anchors));
    }

    private static byte[] read(ResourceProvider provider, ResourceLocation key) throws IOException {
        try (var in = provider.open(key)) {
            var bytes = in.readNBytes(1 << 20);
            if (in.read() != -1) throw new IOException("Oversized inverse rain resource " + key);
            return bytes;
        }
    }

    private static BlockState at(BlockState[] cells, BlockPos p) {
        var state = cells[index(p.getX(), p.getY(), p.getZ())];
        return state == null ? Blocks.AIR.defaultBlockState() : state;
    }

    static int index(int x, int y, int z) {
        var b = INVERSE_RAIN_BOUNDS;
        return ((y - b.minY()) * b.sizeZ() + z - b.minZ()) * b.sizeX() + x - b.minX();
    }
}
