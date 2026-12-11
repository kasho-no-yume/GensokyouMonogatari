package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.phys.AABB;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Dev-only observation of the ORIGINAL production APIs; not another layout implementation. */
public final class ModelRitualBaselineSnapshot {
    public static final String FIXTURE = "/data/gensokyou_models/compatibility/layouts.json";
    public static final BlockPos ANCHOR = new BlockPos(17, 80, -19);
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private ModelRitualBaselineSnapshot() {}

    public static JsonObject expected() {
        try (var in = Objects.requireNonNull(ModelRitualBaselineSnapshot.class.getResourceAsStream(FIXTURE), FIXTURE);
             var reader = new java.io.InputStreamReader(in, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    /** Dedicated-server fixtures use the same data-pack resource view as GameTest templates. */
    public static JsonObject expected(net.minecraft.server.packs.resources.ResourceManager resources) {
        try (var reader = resources.getResource(net.minecraft.resources.ResourceLocation.parse(
                "gensokyou_models:compatibility/layouts.json")).orElseThrow().openAsReader()) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    public static String json(JsonElement value) { return JSON.toJson(value) + "\n"; }

    public static JsonObject layout(ModelRitualLayout layout) {
        JsonObject result = new JsonObject();
        result.addProperty("id", layout.id().toString());
        result.addProperty("pattern", layout.pattern().toString());
        result.addProperty("level", layout.level());
        result.addProperty("version", layout.version());
        result.addProperty("fingerprint", layout.fingerprint());
        result.addProperty("structure", layout.structure().toString());
        result.addProperty("atlas", layout.atlas().toString());
        result.add("bounds", box(layout.bounds()));
        result.add("slotOrder", JSON.toJsonTree(layout.slotOrder()));
        JsonArray slots = new JsonArray();
        for (var slot : layout.slots()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", slot.id()); entry.add("cell", position(slot.cell()));
            entry.add("locator", JSON.toJsonTree(new double[]{slot.x(), slot.y(), slot.z()}));
            slots.add(entry);
        }
        result.add("slots", slots);
        JsonArray cells = new JsonArray();
        layout.cells().values().forEach(cell -> {
            JsonObject entry = new JsonObject();
            entry.add("offset", position(cell.offset())); entry.addProperty("slot", cell.slot());
            JsonArray shape = new JsonArray(), collision = new JsonArray();
            cell.shape().toAabbs().forEach(b -> shape.add(box(b)));
            cell.collisionShape().toAabbs().forEach(b -> collision.add(box(b)));
            entry.add("shape", shape); entry.add("collision", collision); cells.add(entry);
        });
        result.addProperty("cellCount", cells.size());
        result.addProperty("cellsAndShapesSha256", sha256(cells.toString()));
        for (boolean burning : new boolean[]{false, true}) {
            JsonObject animation = new JsonObject();
            animation.addProperty("period", layout.period(burning));
            JsonArray bones = new JsonArray();
            for (var bone : layout.bones(burning)) {
                JsonObject entry = new JsonObject();
                entry.addProperty("name", bone.name()); entry.addProperty("mesh", bone.mesh());
                entry.add("pivot", JSON.toJsonTree(new double[]{bone.x(), bone.y(), bone.z()}));
                entry.add("tracks", JSON.toJsonTree(new TreeMap<>(bone.tracks())));
                JsonArray samples = new JsonArray();
                double period = layout.period(burning);
                for (double seconds : new double[]{0, period / 4, period / 2, period - 1e-6, period, period + .25}) {
                    for (String channel : List.of("position", "rotation", "scale"))
                        samples.add(JSON.toJsonTree(bone.sample(channel, seconds % period)));
                }
                entry.add("samples", samples); bones.add(entry);
            }
            animation.addProperty("bonesTracksAndSamplesSha256", sha256(bones.toString()));
            animation.add("meshBones", JSON.toJsonTree(layout.bones(burning).stream().filter(ModelRitualLayout.Bone::mesh).map(ModelRitualLayout.Bone::name).toList()));
            animation.add("locators", JSON.toJsonTree(layout.bones(burning).stream().filter(b -> !b.mesh()).map(ModelRitualLayout.Bone::name).toList()));
            result.add(burning ? "burning" : "idle", animation);
        }
        return result;
    }

    /** Requires real NeoForge registration; run in GameTest, never substitute vanilla AIR. */
    public static JsonObject runtime(ModelRitualLayout layout) {
        JsonObject result = new JsonObject();
        result.addProperty("anchor", originalFacingSignature(layout.anchorState()));
        result.addProperty("item", BuiltInRegistries.ITEM.getKey(layout.coreItem()).toString());
        JsonArray targets = new JsonArray();
        Map<String, String> roles = new TreeMap<>();
        layout.targets(ANCHOR).entrySet().stream().sorted(Comparator.comparing(e -> e.getKey().toShortString())).forEach(entry -> {
            targets.add(entry.getKey().toShortString() + "=" + originalFacingSignature(entry.getValue()));
            var block = entry.getValue().getBlock();
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            if (block instanceof EntityBlock provider) {
                var be = Objects.requireNonNull(provider.newBlockEntity(entry.getKey(), entry.getValue()), id);
                roles.put(id, BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()) + ";item=" + BuiltInRegistries.ITEM.getKey(block.asItem()));
            }
        });
        result.addProperty("targetCount", targets.size());
        result.addProperty("targetsSha256", sha256(targets.toString()));
        result.add("blockEntityTypesAndBlockItems", JSON.toJsonTree(roles));
        return result;
    }

    /** Frozen snapshots precede the additive default facing; keep their original evidence immutable. */
    private static String originalFacingSignature(net.minecraft.world.level.block.state.BlockState state) {
        if (!state.hasProperty(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING)) return state.toString();
        if (com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.facing(state) != net.minecraft.core.Direction.NORTH)
            throw new IllegalArgumentException("Historical snapshot requires the authored orientation");
        return state.toString().replace("facing=north,", "").replace(",facing=north", "").replace("[facing=north]", "");
    }

    private static JsonArray position(BlockPos pos) { return JSON.toJsonTree(new int[]{pos.getX(), pos.getY(), pos.getZ()}).getAsJsonArray(); }
    private static JsonArray box(AABB b) { return JSON.toJsonTree(new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ}).getAsJsonArray(); }
    public static String sha256(String text) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
}
