package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.*;
import com.bitsson.gensokyou.ritual.migration.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import java.util.*;

@GameTestHolder("gensokyou_migration")
@PrefixGameTestTemplate(false)
public final class MigrationGameTests {
    private static final String TEMPLATE = "test/migration";
    private static final BlockPos CORE = new BlockPos(40, 12, 40);
    private MigrationGameTests() {}

    @GameTestGenerator
    public static Collection<TestFunction> persistenceBoundaries() {
        List<TestFunction> tests = new ArrayList<>();
        for (String checkpoint : List.of("pack_reserved", "source_removed", "source_persisted", "pack_committed",
                "pack_publish_reserved", "pack_drops_spawned", "sealed")) {
            tests.add(new TestFunction("migrationBoundaries", "gensokyou_migration:pack_" + checkpoint,
                    "gensokyou_migration:" + TEMPLATE, 400, 0, true, test -> crashBoundary(test, checkpoint, false)));
        }
        for (String checkpoint : List.of("target_reserved", "target_written", "target_persisted", "target_committed",
                "unpack_publish_reserved", "unpack_drops_spawned", "completed")) {
            tests.add(new TestFunction("migrationBoundaries", "gensokyou_migration:expand_" + checkpoint,
                    "gensokyou_migration:" + TEMPLATE, 400, 0, true, test -> crashBoundary(test, checkpoint, true)));
        }
        return tests;
    }

