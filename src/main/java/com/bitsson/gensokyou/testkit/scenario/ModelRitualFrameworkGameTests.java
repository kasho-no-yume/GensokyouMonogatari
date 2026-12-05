package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.block.*;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.ritual.model.*;
import com.bitsson.gensokyou.testkit.ModelRitualFrameworkFixtures;
import com.bitsson.gensokyou.testkit.ModelRitualBaselineSnapshot;
import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Shared contracts enumerate the live registry; the original business suites remain unchanged. */
@GameTestHolder("gensokyou_models")
@PrefixGameTestTemplate(false)
public final class ModelRitualFrameworkGameTests {
    private static final String TEMPLATE = "gensokyou_models:test/model_ritual";
    private static final int FLAGS = 2 | 16 | 32;

    @GameTestGenerator public static Collection<TestFunction> layouts() {
        List<TestFunction> tests = new ArrayList<>();
        tests.add(new TestFunction("modelFramework", "gensokyou_models:framework_runtime_snapshot", TEMPLATE, 400, 0, true, ModelRitualFrameworkGameTests::runtimeSnapshot));
        tests.add(new TestFunction("modelFramework", "gensokyou_models:framework_old_formats", TEMPLATE, 400, 0, true, ModelRitualFrameworkGameTests::oldFormats));
        tests.add(new TestFunction("modelFramework", "gensokyou_models:framework_prototype_obstacle", TEMPLATE, 400, 0, true, ModelRitualFrameworkGameTests::prototypeObstacle));
        tests.add(new TestFunction("modelFramework", "gensokyou_models:framework_ambiguous_owner", TEMPLATE, 400, 0, true, ModelRitualFrameworkGameTests::ambiguousOwner));
        tests.add(new TestFunction("modelFramework", "gensokyou_models:framework_unloaded_owner", TEMPLATE, 400, 0, true, ModelRitualFrameworkGameTests::unloadedOwner));
        tests.add(new TestFunction("modelFramework", "gensokyou_models:framework_third_six", TEMPLATE, 400, 0, true, h -> thirdDefinition(h, "six")));
        tests.add(new TestFunction("modelFramework", "gensokyou_models:framework_third_zero", TEMPLATE, 400, 0, true, h -> thirdDefinition(h, "zero")));
        for (var layout : ModelRitualLayout.all())
            tests.add(new TestFunction("modelFramework", "gensokyou_models:framework_" + layout.id().getPath(), TEMPLATE, 400, 0, true, h -> sharedContract(h, layout)));
        return tests;
    }

    static void withoutLegacy(Runnable test) {
        Map<net.minecraft.resources.ResourceLocation, RitualPattern> originals = new LinkedHashMap<>();
        RitualPatternLoader.all().forEach(pattern -> originals.put(pattern.id(), pattern));
        var raw = RitualPatternLoader.rawAll();
        try {
            RitualPatternLoader.installClientPatterns(Map.of(), Map.of());
            test.run();
        } finally { RitualPatternLoader.installClientPatterns(originals, raw); }
    }

