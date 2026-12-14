package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DollTaskLibraryTest {
    private static final ResourceLocation DIM = ResourceLocation.parse("minecraft:overworld");
    @BeforeAll static void bootstrap() { MinecraftTestBootstrap.ensureStarted(); }

    static String graph() {
        JsonObject root = JsonParser.parseString(DollTaskGraph.blank()).getAsJsonObject();
        root.addProperty("name", "two destinations"); root.addProperty("mode", "shift");
        JsonArray nodes = root.getAsJsonArray("nodes");
        for (int i = 0; i < 2; i++) {
            JsonObject node = new JsonObject(); node.addProperty("id", "move" + i); node.addProperty("kind", "move");
            node.addProperty("x", 81.5 + i * 271); node.addProperty("y", -42.25 + i * 180);
            JsonObject fields = new JsonObject(); fields.add("target", new DollWorldTarget(DIM,
                    new BlockPos(i == 0 ? 120 : 0, i == 0 ? 64 : 0, i == 0 ? -30 : 0), net.minecraft.core.Direction.NORTH).json());
            node.add("values", fields); nodes.add(node);
        }
        JsonArray edges = root.getAsJsonArray("edges"); String[] order = {"start", "move0", "move1", "end"};
        for (int i = 0; i < 3; i++) {
            JsonObject edge = new JsonObject(); edge.addProperty("id", "e" + i); edge.addProperty("type", "flow");
            JsonArray a = new JsonArray(), b = new JsonArray(); a.add(order[i]); a.add("next"); b.add(order[i + 1]); b.add("in");
            edge.add("from", a); edge.add("to", b); edges.add(edge);
        }
        return root.toString();
    }

    @Test void updateCarriesBothVersionsOutsideTheFullGraphBudget() {
        String graph = graph();
        String padded = graph + " ".repeat(DollTaskGraph.MAX_BYTES - DollTaskGraph.bytes(graph));
        var packet = new com.bitsson.gensokyou.network.DollWorkshopSubmitPayload(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), "update", UUID.randomUUID(), Long.MAX_VALUE, padded, Integer.MAX_VALUE);
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        var codec = com.bitsson.gensokyou.network.DollWorkshopSubmitPayload.STREAM_CODEC;
        try {
            codec.encode(buf, packet);
            assertEquals(packet, codec.decode(buf));
            assertFalse(buf.isReadable());
        } finally { buf.release(); }
    }

    @Test void roundTripPreservesIdentityGraphLayoutTargetsModeAndRequestAssociation() {
        DollWorkshopState state = new DollWorkshopState(); var library = state.library(); String source = graph(); UUID request = UUID.randomUUID();
        assertTrue(library.saveDraft(0, source, DIM::equals).success());
        var created = library.create(request, library.revision(), source, DIM::equals);
        CompoundTag saved = new CompoundTag(); state.save(saved);
        DollWorkshopState loaded = new DollWorkshopState(); loaded.load(saved);
        assertEquals(library.save(), loaded.library().save());
        assertEquals(created.taskId(), loaded.library().create(request, -1, "invalid retry body", d -> false).taskId());
        assertEquals(1, loaded.library().definitions().size());
        var graph = DollTaskGraph.read(loaded.library().find(created.taskId()).graph(), true, DIM::equals);
        assertEquals("shift", graph.mode()); assertEquals(2, graph.workCards());
        assertEquals(new BlockPos(120, 64, -30), graph.targets().getFirst().pos());
        assertEquals(BlockPos.ZERO, graph.targets().get(1).pos());
        assertEquals(net.minecraft.core.Direction.NORTH, graph.targets().getFirst().face());
        graph.nodes().get(2).values().addProperty("target", "changed outside");
        assertEquals(source, graph.source());
        assertEquals(81.5, graph.nodes().get(2).x());
    }

    @Test void conflictAndLibraryCapacityRejectWithoutChangingConfirmedData() {
        var library = new DollTaskLibrary(); String source = graph();
        assertTrue(library.saveDraft(0, source, d -> true).success()); CompoundTag before = library.save();
        assertEquals("conflict", library.saveDraft(0, DollTaskGraph.blank(), d -> true).code());
        assertEquals(before, library.save());
        for (int i = 0; i < 64; i++) assertTrue(library.create(UUID.randomUUID(), library.revision(), source, d -> true).success());
        before = library.save();
        assertEquals("library_full", library.create(UUID.randomUUID(), library.revision(), source, d -> true).code());
        assertEquals(before, library.save()); assertEquals(64, library.definitions().size());
    }

    @Test void movementCompilationFollowsEdgesAndDoesNotReadAnUpdatedDraft() {
        JsonObject root = JsonParser.parseString(graph()).getAsJsonObject();
        JsonArray nodes = root.getAsJsonArray("nodes");
        nodes.add(nodes.remove(0));
        nodes.add(nodes.remove(0));
        nodes.add(nodes.remove(0));
        var library = new DollTaskLibrary();
        var request = library.create(UUID.randomUUID(), 0, root.toString(), DIM::equals);
        var plan = DollTaskGraph.compileMovement(library.find(request.taskId()).graph(), DIM::equals);
        assertTrue(library.saveDraft(0, DollTaskGraph.blank(), DIM::equals).success());
        assertEquals(java.util.List.of("move0", "move1"), plan.stream().map(DollTaskGraph.Move::nodeId).toList());
        assertEquals(new net.minecraft.world.phys.Vec3(120.5, 64, -29.5), plan.getFirst().target().feet());
        assertEquals(net.minecraft.core.Direction.NORTH, plan.getFirst().target().face());
        assertEquals(plan, DollTaskGraph.compileMovement(library.find(request.taskId()).graph(), DIM::equals));
    }

    @Test void otherWorkshopCannotResolveTaskAndCopyHasIndependentIdentity() {
        var a = new DollTaskLibrary(); var b = new DollTaskLibrary(); UUID first = a.create(UUID.randomUUID(), 0, graph(), d -> true).taskId();
        assertNotEquals(a.id(), b.id()); assertNull(b.find(first));
        UUID second = a.create(UUID.randomUUID(), 1, a.find(first).graph(), d -> true).taskId();
        assertNotEquals(first, second); assertEquals(1, a.find(first).version()); assertEquals(a.id(), a.find(second).workshopId());
    }

    @Test void compilingSavedMovementAndMigrationCaptureKeepDefinitions() {
        DollWorkshopState state = new DollWorkshopState(); var library = state.library();
        UUID id = library.create(UUID.randomUUID(), 0, graph(), d -> true).taskId(); CompoundTag before = library.save();
        assertEquals(2, DollTaskGraph.compileMovement(library.find(id).graph(), DIM::equals).size());
        assertEquals(before, library.save()); assertTrue(state.tasks().isEmpty());
        CompoundTag captured = state.migrationConfiguration(); assertEquals(before, library.save());
        var restored = new DollWorkshopState(); restored.restoreMigrationConfiguration(captured);
        assertEquals(before, restored.library().save()); assertTrue(restored.tasks().isEmpty());
    }

    @Test void rejectsInvalidPortsCyclesUnreachableDuplicateIdsUnknownKindsAndUnboundTargets() {
        for (String mutation : new String[]{"port", "cycle", "unreachable", "duplicate", "kind", "target", "fractional", "dimension"}) {
            JsonObject root = JsonParser.parseString(graph()).getAsJsonObject();
            JsonObject node = root.getAsJsonArray("nodes").get(2).getAsJsonObject();
            switch (mutation) {
                case "port" -> root.getAsJsonArray("edges").get(0).getAsJsonObject().getAsJsonArray("from").set(1, new com.google.gson.JsonPrimitive("bad"));
                case "cycle" -> { var edge = root.getAsJsonArray("edges").get(2).getAsJsonObject(); edge.getAsJsonArray("to").set(0, new com.google.gson.JsonPrimitive("move0")); }
                case "unreachable" -> root.getAsJsonArray("edges").remove(1);
                case "duplicate" -> node.addProperty("id", "start");
                case "kind" -> node.addProperty("kind", "take");
                case "target" -> node.getAsJsonObject("values").addProperty("target", "workshop entrance");
                case "fractional" -> node.getAsJsonObject("values").getAsJsonObject("target").addProperty("x", 1.5);
                case "dimension" -> node.getAsJsonObject("values").getAsJsonObject("target").addProperty("dimension", "unknown:world");
            }
            assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.read(root.toString(), true, DIM::equals), mutation);
        }
        assertDoesNotThrow(() -> DollTaskGraph.read(DollTaskGraph.blank(), false, DIM::equals));
        assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.read(DollTaskGraph.blank(), true, DIM::equals));
    }

    @Test void enforcesUtf8BytesAndTargetBounds() {
        String source = graph().replace("two destinations", "中".repeat(3000));
        assertTrue(source.length() < 8128); assertTrue(DollTaskGraph.bytes(source) > 8128);
        assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.read(source, false, d -> true));
        assertThrows(IllegalArgumentException.class, () -> DollWorldTarget.input("workshop entrance", DIM));
        assertThrows(IllegalArgumentException.class, () -> DollWorldTarget.input("30000001,64,0", DIM));
        assertEquals(BlockPos.ZERO, DollWorldTarget.input("0,0,0", DIM).pos());
    }

    @Test void legacySourceConvertsExactlyOnceAndPreservesActualRecordAndRawText() {
        String old = "{\"version\":1,\"name\":\"old\",\"steps\":[{\"op\":\"take\",\"dx\":20,\"dy\":0,\"dz\":0,\"id\":\"minecraft:stone\",\"count\":1}]}";
        CompoundTag raw = new CompoundTag(); raw.putString("Draft", old); raw.putInt("Version", 1);
        CompoundTag task = new CompoundTag(); task.putLong("Id", 7); task.putInt("ProgramRevision", 4); task.putString("Source", old);
        task.putString("Status", "COMPLETED"); task.putLong("CostSpent", 13); task.putInt("Pc", 1); task.putInt("TotalSteps", 1);
        ListTag list = new ListTag(); list.add(task); raw.put("Tasks", list);
        var library = new DollTaskLibrary(); DollLegacyImport.apply(library, raw, DIM, new BlockPos(100, 64, -30));
        var definition = library.definitions().getFirst(); assertEquals(old, definition.original()); assertEquals(7, definition.legacyId());
        assertEquals(13, definition.record().getLong("CostSpent")); assertTrue(definition.legacy());
        JsonObject converted = JsonParser.parseString(definition.graph()).getAsJsonObject();
        var target = converted.getAsJsonArray("nodes").get(2).getAsJsonObject().getAsJsonObject("values").getAsJsonObject("target");
        assertEquals(new BlockPos(120, 64, -30), DollWorldTarget.read(target).pos());
        var loaded = new DollTaskLibrary(); loaded.load(library.save()); assertEquals(library.save(), loaded.save());
        assertEquals(definition.id(), loaded.definitions().getFirst().id()); assertTrue(loaded.compatibility().getBoolean("WorldTargetsConverted"));
    }

    @Test void legacyUnknownOversizeAndMissingSourceStayLosslessAndDoNotBlockOtherDefinitions() {
        for (String source : new String[]{"unknown format", "中".repeat(9000), "{\"version\":1,\"steps\":[{\"op\":\"unknown\"}]}"}) {
            CompoundTag raw = new CompoundTag(); raw.putString("Draft", source); ListTag records = new ListTag();
            CompoundTag record = new CompoundTag(); record.putString("Source", source); record.putLong("Id", 1); records.add(record); raw.put("Tasks", records);
            var library = new DollTaskLibrary(); DollLegacyImport.apply(library, raw, null, null);
            assertEquals(source, library.compatibility().getString("Draft")); assertEquals(source, library.definitions().getFirst().original());
            assertEquals("legacy_source_missing", library.definitions().getFirst().reason());
            assertTrue(library.create(UUID.randomUUID(), library.revision(), graph(), d -> true).success());
            var loaded = new DollTaskLibrary(); loaded.load(library.save()); assertEquals(library.save(), loaded.save());
        }
    }
}