    private static void crashBoundary(GameTestHelper test, String checkpoint, boolean target) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        var player = actor(test, core.getBlockPos());
        BlockPos anchor = core.getBlockPos();
        BlockPos crystalPos = RitualPedestals.positions(core.activeMatch()).getFirst().above();
        ((CrystalBlockEntity) level.getBlockEntity(crystalPos)).restoreContentsExact(contents(level, new ItemStack(Items.DIAMOND), 100, "TYPED"));
        boolean[] hit = {false};
        java.util.function.Consumer<String> interrupt = stage -> {
            if (stage.equals(checkpoint)) { hit[0] = true; throw new Crash(); }
        };
        if (target) {
            var token = RitualMigration.pack(player, core, stage -> {});
            var record = MigrationLedger.get(level).record(token.id());
            place(level, anchor, token);
            var targets = RitualMigration.expansionPlan(level, anchor, record);
            BlockPos obstacle = targets.keySet().stream().filter(pos -> !pos.equals(anchor)).findFirst().orElseThrow();
            level.setBlock(obstacle, Blocks.DIRT.defaultBlockState(), 2 | 16 | 32);
            try { RitualMigration.expand(player, anchor, record, targets, List.of(obstacle), interrupt); }
            catch (Crash expected) {}
        } else {
            try { RitualMigration.pack(player, core, interrupt); }
            catch (Crash expected) {}
        }
        test.assertTrue(hit[0], "real boundary reached: " + checkpoint);
        var record = MigrationLedger.get(level).records().stream().filter(value -> value.data().getLong("Source") == anchor.asLong()).findFirst().orElseThrow();
        var ledger = reload(level);
        var restored = ledger.record(record.id());
        if (restored.stage() == MigrationLedger.Stage.COMPLETED || restored.stage() == MigrationLedger.Stage.CANCELLED) {
            test.assertTrue(restored.data().getBoolean("Compact"), "terminal record retains only its receipt across disk reload");
        } else test.assertTrue(restored.data().getCompound("SourceBefore").size() > 0, "unfinished evidence retained across disk reload");
        int before = items(level, anchor, ModItems.PACKED_RITUAL_ITEM.get());
        int dirtBefore = items(level, anchor, Items.DIRT);
        RitualMigration.reconcile(level.getServer(), restored);
        var expected = switch (checkpoint) {
            case "pack_reserved" -> MigrationLedger.Stage.CANCELLED;
            case "pack_committed", "sealed", "target_reserved" -> MigrationLedger.Stage.SEALED;
            case "target_committed", "completed" -> MigrationLedger.Stage.COMPLETED;
            default -> MigrationLedger.Stage.FROZEN;
        };
        test.assertValueEqual(restored.stage(), expected, "restart boundary result: " + checkpoint);
        int after = items(level, anchor, ModItems.PACKED_RITUAL_ITEM.get());
        test.assertValueEqual(after, before + (checkpoint.equals("pack_committed") ? 1 : 0), "only proven unpublished voucher may be delivered");
        int dirtAfter = items(level, anchor, Items.DIRT);
        test.assertValueEqual(dirtAfter, dirtBefore + (checkpoint.equals("target_committed") ? 1 : 0), "only proven unpublished obstacle drop may be delivered");
        if (checkpoint.equals("unpack_drops_spawned") || target && checkpoint.equals("completed")) {
            test.assertValueEqual(dirtAfter, 1, "published obstacle drop exists exactly once");
        }
        RitualMigration.reconcile(level.getServer(), restored);
        test.assertValueEqual(items(level, anchor, ModItems.PACKED_RITUAL_ITEM.get()), after, "repeated reconciliation never redelivers");
        test.assertValueEqual(items(level, anchor, Items.DIRT), dirtAfter, "repeated reconciliation never redelivers obstacle drops");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void downgradeIndependentCrystalsStayAtSource(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 3);
        var level = test.getLevel();
        var pattern = RitualPatternLoader.byId(RitualBehaviors.WUJINZANG).orElseThrow();
        Set<BlockPos> low = new HashSet<>(RitualPedestals.offsets(pattern, 2).stream().map(offset -> core.getBlockPos().offset(offset).above()).toList());
        BlockPos independentPos = RitualPedestals.positions(core.activeMatch()).stream().map(BlockPos::above).filter(pos -> !low.contains(pos)).findFirst().orElseThrow();
        var independent = (CrystalBlockEntity) level.getBlockEntity(independentPos);
        independent.restoreContentsExact(contents(level, new ItemStack(Items.EMERALD), 321, "TYPED"));
        Set<BlockPos> lowCells = new HashSet<>();
        for (var entry : RitualBuilderPlacement.sliceFor(pattern, 2).blocks()) lowCells.add(new BlockPos(entry.x(), entry.y(), entry.z()));
        var removed = RitualBuilderPlacement.sliceFor(pattern, 3).blocks().stream().filter(entry -> !lowCells.contains(new BlockPos(entry.x(), entry.y(), entry.z()))).findFirst().orElseThrow();
        level.setBlock(core.getBlockPos().offset(removed.x(), removed.y(), removed.z()), Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
        tick(core);
        test.assertValueEqual(core.activeMatch().level(), 2, "fixture downgrade");
        test.assertFalse(independent.hasOwner(), "higher crystal is independent before packing");
        var token = RitualMigration.pack(actor(test, core.getBlockPos()), core, stage -> {});
        test.assertTrue(level.getBlockEntity(independentPos) == independent, "independent crystal remains at original position");
        test.assertValueEqual(independent.totalCount(), 321L, "independent inventory untouched");
        test.assertTrue(independent.directAccessAllowed(), "independent crystal remains accessible");
        test.assertFalse(MigrationLedger.get(level).record(token.id()).data().getCompound("SourceBefore").contains(Long.toString(independentPos.asLong())), "independent crystal never enters the migration plan");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void unresolvedLegacyRefusesWithoutChangingAnything(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        CompoundTag vault = core.getWujinzangVault().copy();
        CompoundTag orphans = new CompoundTag();
        orphans.put("127", contents(level, new ItemStack(Items.EMERALD), 123, "TYPED"));
        vault.put("Orp", orphans);
        core.setWujinzangVault(vault);
        var before = core.saveWithFullMetadata(level.registryAccess());
        expectArgument(test, () -> RitualMigration.packingPlan(actor(test, core.getBlockPos()), core));
        test.assertValueEqual(core.saveWithFullMetadata(level.registryAccess()), before, "preflight leaves legacy state untouched");
        WujinzangStorage.preserveLegacy(core, level);
        test.assertFalse(WujinzangRecovery.get(level).unresolved(level, core.getBlockPos()).isEmpty(), "legacy record moved to its independent ledger");
        expectArgument(test, () -> RitualMigration.packingPlan(actor(test, core.getBlockPos()), core));
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void crossDimensionRestoresPhysicalInventoryAndNewBinding(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var sourceLevel = test.getLevel();
        BlockPos anchor = core.getBlockPos();
        BlockPos crystalPos = RitualPedestals.positions(core.activeMatch()).getFirst().above();
        ((CrystalBlockEntity) sourceLevel.getBlockEntity(crystalPos)).restoreContentsExact(contents(sourceLevel, new ItemStack(Items.DIAMOND), 8765, "TYPED"));
        var token = RitualMigration.pack(actor(test, anchor), core, stage -> {});
        ServerLevel destination = sourceLevel.getServer().getLevel(Level.END);
        var record = MigrationLedger.get(sourceLevel).record(token.id());
        BlockPos targetAnchor = new BlockPos(anchor.getX(), 120, anchor.getZ());
        var targets = RitualMigration.expansionPlan(destination, targetAnchor, record);
        for (BlockPos position : targets.keySet()) {
            destination.getChunk(position.getX() >> 4, position.getZ() >> 4);
            destination.setBlock(position, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
        }
        place(destination, targetAnchor, token);
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(destination,
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), "migration-cross"));
        player.setPos(targetAnchor.getX() + .5, targetAnchor.getY() + 1, targetAnchor.getZ() + 2);
        RitualMigration.expand(player, targetAnchor, record, targets, List.of(), stage -> {});
        BlockPos newCrystalPos = targetAnchor.offset(crystalPos.subtract(anchor));
        var restored = (CrystalBlockEntity) destination.getBlockEntity(newCrystalPos);
        test.assertValueEqual(restored.totalCount(), 8765L, "inventory restored across dimensions");
        test.assertTrue(restored.ownedBy(destination.dimension().location().toString(), targetAnchor), "new dimension and coordinates bound");
        test.assertTrue(sourceLevel.getBlockState(crystalPos).isAir(), "old inventory no longer accessible");
        test.assertTrue(MigrationLedger.get(sourceLevel) == MigrationLedger.get(destination), "one overworld ledger for all dimensions");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void obstacleChangesRequireNewConfirmationAndContainersAreProtected(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        BlockPos anchor = core.getBlockPos();
        var player = actor(test, anchor);
        var token = RitualMigration.pack(player, core, stage -> {});
        var record = MigrationLedger.get(level).record(token.id());
        place(level, anchor, token);
        var targets = RitualMigration.expansionPlan(level, anchor, record);
        BlockPos obstacle = targets.keySet().stream().filter(pos -> !pos.equals(anchor)).findFirst().orElseThrow();
        level.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), 2 | 16 | 32);
        RitualMigration.use(player, anchor, token);
        test.assertTrue(level.getBlockState(obstacle).is(Blocks.CHEST), "container is never strong-cleared");
        level.setBlock(obstacle, Blocks.STONE.defaultBlockState(), 2 | 16 | 32);
        RitualMigration.use(player, anchor, token);
        test.assertValueEqual(record.stage(), MigrationLedger.Stage.SEALED, "first click only confirms");
        level.setBlock(obstacle, Blocks.DIRT.defaultBlockState(), 2 | 16 | 32);
        RitualMigration.use(player, anchor, token);
        test.assertTrue(level.getBlockState(obstacle).is(Blocks.DIRT), "changed obstacle must be confirmed again");
        RitualMigration.use(player, anchor, token);
        test.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "unchanged second confirmation expands");
        test.assertValueEqual(items(level, anchor, Items.DIRT), 1, "confirmed obstacle drops once");
        test.assertValueEqual(items(level, anchor, Items.COBBLESTONE), 0, "old confirmation never breaks the earlier state");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void vaultLongCountsComponentsMixedMaterialsAndDuplicateVoucher(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        var player = actor(test, core.getBlockPos());
        var source = RitualPedestals.positions(core.activeMatch()).getFirst().above();
        var crystal = (CrystalBlockEntity) level.getBlockEntity(source);
        var contents = contents(level, new ItemStack(Items.DIAMOND), 2_000_000_000L, "TYPED");
        contents.getList("Entries", Tag.TAG_COMPOUND).add(contents(level, new ItemStack(Items.IRON_INGOT), 2_000_000_000L, "TYPED")
                .getList("Entries", Tag.TAG_COMPOUND).getCompound(0));
        test.assertTrue(crystal.restoreContentsExact(contents), "fixture long contents");
        var second = RitualPedestals.positions(core.activeMatch()).get(1).above();
        var named = new ItemStack(Items.DIAMOND_SWORD);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("migration components"));
        var namedContents = contents(level, named, 3L, "TOTAL");
        test.assertTrue(((CrystalBlockEntity) level.getBlockEntity(second)).restoreContentsExact(namedContents), "fixture component contents");
        // A higher-grade material in a lower template must retain its identity.
        var tagCell = RitualPatternLoader.byId(RitualBehaviors.WUJINZANG).orElseThrow().levels().getFirst().blocks().stream()
                .filter(entry -> RitualPatternLoader.byId(RitualBehaviors.WUJINZANG).orElseThrow().palette().get(entry.key()).kind() == RitualPattern.Kind.TAG
                        && level.getBlockState(core.getBlockPos().offset(entry.x(), entry.y(), entry.z())).is(ModBlocks.RITUAL_STONES.get(0).get())).findFirst().orElseThrow();
        BlockPos mixed = core.getBlockPos().offset(tagCell.x(), tagCell.y(), tagCell.z());
        level.setBlock(mixed, ModBlocks.RITUAL_STONES.get(2).get().defaultBlockState(), 2 | 16 | 32);
        tick(core);
        core.receive(1234);
        BlockPos anchor = core.getBlockPos();
        var token = RitualMigration.pack(player, core, stage -> {});
        var record = MigrationLedger.get(level).record(token.id());
        test.assertValueEqual(record.stage(), MigrationLedger.Stage.SEALED, "voucher becomes usable only after source persistence");
        test.assertTrue(level.getBlockState(anchor).isAir() && level.getBlockState(source).isAir(), "old core and crystals removed");
        test.assertValueEqual(items(level, anchor, Items.DIAMOND), 0, "vault contents never become drops");
        place(level, anchor, token);
        var targets = RitualMigration.expansionPlan(level, anchor, record);
        RitualMigration.expand(player, anchor, record, targets, List.of(), stage -> {});
        var restored = (RitualCoreBlockEntity) level.getBlockEntity(anchor);
        test.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "durable tombstone");
        test.assertFalse(restored.isEnabled(), "restored vault remains stopped");
        test.assertValueEqual(restored.getStored(), 1234L, "ordinary cache retained");
        test.assertValueEqual(((CrystalBlockEntity) level.getBlockEntity(source)).exportContents(), contents, "long counts exact");
        test.assertValueEqual(((CrystalBlockEntity) level.getBlockEntity(second)).exportContents(), namedContents, "components exact");
        var segments = WujinzangStorage.segments(level, restored.activeMatch(), restored.getWujinzangVault());
        test.assertValueEqual(segments.stream().filter(segment -> segment.pos().equals(source)).findFirst().orElseThrow().group(), WujinzangStorage.GROUP_TYPED, "typed group restored at stable position");
        test.assertValueEqual(segments.stream().filter(segment -> segment.pos().equals(second)).findFirst().orElseThrow().group(), WujinzangStorage.GROUP_TOTAL, "total group restored at stable position");
        test.assertTrue(level.getBlockState(mixed).is(ModBlocks.RITUAL_STONES.get(2).get()), "mixed material exact");
        expectArgument(test, () -> RitualMigration.expand(player, anchor, record, targets, List.of(), stage -> {}));
        test.assertValueEqual(((CrystalBlockEntity) level.getBlockEntity(source)).totalCount(), 4_000_000_000L, "aggregate above int range survives and duplicate voucher never appends");
        var reloaded = reload(level);
        var completed = reloaded.record(token.id());
        test.assertTrue(completed.data().getBoolean("Compact"), "completed vault reloads as a compact receipt");
        test.assertValueEqual(restored.getPersistentData().getUUID("RitualMigrationId"), token.id(), "target core carries this transaction's receipt");
        test.assertFalse(reloaded.receiptBlocked(level, anchor, restored.getPersistentData()), "disk-loaded receipt still permits core access");
        var restoredCrystal = (CrystalBlockEntity) level.getBlockEntity(source);
        test.assertValueEqual(restoredCrystal.getPersistentData().getUUID("RitualMigrationId"), token.id(), "target crystal carries this transaction's receipt");
        test.assertFalse(reloaded.receiptBlocked(level, source, restoredCrystal.getPersistentData()), "disk-loaded receipt still permits crystal access");
        expectArgument(test, () -> RitualMigration.expand(player, anchor, completed, targets, List.of(), stage -> {}));
        test.assertValueEqual(restoredCrystal.exportContents(), contents, "replayed disk-loaded identity cannot duplicate vault contents");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void packingFailureRestoresSlotsAndDoesNotPublishDrops(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        var player = actor(test, core.getBlockPos());
        BlockPos anchor = core.getBlockPos();
        BlockPos pedestal = RitualPedestals.positions(core.activeMatch()).getFirst();
        ((RitualPedestalBlockEntity) level.getBlockEntity(pedestal)).setHeld(new ItemStack(Items.APPLE));
        try {
            RitualMigration.pack(player, core, stage -> { if (stage.equals("source_removed")) throw new IllegalStateException("injected failure"); });
            test.fail("injected failure was not observed");
        } catch (IllegalStateException expected) {
            test.assertTrue(level.getBlockEntity(anchor) instanceof RitualCoreBlockEntity, "core restored");
            test.assertTrue(((RitualPedestalBlockEntity) level.getBlockEntity(pedestal)).getHeld().is(Items.APPLE), "original slot restored");
            test.assertValueEqual(items(level, anchor, Items.APPLE), 0, "no uncommitted drop escaped");
            test.assertValueEqual(items(level, anchor, ModItems.PACKED_RITUAL_ITEM.get()), 0, "no uncommitted voucher escaped");
            test.assertFalse(RitualMigration.reserved(level, anchor), "confirmed rollback releases source");
        }
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void expansionFailureRestoresPackageAndObstacleWithoutDrops(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        var player = actor(test, core.getBlockPos());
        BlockPos anchor = core.getBlockPos();
        var token = RitualMigration.pack(player, core, stage -> {});
        var record = MigrationLedger.get(level).record(token.id());
        place(level, anchor, token);
        var targets = RitualMigration.expansionPlan(level, anchor, record);
        BlockPos obstacle = targets.keySet().stream().filter(pos -> !pos.equals(anchor)).findFirst().orElseThrow();
        level.setBlock(obstacle, Blocks.STONE.defaultBlockState(), 2 | 16 | 32);
        try {
            RitualMigration.expand(player, anchor, record, targets, List.of(obstacle), stage -> {
                if (stage.equals("target_written")) throw new IllegalStateException("injected failure");
            });
            test.fail("injected failure was not observed");
        } catch (IllegalStateException expected) {
            test.assertTrue(level.getBlockEntity(anchor) instanceof PackedRitualBlockEntity packed && token.equals(packed.token()), "same voucher restored");
            test.assertTrue(level.getBlockState(obstacle).is(Blocks.STONE), "obstacle restored");
            test.assertValueEqual(record.stage(), MigrationLedger.Stage.SEALED, "package remains retryable");
            test.assertValueEqual(items(level, anchor, Items.COBBLESTONE), 0, "obstacle drops not published on rollback");
        }
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void interruptedSourceAndTargetRemainLockedAfterLedgerReload(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        var player = actor(test, core.getBlockPos());
        BlockPos anchor = core.getBlockPos();
        try { RitualMigration.pack(player, core, stage -> { if (stage.equals("source_removed")) throw new Crash(); }); }
        catch (Crash expected) {}
        var record = MigrationLedger.get(level).records().stream().filter(value -> value.data().getLong("Source") == anchor.asLong()).findFirst().orElseThrow();
        var reloaded = reload(level);
        test.assertValueEqual(reloaded.record(record.id()).stage(), MigrationLedger.Stage.FROZEN, "interrupted packing is not a redeemable voucher");
        test.assertTrue(reloaded.blocked(level, anchor), "persistent source reservation gates access before any core scan");
        test.assertTrue(reloaded.record(record.id()).data().getCompound("SourceBefore").size() > 0, "original rollback evidence retained");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void interruptedTargetReceiptCannotBeAccessedOrReplayed(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        var player = actor(test, core.getBlockPos());
        BlockPos anchor = core.getBlockPos();
        BlockPos crystalPos = RitualPedestals.positions(core.activeMatch()).getFirst().above();
        ((CrystalBlockEntity) level.getBlockEntity(crystalPos)).restoreContentsExact(contents(level, new ItemStack(Items.DIAMOND), 100, "TYPED"));
        var token = RitualMigration.pack(player, core, stage -> {});
        var record = MigrationLedger.get(level).record(token.id());
        place(level, anchor, token);
        try {
            RitualMigration.expand(player, anchor, record, RitualMigration.expansionPlan(level, anchor, record), List.of(), stage -> {
                if (stage.equals("target_persisted")) throw new Crash();
            });
        } catch (Crash expected) {}
        test.assertTrue(((RitualCoreBlockEntity) level.getBlockEntity(anchor)).migrationBlocked(), "target core inaccessible before completion");
        test.assertTrue(((CrystalBlockEntity) level.getBlockEntity(crystalPos)).recoveryBlocked(), "actual crystal inaccessible before completion");
        test.assertTrue(level.getBlockEntity(crystalPos).getPersistentData().getUUID("RitualMigrationId").equals(token.id()), "target carries durable same-ID receipt");
        var reloaded = reload(level);
        test.assertValueEqual(reloaded.record(token.id()).stage(), MigrationLedger.Stage.FROZEN, "restart cannot replay uncertain target");
        test.assertTrue(reloaded.blocked(level, crystalPos), "target reservations restored");
        test.assertValueEqual(((CrystalBlockEntity) level.getBlockEntity(crystalPos)).totalCount(), 100L, "one physical inventory remains");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void vanillaContainerSlotsAreDroppedOnceAndProgressCleared(GameTestHelper test) {
        var id = ResourceLocation.parse("gensokyou:kanayamahiko_circle");
        var core = build(test, id, 2);
        var level = test.getLevel();
        var player = actor(test, core.getBlockPos());
        BlockPos anchor = core.getBlockPos();
        BlockPos furnacePos = core.activeMatch().keyedPositions().values().stream().flatMap(Collection::stream)
                .filter(pos -> level.getBlockEntity(pos) instanceof FurnaceBlockEntity).findFirst().orElseThrow();
        FurnaceBlockEntity furnace = (FurnaceBlockEntity) level.getBlockEntity(furnacePos);
        furnace.setItem(0, new ItemStack(Items.RAW_IRON, 3));
        CompoundTag furnaceData = furnace.saveWithFullMetadata(level.registryAccess());
        furnaceData.putInt("BurnTime", 120);
        furnaceData.putInt("CookTime", 50);
        furnace.loadWithComponents(furnaceData, level.registryAccess());
        test.assertTrue(RitualMigration.packingPlan(player, core).getBoolean("Risk"), "vanilla processing also requires confirmation");
        var token = RitualMigration.pack(player, core, stage -> {});
        test.assertValueEqual(items(level, anchor, Items.RAW_IRON), 3, "container content dropped once at source");
        place(level, anchor, token);
        var record = MigrationLedger.get(level).record(token.id());
        RitualMigration.expand(player, anchor, record, RitualMigration.expansionPlan(level, anchor, record), List.of(), stage -> {});
        FurnaceBlockEntity restored = (FurnaceBlockEntity) level.getBlockEntity(furnacePos);
        test.assertTrue(restored.isEmpty(), "restored furnace has no duplicate items");
        var restoredTag = restored.saveWithFullMetadata(level.registryAccess());
        test.assertValueEqual(restoredTag.getInt("BurnTime"), 0, "fuel progress discarded");
        test.assertValueEqual(restoredTag.getInt("CookTime"), 0, "cook progress discarded");
        test.assertValueEqual(items(level, anchor, Items.RAW_IRON), 3, "expansion does not repeat slot drops");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void missingSupportIsRejectedBeforeAnyWrites(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos flower = test.absolutePos(CORE);
        level.setBlock(flower.below(), Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
        expectArgument(test, () -> RitualMigration.checkSupport(level, Map.of(flower, Blocks.POPPY.defaultBlockState())));
        expectArgument(test, () -> RitualMigration.checkSupport(level, Map.of(flower, Blocks.SAND.defaultBlockState())));
        RitualMigration.checkSupport(level, Map.of(flower.below(), Blocks.DIRT.defaultBlockState(), flower, Blocks.POPPY.defaultBlockState()));
        test.assertTrue(level.getBlockState(flower).isAir(), "support preflight never edits the world");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void packageMiningAndPersistentRedstoneKeepIdentityAndStoppedState(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        var player = actor(test, core.getBlockPos());
        BlockPos anchor = core.getBlockPos();
        var token = RitualMigration.pack(player, core, stage -> {});
        place(level, anchor, token);
        var be = level.getBlockEntity(anchor);
        List<ItemStack> mined = Block.getDrops(level.getBlockState(anchor), level, anchor, be);
        test.assertValueEqual(mined.size(), 1, "mining drops one voucher");
        test.assertValueEqual(mined.getFirst().get(ModDataComponents.RITUAL_MIGRATION.get()), token, "mining keeps exact identity");
        level.setBlock(anchor.above(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 2 | 16 | 32);
        var record = MigrationLedger.get(level).record(token.id());
        RitualMigration.expand(player, anchor, record, RitualMigration.expansionPlan(level, anchor, record), List.of(), stage -> {});
        var restored = (RitualCoreBlockEntity) level.getBlockEntity(anchor);
        test.assertFalse(restored.isEnabled(), "continuous power does not start ritual");
        test.assertTrue(restored.wasPowered(), "edge detector initialized from destination power");
        level.updateNeighborsAt(anchor.above(), Blocks.REDSTONE_BLOCK);
        test.assertTrue(restored.wasPowered(), "repeated high-power notification is not a new edge");
        level.setBlock(anchor.above(), Blocks.AIR.defaultBlockState(), 3);
        test.assertFalse(restored.wasPowered(), "real falling edge is observed");
        level.setBlock(anchor.above(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        test.assertTrue(restored.wasPowered(), "later real rising edge is observed");
        test.assertFalse(restored.isEnabled(), "redstone never selects the independent migration button");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void dollDraftTasksProjectionAndFullInventoryAreSeparated(GameTestHelper test) {
        var core = build(test, ResourceLocation.parse("gensokyou:doll_orchestration_circle"), 3);
        var level = test.getLevel();
        var player = actor(test, core.getBlockPos());
        BlockPos anchor = core.getBlockPos();
        BlockPos stand = RitualPedestals.positions(core.activeMatch()).getFirst();
        ItemStack doll = new ItemStack(ModItems.DOLL.get());
        com.bitsson.gensokyou.item.DollInventory.EMPTY.with(0, new ItemStack(Items.DIAMOND, 17)).save(doll);
        ((RitualPedestalBlockEntity) level.getBlockEntity(stand)).setHeld(doll);
        var state = (com.bitsson.gensokyou.ritual.doll.DollWorkshopState) core.behaviorState();
        String draft = "{\"version\":1,\"name\":\"migration\",\"steps\":[{\"op\":\"wait\",\"ticks\":100}]}";
        state.submit(player, core, 0, draft, true);
        test.assertTrue(state.hasMigrationWork(), "queued work requires interruption");
        com.bitsson.gensokyou.ritual.doll.DollFlights.approach(level, anchor, stand,
                com.bitsson.gensokyou.item.DollItem.uuid(doll), com.bitsson.gensokyou.item.DollItem.appearanceSeed(doll), stand.east());
        test.assertTrue(((RitualPedestalBlockEntity) level.getBlockEntity(stand)).isDollWorking(), "projection lease established");
        player.containerMenu = new com.bitsson.gensokyou.menu.RitualCoreMenu(33, player.getInventory(), anchor);
        RitualMigration.request(player, anchor);
        RitualMigration.confirm(player, anchor, UUID.randomUUID(), false);
        test.assertTrue(state.hasMigrationWork(), "cancel leaves tasks unchanged");
        test.assertTrue(((RitualPedestalBlockEntity) level.getBlockEntity(stand)).isDollWorking(), "cancel leaves projection unchanged");
        var token = RitualMigration.pack(player, core, stage -> {});
        test.assertValueEqual(items(level, anchor, ModItems.DOLL.get()), 1, "exactly one real doll item drops");
        var dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(anchor).inflate(3), entity -> entity.getItem().is(ModItems.DOLL.get())).getFirst().getItem();
        test.assertValueEqual(com.bitsson.gensokyou.item.DollInventory.load(dropped).get(0).getCount(), 17, "full carried inventory retained");
        test.assertTrue(level.getEntitiesOfClass(com.bitsson.gensokyou.entity.AliceDollEntity.class, new AABB(stand).inflate(8)).isEmpty(), "projection recalled");
        place(level, anchor, token);
        var record = MigrationLedger.get(level).record(token.id());
        RitualMigration.expand(player, anchor, record, RitualMigration.expansionPlan(level, anchor, record), List.of(), stage -> {});
        var restored = (RitualCoreBlockEntity) level.getBlockEntity(anchor);
        var restoredState = (com.bitsson.gensokyou.ritual.doll.DollWorkshopState) restored.behaviorState();
        test.assertValueEqual(restoredState.draft(), draft, "program draft preserved");
        test.assertTrue(restoredState.tasks().isEmpty(), "paid or queued jobs never migrate");
        test.assertFalse(restored.isEnabled(), "workshop stays stopped");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void investedCraftFlightsAreNotRefundedByMigration(GameTestHelper test) {
        var core = build(test, RitualBehaviors.ZAOHUA, 0);
        var level = test.getLevel();
        var player = actor(test, core.getBlockPos());
        BlockPos anchor = core.getBlockPos();
        var session = (CraftSession) core.behaviorState();
        long generation = session.begin(ResourceLocation.parse("gensokyou:test_migration"), 100);
        var flight = new com.bitsson.gensokyou.entity.ZaohuaFlightItem(level, anchor, 0, 1, anchor,
                generation, 200, level.getGameTime(), new ItemStack(Items.GOLD_INGOT, 5));
        level.addFreshEntity(flight);
        session.enterFlight(List.of(flight.getId()));
        test.assertTrue(RitualMigration.packingPlan(player, core).getBoolean("Risk"), "flight session is risky even if enabled flag is false");
        var token = RitualMigration.pack(player, core, stage -> {});
        test.assertTrue(flight.isRemoved(), "invested flight is consumed after source commit");
        test.assertValueEqual(items(level, anchor, Items.GOLD_INGOT), 0, "spent inputs are not emergency-refunded");
        var ledger = reload(level);
        test.assertValueEqual(ledger.flightDisposition(flight.getUUID()), 2, "late-loaded flight is permanently prevented from refunding");
        test.assertFalse(ledger.record(token.id()).data().getList("SourceFlights", Tag.TAG_COMPOUND).isEmpty(), "flight evidence retained for interrupted recovery");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void bannerPatternsSurviveRealMigration(GameTestHelper test) {
        var core = build(test, ResourceLocation.parse("gensokyou:chinkon_hanshou_circle"), 2);
        var level = test.getLevel();
        var player = actor(test, core.getBlockPos());
        BlockPos anchor = core.getBlockPos();
        BlockPos bannerPos = core.activeMatch().keyedPositions().values().stream().flatMap(Collection::stream)
                .filter(pos -> level.getBlockEntity(pos) instanceof BannerBlockEntity).findFirst().orElseThrow();
        var banner = (BannerBlockEntity) level.getBlockEntity(bannerPos);
        CompoundTag raw = banner.saveWithFullMetadata(level.registryAccess());
        CompoundTag stripe = new CompoundTag();
        stripe.putString("pattern", "minecraft:stripe_bottom");
        stripe.putString("color", "blue");
        ListTag patterns = new ListTag();
        patterns.add(stripe);
        raw.put("patterns", patterns);
        banner.loadWithComponents(raw, level.registryAccess());
        Tag expected = banner.saveWithFullMetadata(level.registryAccess()).get("patterns");
        test.assertTrue(expected != null, "fixture has a real banner pattern");
        var token = RitualMigration.pack(player, core, stage -> {});
        place(level, anchor, token);
        var record = MigrationLedger.get(level).record(token.id());
        RitualMigration.expand(player, anchor, record, RitualMigration.expansionPlan(level, anchor, record), List.of(), stage -> {});
        test.assertValueEqual(level.getBlockEntity(bannerPos).saveWithFullMetadata(level.registryAccess()).get("patterns"), expected, "banner decorations retained");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void decoratedPotKeepsSherdsButDropsContainerContent(GameTestHelper test) {
        var core = build(test, ResourceLocation.parse("gensokyou:tsukumogami_no_tsuka"), 0);
        var level = test.getLevel();
        var player = actor(test, core.getBlockPos());
        BlockPos anchor = core.getBlockPos();
        BlockPos potPos = core.activeMatch().keyedPositions().values().stream().flatMap(Collection::stream)
                .filter(pos -> level.getBlockEntity(pos) instanceof DecoratedPotBlockEntity).findFirst().orElseThrow();
        var pot = (DecoratedPotBlockEntity) level.getBlockEntity(potPos);
        var raw = pot.saveWithFullMetadata(level.registryAccess());
        ListTag sherds = new ListTag();
        for (int i = 0; i < 4; i++) sherds.add(StringTag.valueOf("minecraft:archer_pottery_sherd"));
        raw.put("sherds", sherds);
        pot.loadWithComponents(raw, level.registryAccess());
        pot.setTheItem(new ItemStack(Items.EMERALD, 7));
        var expected = pot.getDecorations();
        var token = RitualMigration.pack(player, core, stage -> {});
        test.assertValueEqual(items(level, anchor, Items.EMERALD), 7, "pot contents drop at source");
        place(level, anchor, token);
        var record = MigrationLedger.get(level).record(token.id());
        RitualMigration.expand(player, anchor, record, RitualMigration.expansionPlan(level, anchor, record), List.of(), stage -> {});
        var restored = (DecoratedPotBlockEntity) level.getBlockEntity(potPos);
        test.assertValueEqual(restored.getDecorations(), expected, "sherds retained");
        test.assertTrue(restored.getTheItem().isEmpty(), "pot does not duplicate its original inventory");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void airConstraintIsPartOfObstacleConfirmation(GameTestHelper test) {
        var core = build(test, RitualBehaviors.RESONANCE, 2);
        var level = test.getLevel();
        var player = actor(test, core.getBlockPos());
        BlockPos anchor = core.getBlockPos();
        var token = RitualMigration.pack(player, core, stage -> {});
        var record = MigrationLedger.get(level).record(token.id());
        var targets = RitualMigration.expansionPlan(level, anchor, record);
        BlockPos air = targets.entrySet().stream().filter(entry -> entry.getValue().isAir()).findFirst().orElseThrow().getKey();
        place(level, anchor, token);
        level.setBlock(air, Blocks.DIRT.defaultBlockState(), 2 | 16 | 32);
        RitualMigration.use(player, anchor, token);
        test.assertTrue(level.getBlockState(air).is(Blocks.DIRT), "first click reports occupied AIR cell");
        RitualMigration.use(player, anchor, token);
        test.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "confirmation clears AIR constraint and forms whole ritual");
        test.assertTrue(level.getBlockState(air).isAir(), "required air cell cleared");
        test.assertValueEqual(items(level, anchor, Items.DIRT), 1, "air-cell obstacle drops once");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void unauthorizedOrProtectedPackingNeverMutatesSource(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        BlockPos anchor = core.getBlockPos();
        var player = actor(test, anchor);
        var plan = RitualMigration.packingPlan(player, core);
        CompoundTag before = plan.getCompound("SourceBefore");
        int records = MigrationLedger.get(level).records().size();
        RitualMigration.request(player, anchor);
        test.assertValueEqual(MigrationLedger.get(level).records().size(), records, "request without matching menu is rejected");
        player.getAbilities().mayBuild = false;
        expectReason(test, "permission", () -> RitualMigration.packingPlan(player, core));
        player.getAbilities().mayBuild = true;
        player.setPos(anchor.getX() + 20, anchor.getY(), anchor.getZ());
        expectReason(test, "permission", () -> RitualMigration.packingPlan(player, core));
        player.setPos(anchor.getX() + .5, anchor.getY() + 1, anchor.getZ() + 2);
        BlockPos denied = RitualPedestals.positions(core.activeMatch()).getFirst();
        java.util.function.Consumer<BlockEvent.BreakEvent> protection = event -> {
            if (event.getPos().equals(denied)) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, protection);
        try { expectReason(test, "permission", () -> RitualMigration.pack(player, core, stage -> {})); }
        finally { NeoForge.EVENT_BUS.unregister(protection); }
        var positions = before.getAllKeys().stream().map(key -> BlockPos.of(Long.parseLong(key))).toList();
        test.assertValueEqual(MigrationContents.snapshot(level, positions), before, "denial leaves all materials and BE data intact");
        test.assertValueEqual(MigrationLedger.get(level).records().size(), records, "no reservation is created before preflight succeeds");
        test.assertValueEqual(items(level, anchor, ModItems.PACKED_RITUAL_ITEM.get()), 0, "no voucher escapes a rejected request");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void protectedPlacementAndObstacleBreakKeepVoucherRetryable(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        BlockPos anchor = core.getBlockPos();
        var player = actor(test, anchor);
        var token = RitualMigration.pack(player, core, stage -> {});
        var record = MigrationLedger.get(level).record(token.id());
        place(level, anchor, token);
        var targets = RitualMigration.expansionPlan(level, anchor, record);
        BlockPos denied = targets.keySet().stream().filter(pos -> !pos.equals(anchor)).findFirst().orElseThrow();
        CompoundTag before = MigrationContents.snapshot(level, targets.keySet());
        java.util.function.Consumer<BlockEvent.EntityPlaceEvent> placeProtection = event -> {
            if (event.getPos().equals(denied)) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, placeProtection);
        try { RitualMigration.use(player, anchor, token); }
        finally { NeoForge.EVENT_BUS.unregister(placeProtection); }
        test.assertValueEqual(MigrationContents.snapshot(level, targets.keySet()), before, "one denied placement prevents all writes");
        level.setBlock(denied, Blocks.DIRT.defaultBlockState(), 2 | 16 | 32);
        java.util.function.Consumer<BlockEvent.BreakEvent> breakProtection = event -> {
            if (event.getPos().equals(denied)) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, breakProtection);
        try {
            RitualMigration.use(player, anchor, token);
            RitualMigration.use(player, anchor, token);
        } finally { NeoForge.EVENT_BUS.unregister(breakProtection); }
        test.assertTrue(level.getBlockState(denied).is(Blocks.DIRT), "repeated use cannot override protected obstacle");
        test.assertValueEqual(record.stage(), MigrationLedger.Stage.SEALED, "protected expansion keeps the voucher usable");
        test.assertValueEqual(((PackedRitualBlockEntity) level.getBlockEntity(anchor)).token(), token, "same voucher remains in place");
        test.assertValueEqual(items(level, anchor, Items.DIRT), 0, "denied obstacle never drops");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void sealedVoucherAndCompletedReceiptsSurviveDiskReconstruction(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        BlockPos anchor = core.getBlockPos();
        BlockPos crystalPos = RitualPedestals.positions(core.activeMatch()).getFirst().above();
        ItemStack named = new ItemStack(Items.DIAMOND_SWORD);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("persisted migration inventory"));
        CompoundTag expected = contents(level, named, 3, "TOTAL");
        test.assertTrue(((CrystalBlockEntity) level.getBlockEntity(crystalPos)).restoreContentsExact(expected), "fixture inventory");
        var player = actor(test, anchor);
        var token = RitualMigration.pack(player, core, stage -> {});
        test.assertValueEqual(reload(level).record(token.id()).stage(), MigrationLedger.Stage.SEALED, "sealed record is read from disk");
        place(level, anchor, token);
        CompoundTag previewBeforeReload = ((PackedRitualBlockEntity) level.getBlockEntity(anchor)).getUpdateTag(level.registryAccess()).getCompound("Preview");
        test.assertFalse(previewBeforeReload.isEmpty(), "placed package immediately provides preview geometry");
        RitualMigration.persistWorld(level, MigrationContents.snapshot(level, List.of(anchor)));
        reloadSavedBlockEntities(level, List.of(anchor));
        var packed = (PackedRitualBlockEntity) level.getBlockEntity(anchor);
        test.assertValueEqual(packed.token(), token, "placed package reconstructs its voucher from chunk NBT");
        test.assertValueEqual(packed.getUpdateTag(level.registryAccess()).getCompound("Preview"), previewBeforeReload, "chunk tracking after reload regenerates the same preview");
        RitualMigration.use(player, anchor, packed.token());
        var ledger = reload(level);
        var completed = ledger.record(token.id());
        test.assertValueEqual(completed.stage(), MigrationLedger.Stage.COMPLETED, "consumption tombstone is read from disk");
        var positions = completed.data().getCompound("TargetAfter").getAllKeys().stream().map(key -> BlockPos.of(Long.parseLong(key))).toList();
        reloadSavedBlockEntities(level, positions);
        var restored = (RitualCoreBlockEntity) level.getBlockEntity(anchor);
        tick(restored);
        var crystal = (CrystalBlockEntity) level.getBlockEntity(crystalPos);
        test.assertValueEqual(crystal.exportContents(), expected, "actual saved crystal keeps every component and count");
        test.assertTrue(crystal.ownedBy(level.dimension().location().toString(), anchor), "saved owner survives reconstruction");
        test.assertFalse(restored.migrationBlocked(), "completed core receipt reopens access after reconstruction");
        test.assertFalse(crystal.recoveryBlocked(), "completed crystal receipt reopens access after reconstruction");
        RitualMigration.use(player, anchor, token);
        test.assertValueEqual(crystal.exportContents(), expected, "duplicate voucher cannot replay after ledger and BE reconstruction");
        BlockPos copiedPackage = anchor.above(5);
        place(level, copiedPackage, token);
        test.assertFalse(((PackedRitualBlockEntity) level.getBlockEntity(copiedPackage)).getUpdateTag(level.registryAccess()).contains("Preview"), "consumed voucher never advertises a restorable preview");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void incompatibleTemplateOrCapacityNeverConsumesVoucher(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        BlockPos anchor = core.getBlockPos();
        BlockPos crystalPos = RitualPedestals.positions(core.activeMatch()).getFirst().above();
        test.assertTrue(((CrystalBlockEntity) level.getBlockEntity(crystalPos)).restoreContentsExact(contents(level, new ItemStack(Items.DIAMOND), 100, "TYPED")), "fixture inventory");
        var player = actor(test, anchor);
        var token = RitualMigration.pack(player, core, stage -> {});
        var record = MigrationLedger.get(level).record(token.id());
        place(level, anchor, token);
        var targets = RitualMigration.expansionPlan(level, anchor, record);
        CompoundTag before = MigrationContents.snapshot(level, targets.keySet());
        CompoundTag structure = record.data().getCompound("Structure");
        String fingerprint = structure.getString("Fingerprint");
        structure.putString("Fingerprint", "incompatible-template");
        try {
            expectReason(test, "template_changed", () -> RitualMigration.expansionPlan(level, anchor, record));
            RitualMigration.use(player, anchor, token);
        } finally { structure.putString("Fingerprint", fingerprint); }
        CompoundTag crystalConfig = record.data().getCompound("Cells").getCompound(Long.toString(crystalPos.subtract(anchor).asLong())).getCompound("Config");
        CompoundTag original = crystalConfig.getCompound("CrystalContents").copy();
        crystalConfig.getCompound("CrystalContents").getList("Entries", Tag.TAG_COMPOUND).getCompound(0).putLong("Count", Long.MAX_VALUE);
        try {
            expectReason(test, "capacity", () -> RitualMigration.expansionPlan(level, anchor, record));
            RitualMigration.use(player, anchor, token);
        } finally { crystalConfig.put("CrystalContents", original); }
        test.assertValueEqual(record.stage(), MigrationLedger.Stage.SEALED, "incompatible template or capacity never consumes voucher");
        test.assertValueEqual(MigrationContents.snapshot(level, targets.keySet()), before, "rejected expansion never starts partial writes");
        test.assertValueEqual(crystalConfig.getCompound("CrystalContents"), original, "original inventory evidence remains complete");
        test.assertValueEqual(items(level, anchor, Items.DIAMOND), 0, "rejected inventory never becomes drops");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void placedPackageSyncsOnlyExactGeometryAndMarksCrystalOccupancy(GameTestHelper test) {
        var core = build(test, RitualBehaviors.WUJINZANG, 0);
        var level = test.getLevel();
        BlockPos anchor = core.getBlockPos();
        BlockPos crystalPos = RitualPedestals.positions(core.activeMatch()).getFirst().above();
        ItemStack secret = new ItemStack(Items.DIAMOND_SWORD);
        secret.set(DataComponents.CUSTOM_NAME, Component.literal("private vault inventory must not be synchronized"));
        test.assertTrue(((CrystalBlockEntity) level.getBlockEntity(crystalPos)).restoreContentsExact(contents(level, secret, 7, "TOTAL")), "fixture inventory");
        var player = actor(test, anchor);
        var token = RitualMigration.pack(player, core, stage -> {});
        var record = MigrationLedger.get(level).record(token.id());
        place(level, anchor, token);
        var packed = (PackedRitualBlockEntity) level.getBlockEntity(anchor);
        var targets = RitualMigration.expansionPlan(level, anchor, record);
        var update = packed.getUpdateTag(level.registryAccess());
        test.assertValueEqual(update.getAllKeys(), Set.of("Token", "Preview"), "update contains only identity and render geometry");
        test.assertTrue(packed.getUpdatePacket() != null, "placement has a BE update packet");
        test.assertFalse(update.toString().contains("private vault inventory"), "inventory components never enter render synchronization");
        test.assertFalse(packed.saveWithFullMetadata(level.registryAccess()).contains("Preview"), "derived render layout is not added to persisted package data");
        var clientCopy = new PackedRitualBlockEntity(anchor, packed.getBlockState());
        clientCopy.loadWithComponents(update, level.registryAccess());
        test.assertValueEqual(clientCopy.preview().size(), targets.size(), "full target geometry is decoded");
        targets.forEach((pos, state) -> test.assertValueEqual(clientCopy.preview().get(pos.subtract(anchor)), state, "exact target material and orientation"));
        test.assertTrue(clientCopy.preview().containsKey(crystalPos.subtract(anchor)), "generated crystal position is part of preview");
        level.setBlock(crystalPos, Blocks.DIRT.defaultBlockState(), 2 | 16 | 32);
        var occupied = MigrationPreview.classify(anchor, clientCopy.preview(), level::getBlockState, level::hasChunkAt);
        test.assertTrue(occupied.conflicts().stream().anyMatch(cell -> cell.pos().equals(crystalPos)), "crystal occupancy is red before any right click");
        test.assertFalse(occupied.conflicts().stream().anyMatch(cell -> cell.pos().equals(anchor)), "own package is never an obstacle");
        level.setBlock(crystalPos, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
        test.assertTrue(MigrationPreview.classify(anchor, clientCopy.preview(), level::getBlockState, level::hasChunkAt).conflicts().isEmpty(), "removing obstacle immediately clears red classification without another packet");
        packed.setToken(new MigrationToken(UUID.randomUUID(), token.pattern(), token.level()));
        test.assertFalse(packed.getUpdateTag(level.registryAccess()).contains("Preview"), "unknown voucher has no misleading preview");
        packed.setToken(token);
        test.assertValueEqual(record.stage(), MigrationLedger.Stage.SEALED, "render synchronization never consumes or reserves voucher");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void previewMarksAirAndSameMaterialWithoutConfirmingExpansion(GameTestHelper test) {
        var core = build(test, RitualBehaviors.RESONANCE, 2);
        var level = test.getLevel();
        BlockPos anchor = core.getBlockPos();
        var player = actor(test, anchor);
        var token = RitualMigration.pack(player, core, stage -> {});
        var record = MigrationLedger.get(level).record(token.id());
        place(level, anchor, token);
        var targets = RitualMigration.expansionPlan(level, anchor, record);
        var preview = MigrationPreview.decode(((PackedRitualBlockEntity) level.getBlockEntity(anchor)).getUpdateTag(level.registryAccess()).getCompound("Preview"));
        BlockPos air = targets.entrySet().stream().filter(entry -> entry.getValue().isAir()).findFirst().orElseThrow().getKey();
        BlockPos solid = targets.entrySet().stream().filter(entry -> !entry.getKey().equals(anchor) && !entry.getValue().isAir() && !entry.getValue().hasBlockEntity()).findFirst().orElseThrow().getKey();
        level.setBlock(air, Blocks.DIRT.defaultBlockState(), 2 | 16 | 32);
        level.setBlock(solid, targets.get(solid), 2 | 16 | 32);
        var classification = MigrationPreview.classify(anchor, preview, level::getBlockState, level::hasChunkAt);
        test.assertTrue(classification.conflicts().stream().anyMatch(cell -> cell.pos().equals(air)), "occupied AIR cell is immediately red");
        test.assertTrue(classification.conflicts().stream().anyMatch(cell -> cell.pos().equals(solid)), "matching material is still an occupied expansion cell");
        RitualMigration.use(player, anchor, token);
        test.assertValueEqual(record.stage(), MigrationLedger.Stage.SEALED, "preview has not pre-confirmed the first right click");
        test.assertTrue(level.getBlockState(air).is(Blocks.DIRT), "first click leaves the previewed obstacle intact");
        test.assertValueEqual(items(level, anchor, Items.DIRT), 0, "projection never publishes obstacle drops");
        test.succeed();
    }

    private static void reloadSavedBlockEntities(ServerLevel level, Collection<BlockPos> positions) {
        Map<ChunkPos, CompoundTag> chunks = new HashMap<>();
        for (BlockPos pos : positions) {
            CompoundTag chunk = chunks.computeIfAbsent(new ChunkPos(pos), key -> level.getChunkSource().chunkMap.read(key).join().orElseThrow());
            for (Tag value : chunk.getList("block_entities", Tag.TAG_COMPOUND)) {
                CompoundTag saved = (CompoundTag) value;
                if (saved.getInt("x") != pos.getX() || saved.getInt("y") != pos.getY() || saved.getInt("z") != pos.getZ()) continue;
                var be = BlockEntity.loadStatic(pos, level.getBlockState(pos), saved.copy(), level.registryAccess());
                if (be == null) throw new IllegalStateException("Cannot reconstruct saved block entity at " + pos);
                level.removeBlockEntity(pos);
                level.setBlockEntity(be);
            }
        }
    }

    private static RitualCoreBlockEntity build(GameTestHelper test, ResourceLocation id, int tier) {
        var level = test.getLevel();
        var anchor = test.absolutePos(CORE);
        var pattern = RitualPatternLoader.byId(id).orElseThrow();
        // Deliberately load the fixture; production preflight itself must never load chunks.
        for (var slice : pattern.levels()) for (var entry : slice.blocks()) {
            for (int rotation = 0; rotation < 4; rotation++) {
                var pos = anchor.offset(MigrationStructure.orient(new BlockPos(entry.x(), entry.y(), entry.z()), rotation));
                level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
            }
        }
        for (var entry : RitualBuilderPlacement.sliceFor(pattern, tier).blocks()) {
            var state = RitualBuilderPlacement.resolveState(pattern, entry, tier);
            if (state != null) level.setBlock(anchor.offset(entry.x(), entry.y(), entry.z()), state, 2 | 16 | 32);
        }
        var core = (RitualCoreBlockEntity) level.getBlockEntity(anchor);
        tick(core);
        test.assertTrue(core.activeMatch() != null && core.activeMatch().patternId().equals(id), "fixture forms requested real ritual");
        test.assertValueEqual(core.activeMatch().level(), tier, "fixture tier");
        return core;
    }

    private static ServerPlayer actor(GameTestHelper test, BlockPos anchor) {
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(test.getLevel(),
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), "migration-test"));
        player.getAbilities().mayBuild = true;
        player.setPos(anchor.getX() + .5, anchor.getY() + 1, anchor.getZ() + 2);
        return player;
    }

    private static void place(ServerLevel level, BlockPos anchor, MigrationToken token) {
        level.setBlock(anchor, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), 2 | 16 | 32);
        ((PackedRitualBlockEntity) level.getBlockEntity(anchor)).setToken(token);
    }

    private static CompoundTag contents(ServerLevel level, ItemStack stack, long count, String mode) {
        CompoundTag contents = new CompoundTag();
        contents.putString("Mode", mode);
        CompoundTag entry = new CompoundTag();
        entry.put("Item", stack.save(level.registryAccess()));
        entry.putLong("Count", count);
        ListTag entries = new ListTag();
        entries.add(entry);
        contents.put("Entries", entries);
        return contents;
    }

    private static int items(ServerLevel level, BlockPos anchor, Item item) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(anchor).inflate(3), entity -> entity.getItem().is(item))
                .stream().mapToInt(entity -> entity.getItem().getCount()).sum();
    }

    private static void tick(RitualCoreBlockEntity core) {
        for (int i = 0; i < 20; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }

    private static MigrationLedger reload(ServerLevel level) {
        try {
            var path = level.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(MigrationLedger.FILE_ID + ".dat");
            var ledger = MigrationLedger.load(NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap()).getCompound("data"), level.registryAccess());
            level.getServer().overworld().getDataStorage().set(MigrationLedger.FILE_ID, ledger);
            return ledger;
        } catch (java.io.IOException failure) { throw new IllegalStateException(failure); }
    }

    private static void expectArgument(GameTestHelper test, Runnable action) {
        try { action.run(); test.fail("expected preflight rejection"); }
        catch (IllegalArgumentException expected) {}
    }

    private static void expectReason(GameTestHelper test, String reason, Runnable action) {
        try { action.run(); test.fail("expected rejection: " + reason); }
        catch (IllegalArgumentException expected) { test.assertValueEqual(expected.getMessage(), reason, "preflight rejection reason"); }
    }

    private static final class Crash extends Error {}
}