    private static void runtimeSnapshot(GameTestHelper h) {
        JsonObject actual = new JsonObject();
        // Keep the pre-refactor fixture immutable. New content has its own real-world tests.
        var frozen = ModelRitualLayout.all().stream()
                .filter(layout -> ModelRitualBaselineSnapshot.expected().has(layout.id().toString())).toList();
        for (var layout : frozen) actual.add(layout.id().toString(), ModelRitualBaselineSnapshot.runtime(layout));
        JsonObject legacy = new JsonObject();
        Set<net.minecraft.resources.ResourceLocation> captured = new HashSet<>();
        for (var layout : frozen) if (captured.add(layout.pattern())) {
            var pattern = RitualPatternLoader.byId(layout.pattern()).orElseThrow();
            Map<BlockPos, net.minecraft.world.level.block.state.BlockState> states = new HashMap<>();
            for (var entry : RitualBuilderPlacement.sliceFor(pattern, layout.level()).blocks()) {
                var state = RitualBuilderPlacement.resolveState(pattern, entry, layout.level());
                if (state != null) states.put(BlockPos.ZERO.offset(entry.x(), entry.y(), entry.z()), state);
            }
            var match = new RitualMatch(layout.pattern(), layout.level(), BlockPos.ZERO, Map.of(), layout.level());
            var tag = MigrationStructure.capture(pos -> states.getOrDefault(pos, Blocks.AIR.defaultBlockState()), pattern, match);
            h.assertTrue(!match.isModel() && !tag.contains("Representation"), "old constructors and credentials retain missing representation");
            h.assertTrue(MigrationStructure.resolve(pattern, tag, BlockPos.ZERO).get(BlockPos.ZERO).is(ModBlocks.RITUAL_CORE.get()), "old credential resolves to old core, never to model");
            legacy.addProperty(layout.pattern().toString(), tag.toString());
        }
        actual.add("legacyStructures", legacy);
        // A diagnostic artifact, NEVER the source fixture. Missing expectations fail closed.
        try {
            Files.writeString(Path.of("model-framework-runtime-actual.json"), ModelRitualBaselineSnapshot.json(actual), StandardCharsets.UTF_8);
            String resource = "/data/gensokyou_models/compatibility/runtime.json";
            try (var reader = new InputStreamReader(Objects.requireNonNull(ModelRitualFrameworkGameTests.class.getResourceAsStream(resource), "Missing frozen runtime fixture"), StandardCharsets.UTF_8)) {
                h.assertValueEqual(actual, JsonParser.parseReader(reader), "registered blocks/items/BE roles, targets and clearance remain identical");
            }
        } catch (Exception e) { throw new IllegalStateException("Runtime baseline: " + e.getMessage(), e); }
        h.succeed();
    }

    static void sharedContract(GameTestHelper h, ModelRitualLayout layout) {
        if (layout.pattern().equals(com.bitsson.gensokyou.ritual.RitualBehaviors.WUJINZANG)) {
            // A custom warehouse is not an N-slot offering handler. Its contract
            // checks both the true stand inventories and the real crystal bank.
            withoutLegacy(() -> WujinzangModelGameTests.storage(h, layout.level()));
            return;
        }
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16));
        var targets = layout.targets(at);
        for (var entry : targets.entrySet()) {
            world.getChunk(entry.getKey().getX() >> 4, entry.getKey().getZ() >> 4);
            world.setBlock(entry.getKey(), entry.getValue(), FLAGS);
        }
        ModelRitualAssembly.bind(world, at, layout);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core);
        h.assertValueEqual(ModelRitualLayout.at(world.getBlockState(at)), layout, "anchor lookup including T0");
        h.assertValueEqual(ModelRitualLayout.forMatch(core.activeMatch()), layout, "unique model identity");
        h.assertValueEqual(MigrationStructure.capture(world, core.activeMatch()), layout.structure(), "capture retains original exact structure tag without old geometry");
        h.assertValueEqual(MigrationStructure.resolve(layout.structure(), at), targets, "resolve preserves every target including clearance without old templates");

        var baseline = ModelRitualBaselineSnapshot.expected().getAsJsonObject(layout.id().toString());
        List<BlockPos> expectedPositions = new ArrayList<>();
        if (baseline == null) expectedPositions.addAll(layout.pedestalPositions(at));
        else for (var id : baseline.getAsJsonArray("slotOrder")) {
            var slot = baseline.getAsJsonArray("slots").asList().stream().map(JsonElement::getAsJsonObject)
                    .filter(s -> s.get("id").getAsInt() == id.getAsInt()).findFirst().orElseThrow();
            var cell = slot.getAsJsonArray("cell");
            expectedPositions.add(at.offset(cell.get(0).getAsInt(), cell.get(1).getAsInt(), cell.get(2).getAsInt()));
        }
        h.assertValueEqual(core.pedestalPositions(), expectedPositions, "host enumeration matches authored logical order");
        h.assertValueEqual(RitualPedestals.positions(core.activeMatch()), expectedPositions, "business uses the same logical order");
        List<ItemStack> offerings = new ArrayList<>();
        for (int i = 0; i < expectedPositions.size(); i++) {
            var stack = new ItemStack(Items.PAPER);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(layout.id() + ":logical-slot-" + i));
            offerings.add(stack);
            pedestal(world, expectedPositions.get(i)).setHeld(stack.copy());
        }
        var bodies = layout.cells().values().stream().filter(c -> c.slot() < 0 && !c.offset().equals(BlockPos.ZERO)).limit(2).map(c -> at.offset(c.offset())).toList();
        var oldBody = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, bodies.getFirst(), Direction.NORTH));
        assertOfferings(h, world, layout, at, expectedPositions, offerings);
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, targets.keySet()));
        ModelRitualGameTests.reloadBEs(world, targets.keySet());
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core);
        h.assertValueEqual(oldBody.getSlots(), 0, "retained handler cannot target replacement BE");
        assertOfferings(h, world, layout, at, expectedPositions, offerings);

        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "model-framework-test"));
        player.getAbilities().mayBuild = true; player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        loadNeighborFixtures(world, at);
        var beforePack = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, bodies.getFirst(), Direction.SOUTH));
        var token = RitualMigration.pack(player, core, phase -> {});
        for (var offering : offerings) {
            int count = world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(4)).stream().map(ItemEntity::getItem)
                    .filter(s -> ItemStack.isSameItemSameComponents(s, offering)).mapToInt(ItemStack::getCount).sum();
            h.assertValueEqual(count, 1, "each named/component offering is returned once, not cloned or mixed");
        }
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        RitualMigration.use(player, at, token);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core);
        h.assertValueEqual(core.pedestalPositions(), expectedPositions, "migration preserves logical slot meaning");
        h.assertValueEqual(beforePack.getSlots(), 0, "old body reference cannot reach new instance at same coordinate");
        var newBody = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, bodies.getFirst(), Direction.UP));
        for (int i = 0; i < offerings.size(); i++) {
            h.assertTrue(newBody.getStackInSlot(i).isEmpty(), "migration does not restore physically returned offerings");
            h.assertTrue(newBody.insertItem(i, offerings.get(i).copy(), false).isEmpty(), "original returned stack can re-enter its logical slot");
        }
        assertOfferings(h, world, layout, at, expectedPositions, offerings);
        h.succeed();
    }

    private static JsonObject oldFixture() {
        try (var reader = new InputStreamReader(Objects.requireNonNull(ModelRitualFrameworkGameTests.class.getResourceAsStream("/data/gensokyou_models/compatibility/old-formats.json")), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private static void oldFormats(GameTestHelper h) {
        try {
            var fixture = oldFixture(); var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16));
            var tag = net.minecraft.nbt.TagParser.parseTag(fixture.get("missingIdOwnership").getAsString());
            world.setBlock(at, ModBlocks.CHINKON_MONUMENT_PART.get().defaultBlockState(), FLAGS);
            var part = (ModelRitualPartBlockEntity) world.getBlockEntity(at);
            part.loadWithComponents(tag, world.registryAccess());
            h.assertValueEqual(part.layout(), ModelRitualLayout.chinkon(1), "missing ownership ID remains exclusively Chinkon");
            h.assertValueEqual(part.offset(), BlockPos.of(tag.getLong("ModelOffset")), "old packed offset interpreted exactly");
            h.assertValueEqual(part.getUpdateTag(world.registryAccess()), tag, "old ownership fields and types remain identical");
            for (String key : List.of("ModelLayout", "ModelVersion", "ModelOffset")) {
                var invalid = tag.copy();
                if (key.equals("ModelLayout")) invalid.putString(key, "missing:model");
                else if (key.equals("ModelVersion")) invalid.putInt(key, 999);
                else invalid.putLong(key, new BlockPos(1000, 1000, 1000).asLong());
                part.loadWithComponents(invalid, world.registryAccess());
                h.assertTrue(ModelRitualAssembly.link(world, at) == null, "unknown ID/version/invalid offset never searches for another owner");
                h.assertTrue(part.itemHandler().insertItem(0, new ItemStack(Items.PAPER), false).getCount() == 1, "invalid ownership has no writable endpoint");
            }
            var token = MigrationToken.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE,
                    net.minecraft.nbt.TagParser.parseTag(fixture.get("legacyToken").getAsString())).getOrThrow();
            h.assertValueEqual(token, new MigrationToken(new UUID(0, 1), ModelRitualLayout.chinkon(1).pattern(), 1), "legacy credential wire shape is unchanged");

            world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
            var packed = (PackedRitualBlockEntity) world.getBlockEntity(at);
            var oldPackage = net.minecraft.nbt.TagParser.parseTag(fixture.get("oldFreshPackage").getAsString());
            packed.loadWithComponents(oldPackage, world.registryAccess()); packed.onLoad();
            h.assertTrue(packed.token() == null && packed.freshId().equals(oldPackage.getUUID("FreshId")), "old fresh package keeps its per-instance confirmation identity");
            h.assertValueEqual(packed.freshStructure(), ModelRitualLayout.chinkon(1).structure(), "appearance repair leaves exact original structure untouched");
            h.assertTrue(packed.getBlockState().getValue(PackedRitualBlock.MODEL_CORE), "old collapsed model gets model appearance");
            h.assertValueEqual(packed.getBlockState().getValue(PackedRitualBlock.MODEL_TIER), 1, "old model repairs only appearance tier");
            h.assertTrue(com.bitsson.gensokyou.item.ModelRitualCoreItem.layout(packed.packageStack()) == ModelRitualLayout.chinkon(1), "old preview returns its original layout on the shared item");
            h.succeed();
        } catch (Exception e) { throw new IllegalStateException("Old format fixture: " + e.getMessage(), e); }
    }

    private static void prototypeObstacle(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16));
        Set<BlockPos> oldCells = new LinkedHashSet<>();
        for (var value : oldFixture().getAsJsonArray("prototypeCells")) {
            var v = value.getAsJsonArray(); oldCells.add(new BlockPos(v.get(0).getAsInt(), v.get(1).getAsInt(), v.get(2).getAsInt()));
        }
        Map<BlockPos, RitualPedestalBlockEntity> pedestals = new HashMap<>();
        for (var offset : oldCells) {
            var pos = at.offset(offset); world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
            var state = offset.equals(BlockPos.ZERO) ? ModBlocks.CHINKON_MONUMENT.get().defaultBlockState()
                    : offset.getY() == 1 && Math.abs(offset.getX()) == 1 && Math.abs(offset.getZ()) == 1
                    ? ModBlocks.CHINKON_MONUMENT_PEDESTAL.get().defaultBlockState() : ModBlocks.CHINKON_MONUMENT_PART.get().defaultBlockState();
            world.setBlock(pos, state, FLAGS);
            if (world.getBlockEntity(pos) instanceof RitualPedestalBlockEntity pedestal) {
                var stack = new ItemStack(Items.PAPER); stack.set(DataComponents.CUSTOM_NAME, Component.literal(offset.toShortString()));
                pedestal.setHeld(stack); pedestals.put(pos, pedestal);
            } else if (!offset.equals(BlockPos.ZERO)) world.removeBlockEntity(pos);
        }
        var originalCore = world.getBlockEntity(at);
        var layout = ModelRitualLayout.chinkon(1);
        var extra = layout.cells().keySet().stream().filter(p -> !oldCells.contains(p)).map(at::offset).toList();
        extra.forEach(pos -> world.getChunk(pos.getX() >> 4, pos.getZ() >> 4));
        var obstacle = extra.getFirst(); world.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS);
        ChinkonPrototypeCompatibility.upgradePrototype(world, at);
        h.assertValueEqual(world.getBlockState(at).getValue(RitualCoreBlock.TIER), 0, "obstacle prevents prototype upgrade before any tier rewrite");
        h.assertTrue(world.getBlockState(obstacle).is(Blocks.CHEST), "player obstacle remains intact");
        for (var pos : extra) if (!pos.equals(obstacle)) h.assertTrue(world.getBlockState(pos).isAir(), "rejected upgrade writes no partial cells");
        world.setBlock(obstacle, Blocks.AIR.defaultBlockState(), FLAGS);
        ChinkonPrototypeCompatibility.upgradePrototype(world, at);
        h.assertTrue(world.getBlockEntity(at) == originalCore, "successful compatibility retains original core BE");
        h.assertValueEqual(world.getBlockState(at).getValue(RitualCoreBlock.TIER), 1, "only old Chinkon tier zero upgrades to T1");
        for (var entry : pedestals.entrySet()) {
            h.assertTrue(world.getBlockEntity(entry.getKey()) == entry.getValue(), "compatibility retains original real pedestal BE");
            h.assertTrue(!entry.getValue().getHeld().isEmpty() && entry.getValue().getHeld().has(DataComponents.CUSTOM_NAME), "prototype inventory/components survive both attempts");
        }
        h.succeed();
    }

    private static void ambiguousOwner(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16));
        var offsets = ModelRitualLayout.chinkon(1).cells().keySet().stream().filter(p -> !p.equals(BlockPos.ZERO)).limit(2).toList();
        for (var offset : offsets) world.setBlock(at.subtract(offset), ModelRitualLayout.chinkon(1).anchorState(), FLAGS);
        world.setBlock(at, ModBlocks.CHINKON_MONUMENT_PART.get().defaultBlockState(), FLAGS);
        var unbound = (ModelRitualPartBlockEntity) world.getBlockEntity(at);
        h.assertTrue(ModelRitualAssembly.link(world, at) == null, "unbound prototype proxy with two candidate anchors is never claimed");
        h.assertTrue(world.getBlockEntity(at) == unbound && unbound.offset() == null, "ambiguous lookup neither replaces nor binds the unowned proxy");
        h.succeed();
    }

    private static void unloadedOwner(GameTestHelper h) {
        var world = h.getLevel();
        // Deliberately outside the GameTest force-loaded area: load only the proxy's chunk.
        var owner = new BlockPos(320000, 80, 320008); var pos = owner.offset(-2, 0, 0);
        world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        h.assertFalse(world.hasChunkAt(owner), "fixture owner chunk starts unloaded");
        world.setBlock(pos, ModBlocks.CHINKON_MONUMENT_PART.get().defaultBlockState(), FLAGS);
        var part = (ModelRitualPartBlockEntity) world.getBlockEntity(pos); part.bind(ModelRitualLayout.chinkon(1), owner);
        var handler = part.itemHandler(); // Provider intentionally returns null when the owner is unloaded.
        h.assertTrue(ModelRitualAssembly.core(world, pos) == null, "unloaded owner has no accessible host");
        h.assertValueEqual(handler.getSlots(), 0, "unloaded owner is not a writable inventory");
        h.assertValueEqual(handler.insertItem(0, new ItemStack(Items.PAPER), false).getCount(), 1, "unloaded insert returns entire input");
        h.assertFalse(world.hasChunkAt(owner), "link/core/capability queries never load the owner chunk");
        h.succeed();
    }

    private static void assertOfferings(GameTestHelper h, ServerLevel world, ModelRitualLayout layout, BlockPos at,
                                        List<BlockPos> positions, List<ItemStack> offerings) {
        var bodyPos = layout.cells().values().stream().filter(c -> c.slot() < 0 && !c.offset().equals(BlockPos.ZERO)).findFirst().orElseThrow().offset();
        var body = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at.offset(bodyPos), Direction.NORTH));
        h.assertValueEqual(body.getSlots(), offerings.size(), "body exposes exactly the business slot set");
        for (int i = 0; i < offerings.size(); i++) {
            var offering = offerings.get(i);
            h.assertTrue(ItemStack.isSameItemSameComponents(body.getStackInSlot(i), offering), "body and business share the named component stack");
            h.assertTrue(ItemStack.isSameItemSameComponents(body.extractItem(i, 1, true), offering), "simulation reports the original component stack");
            h.assertTrue(ItemStack.isSameItemSameComponents(pedestal(world, positions.get(i)).getHeld(), offering), "simulate never mutates a real pedestal");
            int authored = layout.slotOrder().get(i);
            for (var cell : layout.cells().values()) if (cell.slot() == authored) {
                var tray = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at.offset(cell.offset()), Direction.UP));
                h.assertValueEqual(tray.getSlots(), 1, "every rim/display/real tray proxy exposes only its own slot");
                h.assertTrue(ItemStack.isSameItemSameComponents(tray.getStackInSlot(0), offering), "every proxy preserves frozen logical slot components");
                h.assertTrue(tray.extractItem(1, 1, false).isEmpty(), "tray never leaks a second slot");
            }
        }
    }

    private static void thirdDefinition(GameTestHelper h, String name) {
        var registry = ModelRitualFrameworkFixtures.registry();
        var layout = registry.byId(ModelRitualFrameworkFixtures.id(name));
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16,3,16));
        for (var entry : layout.targets(at).entrySet()) {
            world.getChunk(entry.getKey().getX() >> 4, entry.getKey().getZ() >> 4);
            world.setBlock(entry.getKey(), entry.getValue(), FLAGS);
        }
        ModelRitualAssembly.bind(world, at, layout);
        var host = world.getBlockEntity(at);
        h.assertTrue(host instanceof RitualCoreBlockEntity, "test definition uses the original real host, not a second inventory");
        var match = ModelRitualAssembly.match(world, at, registry);
        h.assertTrue(match != null, "third definition matches via the production assembly algorithm");
        h.assertValueEqual(registry.forMatch(match), layout, "third definition uses the same unique match index");
        h.assertValueEqual(match.positionsOf('P'), layout.pedestalPositions(at), "zero/six authored slots are the actual matching order");
        h.assertValueEqual(match.positionsOf('P').size(), name.equals("six") ? 6 : 0, "no four-slot assumption");
        for (var cell : layout.cells().values()) {
            var pos = at.offset(cell.offset());
            var link = ModelRitualAssembly.link(world, pos, registry);
            h.assertTrue(link != null && link.layout() == layout && link.anchor(pos).equals(at), "independent role/ownership resolves its exact layout");
            h.assertTrue(ModelRitualAssembly.core(world, pos, registry) == host, "all independent roles address the same real host");
        }
        for (int i = 0; i < layout.slotOrder().size(); i++) {
            var slot = layout.logicalSlotAt(i);
            h.assertValueEqual(layout.logicalSlot(slot.id()), i, "noncontinuous authored IDs round-trip");
            var real = pedestal(world, at.offset(slot.cell()));
            var stack = new ItemStack(Items.PAPER); stack.set(DataComponents.CUSTOM_NAME, Component.literal("third-slot-" + i));
            real.setHeld(stack);
            h.assertTrue(ItemStack.isSameItemSameComponents(real.getHeld(), stack), "six independent real pedestal inventories retain components");
        }
        var select = new ModelRitualAnimationSelector(registry, Map.of(ModelRitualFrameworkFixtures.id("definition"), state -> "pulse"));
        var sample = select.sample(layout, RitualRenderState.EMPTY, 20);
        h.assertValueEqual(sample.clip(), layout.clip("pulse"), "third custom named clip uses the production selector");
        for (var slot : layout.slots()) h.assertTrue(Arrays.equals(sample.position(sample.locator(slot.id())), new double[]{0,1,0}), "no-mesh locators use the same sample clock");
        h.assertTrue(ModelRitualLayout.byId(layout.id().toString()) == null, "test content never mutates the production frozen registry");
        h.succeed();
    }

    private static RitualPedestalBlockEntity pedestal(ServerLevel world, BlockPos pos) { return (RitualPedestalBlockEntity) world.getBlockEntity(pos); }
    /**
     * GameTest batches reuse nearby areas and unpin earlier chunks. Migration deliberately rejects
     * a partially loaded neighboring candidate, even when this fixture itself is complete. Explicitly
     * finish loading the already placed neighbor fixtures; never weaken production chunk protection.
     * Do not call from unloaded-owner negative tests.
     */
    static void loadNeighborFixtures(ServerLevel world, BlockPos anchor) {
        int radius = RitualPatternLoader.all().stream().flatMap(pattern -> pattern.levels().stream())
                .mapToInt(RitualPattern.LevelSlice::maxChebRadius).max().orElse(0) * 2 + 1;
        List<RitualCoreBlockEntity> neighbors = new ArrayList<>();
        for (int x = (anchor.getX()-radius) >> 4; x <= (anchor.getX()+radius) >> 4; x++)
            for (int z = (anchor.getZ()-radius) >> 4; z <= (anchor.getZ()+radius) >> 4; z++) {
                var chunk = world.getChunkSource().getChunkNow(x,z);
                if (chunk != null) for (var be : chunk.getBlockEntities().values())
                    if (be instanceof RitualCoreBlockEntity core) neighbors.add(core);
            }
        for (var core : neighbors) {
            var layout = ModelRitualLayout.at(core.getBlockState());
            Collection<BlockPos> positions = layout != null ? layout.targets(core.getBlockPos()).keySet()
                    : core.activeMatch() != null ? core.activeMatch().keyedPositions().values().stream().flatMap(Collection::stream).toList() : List.of();
            for (var pos : positions) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        }
    }
    private static void tick(RitualCoreBlockEntity core) { for (int i = 0; i < 20; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core); }
}
