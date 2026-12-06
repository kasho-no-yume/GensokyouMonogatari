package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.CrystalBlock;
import com.bitsson.gensokyou.block.entity.CrystalBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.menu.CrystalStorageMenu;
import com.bitsson.gensokyou.menu.WujinzangTerminalMenu;
import com.bitsson.gensokyou.config.GensokyouServerConfig;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.*;
import java.nio.file.Files;
import java.nio.file.Path;

@GameTestHolder("gensokyou_wujinzang")
@PrefixGameTestTemplate(false)
public final class WujinzangGameTests {
    private static final String TEMPLATE = "test/wujinzang";
    private static final BlockPos CORE = new BlockPos(40, 8, 40);
    private WujinzangGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void recoveryReceiptsAndInterruptedWrites(GameTestHelper test) {
        var level = test.getLevel();
        test.setBlock(CORE, ModBlocks.WUJINZANG_VAULT.get());
        var core = (RitualCoreBlockEntity) level.getBlockEntity(test.absolutePos(CORE));
        var ledger = WujinzangRecovery.get(level);
        BlockPos target = core.getBlockPos().east(2);
        CompoundTag raw = contents(level, new ItemStack(Items.DIAMOND), 128, "TYPED");
        raw.putString("SourceDim", level.dimension().location().toString());
        raw.putLong("SourcePos", target.asLong());
        CompoundTag vault = orphanVault(raw);
        CompoundTag oldSource = vault.copy();
        interrupt(() -> ledger.preserve(level, core, vault, stage -> failAt(stage, "preserved")));
        test.assertTrue(vault.contains("Orp"), "source remains when interrupted after ledger takeover");
        var preservedLedger = reloadLedger(level);
        test.assertTrue(preservedLedger.preserve(level, core, vault), "repeated takeover after disk reload is idempotent");
        var record = preservedLedger.unresolved(level, core.getBlockPos()).getFirst();
        test.assertValueEqual(preservedLedger.unresolved(level, core.getBlockPos()).size(), 1, "only one identity exists");
        interrupt(() -> preservedLedger.recover(level, record.id, stage -> failAt(stage, "target_persisted")));
        var crystal = crystal(level, target);
        test.assertTrue(crystal.recoveryBlocked(), "persisted target stays locked until durable completion");
        test.assertValueEqual(crystal.itemHandler().getSlots(), 0, "direct handler cannot access pending inventory");
        // Reconstruct both independently persisted objects at the interrupted boundary.
        var restoredLedger = reloadLedger(level);
        var restoredTarget = reloadPersistedCrystal(level, crystal);
        restoredLedger.recover(level, record.id, stage -> {});
        test.assertValueEqual(restoredLedger.record(record.id).status, WujinzangRecovery.Status.COMPLETED, "receipt resumes completion without appending");
        test.assertFalse(restoredTarget.recoveryBlocked(), "completed target becomes accessible");
        test.assertValueEqual(restoredTarget.totalCount(), 128L, "resume does not duplicate inventory");
        restoredTarget.itemHandler().extractItem(0, 64, false);
        restoredTarget.itemHandler().extractItem(0, 64, false);
        test.assertValueEqual(restoredTarget.totalCount(), 0L, "restored inventory can be consumed normally");
        restoredLedger.preserve(level, core, oldSource);
        restoredLedger.recoverSource(level, core.getBlockPos());
        test.assertValueEqual(restoredTarget.totalCount(), 0L, "empty target plus old source cannot replay completed inventory");
        test.assertTrue(record.id.equals(restoredTarget.recoveryReceipt()), "empty target retains its receipt");

        BlockPos second = target.south(2);
        raw.putLong("SourcePos", second.asLong());
        restoredLedger.preserve(level, core, orphanVault(raw));
        var pending = restoredLedger.unresolved(level, core.getBlockPos()).getFirst();
        interrupt(() -> restoredLedger.recover(level, pending.id, stage -> failAt(stage, "reserved")));
        var reservedLedger = reloadLedger(level);
        reservedLedger.recover(level, pending.id, stage -> {});
        test.assertValueEqual(reservedLedger.record(pending.id).status, WujinzangRecovery.Status.FROZEN, "missing receipt after reservation freezes instead of replaying");
        test.assertTrue(level.getBlockState(second).isAir(), "uncertain empty target is not populated automatically");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void ticketsAreOwnedAndDoNotRemoveGlobalLoads(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        test.setBlock(CORE, ModBlocks.WUJINZANG_VAULT.get());
        test.setBlock(CORE.east(), ModBlocks.WUJINZANG_VAULT.get());
        var a = (RitualCoreBlockEntity) level.getBlockEntity(test.absolutePos(CORE));
        var b = (RitualCoreBlockEntity) level.getBlockEntity(test.absolutePos(CORE.east()));
        ChunkPos chunk = new ChunkPos(a.getBlockPos());
        boolean alreadyGlobal = level.getForcedChunks().contains(chunk.toLong());
        level.setChunkForced(chunk.x, chunk.z, true);
        try {
            WujinzangTickets.update(a, level, Set.of(chunk.toLong()));
            WujinzangTickets.update(b, level, Set.of(chunk.toLong()));
            WujinzangTickets.release(a, level, new long[0]);
            test.assertFalse(WujinzangTickets.CONTROLLER.forceChunk(level, b.getBlockPos(), chunk.x, chunk.z, true, true), "B already retains its own ticket after A exits");
            test.assertTrue(level.getForcedChunks().contains(chunk.toLong()), "global force remains");
            WujinzangTickets.release(b, level, new long[0]);
            test.assertTrue(level.getForcedChunks().contains(chunk.toLong()), "last owned ticket release does not remove forceload");
        } finally {
            WujinzangTickets.release(a, level, new long[0]);
            WujinzangTickets.release(b, level, new long[0]);
            if (!alreadyGlobal) level.setChunkForced(chunk.x, chunk.z, false);
        }
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void reloadConflictStopsBeforeRunningAndRequiresStart(GameTestHelper test) {
        var core = build(test, 0);
        ServerLevel level = test.getLevel();
        List<BlockPos> positions = RitualPedestals.positions(core.activeMatch()).stream().map(BlockPos::above).toList();
        CrystalBlockEntity retained = crystal(level, positions.getFirst());
        retained.insert(new ItemStack(Items.EMERALD, 11));
        core.receive(10000);
        core.setEnabled(true);
        CompoundTag saved = core.saveWithFullMetadata(level.registryAccess());
        BlockPos blocked = positions.getLast();
        level.setBlock(blocked, Blocks.STONE.defaultBlockState(), 3);
        var reloaded = reloadCore(level, core, saved);
        long before = reloaded.getStored();
        tick(reloaded);
        test.assertFalse(reloaded.isEnabled(), "enabled save cannot bypass reload validation");
        test.assertValueEqual(reloaded.getStored(), before, "conflict stops before running drain");
        test.assertTrue(retained.hasOwner(), "confirmed crystal stays bound");
        test.assertTrue(retained.getBlockState().getValue(CrystalBlock.CONCEALED), "confirmed crystal is hidden after stop");
        test.assertTrue(level.getBlockState(blocked).is(Blocks.STONE), "ordinary obstacle is not overwritten");
        test.assertValueEqual(WujinzangStorage.blockedCount(level, reloaded.activeMatch()), 1, "conflict is reported");
        test.assertTrue(new WujinzangBehavior().onStart(level, reloaded.getBlockPos(), reloaded.activeMatch(), reloaded, null)
                == net.minecraft.world.InteractionResult.FAIL, "start refuses conflict without requiring a player");
        level.removeBlock(blocked, false);
        tick(reloaded);
        test.assertFalse(reloaded.isEnabled(), "clearing obstacle does not restart");
        test.assertTrue(new WujinzangBehavior().onStart(level, reloaded.getBlockPos(), reloaded.activeMatch(), reloaded, null)
                == net.minecraft.world.InteractionResult.SUCCESS, "explicit start revalidates all positions");
        reloaded.setEnabled(true);
        tick(reloaded);
        test.assertTrue(reloaded.isEnabled(), "manual start resumes after validation");
        test.assertFalse(retained.getBlockState().getValue(CrystalBlock.CONCEALED), "manual start reveals confirmed crystals");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void unloadReloadAndMenusRespectCurrentCustody(GameTestHelper test) {
        var core = build(test, 0);
        ServerLevel level = test.getLevel();
        BlockPos position = RitualPedestals.positions(core.activeMatch()).getFirst().above();
        var crystal = crystal(level, position);
        crystal.insert(new ItemStack(Items.DIAMOND, 12));
        var proxy = new WujinzangStorage.ProxyHandler(core);
        var player = test.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        player.setPos(position.getX() + 0.5, position.getY() + 0.5, position.getZ() + 0.5);
        var standaloneMenu = new CrystalStorageMenu(1, player.getInventory(), position);
        test.assertFalse(standaloneMenu.stillValid(player), "bound crystal rejects independent menu");
        test.assertTrue(level.getCapability(Capabilities.ItemHandler.BLOCK, position, null) == null, "bound crystal has no direct capability");
        CompoundTag saved = core.saveWithFullMetadata(level.registryAccess());
        core.setRemoved();
        test.assertTrue(crystal.hasOwner(), "BE unload does not detach custody");
        test.assertValueEqual(crystal.totalCount(), 12L, "unload preserves contents");
        test.assertValueEqual(proxy.getSlots(), 0, "removed core proxy is denied");
        var reloaded = reloadCore(level, core, saved);
        test.assertTrue(WujinzangStorage.aggregate(level, new RitualMatch(RitualBehaviors.WUJINZANG, 0,
                reloaded.getBlockPos(), Map.of(), 0, "model", 1)).isEmpty(), "unverified reload has no accessible inventory");
        tick(reloaded);
        test.assertValueEqual(crystal.totalCount(), 12L, "reload does not import a second inventory");
        test.assertTrue(crystal.hasOwner(), "reload restores custody idempotently");
        test.assertValueEqual(proxy.getSlots(), 0, "old BE proxy cannot target replacement core");
        test.assertTrue(WujinzangStorage.onStructureLost(reloaded, level), "explicit custody release succeeds");
        test.assertTrue(level.getCapability(Capabilities.ItemHandler.BLOCK, position, null) != null, "detach invalidates direct capability cache");
        test.assertTrue(standaloneMenu.stillValid(player), "independent crystal can use standalone menu");
        test.assertTrue(WujinzangStorage.ensureCrystals(reloaded, level, reloaded.activeMatch()), "reattachment succeeds");
        test.assertFalse(standaloneMenu.stillValid(player), "old menu loses authority on reattachment");
        test.assertTrue(level.getCapability(Capabilities.ItemHandler.BLOCK, position, null) == null, "reattachment invalidates direct capability cache");
        var terminal = new WujinzangTerminalMenu(2, player.getInventory(), reloaded.getBlockPos());
        level.removeBlock(reloaded.getBlockPos(), false);
        test.assertFalse(terminal.stillValid(player), "removed core invalidates terminal");
        test.assertFalse(crystal.hasOwner(), "formed core removal detaches actual crystal");
        test.assertValueEqual(crystal.totalCount(), 12L, "core removal leaves actual inventory");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void recoveryConflictsCapacityAndEvidenceRemainIntact(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        test.setBlock(CORE, ModBlocks.WUJINZANG_VAULT.get());
        var core = (RitualCoreBlockEntity) level.getBlockEntity(test.absolutePos(CORE));
        var ledger = WujinzangRecovery.get(level);
        BlockPos occupied = core.getBlockPos().east(2);
        level.setBlock(occupied, ModBlocks.CRYSTAL.get().defaultBlockState(), 3);
        crystal(level, occupied).insert(new ItemStack(Items.COAL, 9));
        List<CompoundTag> originals = new ArrayList<>();
        originals.add(located(contents(level, new ItemStack(Items.DIAMOND), 40, "TYPED"), level, occupied));
        originals.add(located(contents(level, new ItemStack(Items.DIAMOND),
                GensokyouServerConfig.STORAGE_PER_TYPE_CAP.get() + 1L, "TYPED"), level, occupied.south(2)));
        originals.add(contents(level, new ItemStack(Items.EMERALD), 51, "TYPED"));
        for (CompoundTag original : originals) {
            CompoundTag vault = orphanVault(original);
            test.assertTrue(ledger.preserve(level, core, vault), "conflicting legacy source is preserved");
            ledger.recoverSource(level, core.getBlockPos());
        }
        var records = ledger.unresolved(level, core.getBlockPos());
        test.assertValueEqual(records.size(), 3, "all unresolved sources retain distinct identities");
        for (var record : records) {
            test.assertValueEqual(record.status, WujinzangRecovery.Status.FROZEN, "unsafe recovery freezes");
            test.assertTrue(originals.contains(record.original()), "full original NBT remains intact");
        }
        test.assertValueEqual(crystal(level, occupied).totalCount(), 9L, "nonempty target is not overwritten");
        test.assertTrue(level.getBlockState(occupied.south(2)).isAir(), "capacity failure does not place or truncate inventory");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void recoveryCompletionAndUncertainReceiptsAfterReload(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        test.setBlock(CORE, ModBlocks.WUJINZANG_VAULT.get());
        var core = (RitualCoreBlockEntity) level.getBlockEntity(test.absolutePos(CORE));
        var ledger = WujinzangRecovery.get(level);
        ItemStack named = new ItemStack(Items.DIAMOND);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("legacy components"));
        BlockPos completedTarget = core.getBlockPos().east(2);
        CompoundTag original = located(contents(level, named, 2_000_000_000L, "TYPED"), level, completedTarget);
        ledger.preserve(level, core, orphanVault(original));
        UUID completedId = ledger.unresolved(level, core.getBlockPos()).getFirst().id;
        interrupt(() -> WujinzangRecovery.get(level).recover(level, completedId, stage -> failAt(stage, "completed")));
        ledger = reloadLedger(level);
        var completed = reloadPersistedCrystal(level, crystal(level, completedTarget));
        test.assertValueEqual(ledger.record(completedId).status, WujinzangRecovery.Status.COMPLETED, "durable completion survives interruption before access opens");
        test.assertFalse(completed.recoveryBlocked(), "completed receipt converges to open access after reload");
        test.assertValueEqual(completed.totalCount(), 2_000_000_000L, "long count survives actual target persistence");
        test.assertTrue(ItemStack.isSameItemSameComponents(completed.icon(0), named), "components survive recovery and reload");
        test.assertValueEqual(completed.mode(), CrystalBlockEntity.Mode.TYPED, "mode survives recovery");

        BlockPos uncertainTarget = completedTarget.south(2);
        ledger.preserve(level, core, orphanVault(located(contents(level, named, 100, "TYPED"), level, uncertainTarget)));
        UUID uncertainId = ledger.unresolved(level, core.getBlockPos()).getFirst().id;
        interrupt(() -> WujinzangRecovery.get(level).recover(level, uncertainId, stage -> failAt(stage, "target_written")));
        var uncertain = crystal(level, uncertainTarget);
        test.assertTrue(uncertain.recoveryBlocked(), "written inventory is locked before commit");
        test.assertTrue(level.getCapability(Capabilities.ItemHandler.BLOCK, uncertainTarget, null) == null, "pending target exposes no capability");
        // A mismatching receipt/content pair must freeze, retaining the original rather than issuing it again.
        uncertain.removeFromEntry(0, 1);
        uncertain = reloadCrystal(level, uncertain);
        ledger = reloadLedger(level);
        ledger.recover(level, uncertainId, stage -> {});
        test.assertValueEqual(ledger.record(uncertainId).status, WujinzangRecovery.Status.FROZEN, "mismatching persisted content freezes");
        test.assertValueEqual(ledger.record(uncertainId).original().getList("Entries", Tag.TAG_COMPOUND).getCompound(0).getLong("Count"), 100L, "frozen record retains complete original");
        test.assertTrue(uncertain.recoveryBlocked(), "uncertain inventory remains inaccessible after reload");
        test.assertValueEqual(uncertain.totalCount(), 99L, "uncertain recovery never appends or overwrites");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void preservationFailureDefersCleanupAndRetries(GameTestHelper test) throws Exception {
        var core = build(test, 0);
        ServerLevel level = test.getLevel();
        BlockPos position = RitualPedestals.positions(core.activeMatch()).getFirst().above();
        var crystal = crystal(level, position);
        crystal.insert(new ItemStack(Items.IRON_INGOT, 13));
        core.setWujinzangVault(withLegacy(core.getWujinzangVault(), contents(level, new ItemStack(Items.GOLD_INGOT), 71, "TYPED")));
        invalidateModel(core);
        core = reloadCore(level, core, core.saveWithFullMetadata(level.registryAccess()));
        test.assertTrue(core.activeMatch() == null, "preservation failure guard must also work without a runtime match");
        // Block only this test world's temporary ledger output, then remove exactly the fixture we create.
        Path pending = level.getServer().getWorldPath(LevelResource.ROOT).resolve("data")
                .resolve(WujinzangRecovery.FILE_ID + ".dat.pending");
        Files.createDirectory(pending);
        try {
            var player = test.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
            var event = new BlockEvent.BreakEvent(level, core.getBlockPos(), core.getBlockState(), player);
            WujinzangRemovalGuard.breaking(event);
            test.assertTrue(event.isCanceled(), "failed preservation cancels break before source removal");
            tick(core);
            test.assertTrue(core.activeMatch() == null, "invalid model suspends business during deferred cleanup");
            test.assertTrue(core.getWujinzangVault().contains("Orp"), "failed preservation leaves source inventory intact");
            test.assertTrue(crystal.hasOwner(), "failed cleanup does not detach historical custody");
            test.assertValueEqual(core.getStored(), 0L, "new pattern has not run while cleanup is pending");
            test.assertValueEqual(new WujinzangStorage.ProxyHandler(core).getSlots(), 0, "pending cleanup exposes no inventory endpoint");
        } finally {
            Files.delete(pending);
        }
        tick(core);
        test.assertFalse(crystal.hasOwner(), "later rescan retries deferred cleanup");
        test.assertValueEqual(crystal.totalCount(), 13L, "retry preserves actual inventory");
        test.assertValueEqual(WujinzangRecovery.get(level).unresolved(level, core.getBlockPos()).size(), 1, "failed/retried preservation reuses one identity");
        test.assertTrue(((WujinzangState) core.existingBehaviorState(RitualBehaviors.WUJINZANG)).rawVault() == null, "source clears only after preservation succeeds");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void ticketReloadDeduplicationAndLegacyAudit(GameTestHelper test) {
        var core = build(test, 0);
        ServerLevel level = test.getLevel();
        long[] positions = core.getWujinzangVault().getLongArray("Seg");
        Set<Long> expected = VaultPositions.chunks(positions, core.getBlockPos().asLong());
        test.assertTrue(expected.size() < positions.length + 1, "core and crystals deduplicate chunk tickets");
        for (long chunk : expected) test.assertFalse(WujinzangTickets.CONTROLLER.forceChunk(level, core.getBlockPos(),
                ChunkPos.getX(chunk), ChunkPos.getZ(chunk), true, true), "formation already holds one owner ticket per chunk");
        WujinzangStorage.releaseForceLoads(core, level);
        test.assertTrue(crystal(level, BlockPos.of(positions[0])).hasOwner(), "unload ticket release preserves binding");
        var reloaded = reloadCore(level, core, core.saveWithFullMetadata(level.registryAccess()));
        tick(reloaded);
        tick(reloaded);
        for (long chunk : expected) test.assertFalse(WujinzangTickets.CONTROLLER.forceChunk(level, reloaded.getBlockPos(),
                ChunkPos.getX(chunk), ChunkPos.getZ(chunk), true, true), "repeated reload reconciliation is idempotent");
        ChunkPos global = new ChunkPos(BlockPos.of(positions[0]));
        boolean alreadyGlobal = level.getForcedChunks().contains(global.toLong());
        level.setChunkForced(global.x, global.z, true);
        try {
            CompoundTag vault = reloaded.getWujinzangVault();
            vault.remove("OwnedTickets");
            reloaded.setWujinzangVault(vault);
            tick(reloaded);
            test.assertTrue(reloaded.getWujinzangVault().getBoolean("OwnedTickets"), "legacy global load audit recorded");
            WujinzangStorage.onStructureLost(reloaded, level);
            test.assertTrue(level.getForcedChunks().contains(global.toLong()), "uncertain historical global load is retained");
            for (long chunk : expected) test.assertTrue(WujinzangTickets.CONTROLLER.forceChunk(level, reloaded.getBlockPos(),
                    ChunkPos.getX(chunk), ChunkPos.getZ(chunk), true, true), "structure loss released every owner ticket");
        } finally {
            WujinzangTickets.release(reloaded, level, positions);
            if (!alreadyGlobal) level.setChunkForced(global.x, global.z, false);
        }
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void recoveryAccessGateAlsoExcludesCoreAggregation(GameTestHelper test) {
        var core = build(test, 0);
        ServerLevel level = test.getLevel();
        BlockPos target = RitualPedestals.positions(core.activeMatch()).getFirst().above();
        var ledger = WujinzangRecovery.get(level);
        CompoundTag original = located(contents(level, new ItemStack(Items.DIAMOND), 127, "TYPED"), level, target);
        ledger.preserve(level, core, orphanVault(original));
        UUID id = ledger.unresolved(level, core.getBlockPos()).getFirst().id;
        interrupt(() -> ledger.recover(level, id, stage -> failAt(stage, "target_persisted")));
        var crystal = crystal(level, target);
        var proxy = new WujinzangStorage.ProxyHandler(core);
        test.assertTrue(crystal.recoveryBlocked(), "pending owned target is locked");
        test.assertTrue(WujinzangStorage.aggregate(level, core.activeMatch()).isEmpty(), "pending inventory is absent from core aggregation");
        test.assertValueEqual(proxy.getSlots(), 0, "pending inventory is absent from cached automation proxy");
        test.assertTrue(proxy.extractItem(0, 64, false).isEmpty(), "pending owned target cannot be extracted through core");
        test.assertValueEqual(crystal.totalCount(), 127L, "access gate does not destroy pending contents");
        var restoredLedger = reloadLedger(level);
        var restoredCrystal = reloadPersistedCrystal(level, crystal);
        test.assertTrue(restoredCrystal.recoveryBlocked(), "disk reload restores the access gate before reconciliation");
        restoredLedger.recover(level, id, stage -> {});
        test.assertFalse(restoredCrystal.recoveryBlocked(), "durable completion opens the owned inventory");
        test.assertValueEqual(WujinzangStorage.aggregate(level, core.activeMatch()).getFirst().count(), 127L,
                "core sees exactly one restored inventory after completion");
        test.succeed();
    }

    private static RitualCoreBlockEntity reloadCore(ServerLevel level, RitualCoreBlockEntity core, CompoundTag saved) {
        var reloaded = (RitualCoreBlockEntity) BlockEntity.loadStatic(core.getBlockPos(), core.getBlockState(), saved, level.registryAccess());
        level.setBlockEntity(reloaded);
        return reloaded;
    }

    private static CrystalBlockEntity reloadCrystal(ServerLevel level, CrystalBlockEntity crystal) {
        var reloaded = (CrystalBlockEntity) BlockEntity.loadStatic(crystal.getBlockPos(), crystal.getBlockState(),
                crystal.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
        level.setBlockEntity(reloaded);
        return reloaded;
    }

    private static CrystalBlockEntity reloadPersistedCrystal(ServerLevel level, CrystalBlockEntity crystal) {
        var position = crystal.getBlockPos();
        var chunk = level.getChunkSource().chunkMap.read(new ChunkPos(position)).join().orElseThrow();
        for (Tag value : chunk.getList("block_entities", Tag.TAG_COMPOUND)) {
            CompoundTag saved = (CompoundTag) value;
            if (saved.getInt("x") == position.getX() && saved.getInt("y") == position.getY() && saved.getInt("z") == position.getZ()) {
                var reloaded = (CrystalBlockEntity) BlockEntity.loadStatic(position, crystal.getBlockState(), saved, level.registryAccess());
                level.setBlockEntity(reloaded);
                return reloaded;
            }
        }
        throw new AssertionError("target crystal not persisted: " + position);
    }

    private static WujinzangRecovery reloadLedger(ServerLevel level) {
        Path path = level.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(WujinzangRecovery.FILE_ID + ".dat");
        try {
            var ledger = WujinzangRecovery.load(NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap()).getCompound("data"), level.registryAccess());
            level.getServer().overworld().getDataStorage().set(WujinzangRecovery.FILE_ID, ledger);
            return ledger;
        } catch (java.io.IOException failure) {
            throw new AssertionError("cannot read persisted recovery ledger", failure);
        }
    }

    private static CompoundTag withLegacy(CompoundTag vault, CompoundTag contents) {
        vault.put("Orp", orphanVault(contents).getCompound("Orp"));
        return vault;
    }

    private static CompoundTag located(CompoundTag contents, ServerLevel level, BlockPos target) {
        contents.putString("SourceDim", level.dimension().location().toString());
        contents.putLong("SourcePos", target.asLong());
        return contents;
    }

    private static void invalidateModel(RitualCoreBlockEntity core) {
        var layout = com.bitsson.gensokyou.ritual.model.ModelRitualLayout.forMatch(core.activeMatch());
        var offset = layout.cells().keySet().stream().filter(p -> !p.equals(BlockPos.ZERO)
                && core.getLevel().getBlockEntity(core.getBlockPos().offset(p)) instanceof com.bitsson.gensokyou.block.entity.ModelRitualPartBlockEntity).findFirst().orElseThrow();
        core.getLevel().setBlock(core.getBlockPos().offset(offset), Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
    }

    private static RitualCoreBlockEntity build(GameTestHelper test, int tier) {
        var level = test.getLevel(); var anchor = test.absolutePos(CORE);
        var player = new net.neoforged.neoforge.common.util.FakePlayer(level,
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), "vault-ledger-test"));
        player.getAbilities().mayBuild = true;
        player.setPos(anchor.getX() + .5, anchor.getY() + 1, anchor.getZ() + 2);
        var core = WujinzangModelGameTests.build(test, tier, anchor, player);
        test.assertTrue(core.isPattern(RitualBehaviors.WUJINZANG), "model assembly selects Wujinzang");
        test.assertValueEqual(core.activeMatch().level(), tier, "model requested tier");
        return core;
    }

    private static void tick(RitualCoreBlockEntity core) {
        for (int i = 0; i < 20; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }

    private static CrystalBlockEntity crystal(ServerLevel level, BlockPos position) {
        return (CrystalBlockEntity) Objects.requireNonNull(level.getBlockEntity(position));
    }

    private static CompoundTag contents(ServerLevel level, ItemStack key, long count, String mode) {
        CompoundTag result = new CompoundTag();
        result.putString("Mode", mode);
        CompoundTag entry = new CompoundTag();
        entry.put("Item", key.copyWithCount(1).save(level.registryAccess()));
        entry.putLong("Count", count);
        ListTag list = new ListTag();
        list.add(entry);
        result.put("Entries", list);
        return result;
    }

    private static CompoundTag orphanVault(CompoundTag contents) {
        CompoundTag vault = new CompoundTag();
        CompoundTag orphans = new CompoundTag();
        orphans.put("0", contents.copy());
        vault.put("Orp", orphans);
        return vault;
    }

    private static final class Interrupted extends RuntimeException {}
    private static void failAt(String current, String expected) { if (current.equals(expected)) throw new Interrupted(); }
    private static void interrupt(Runnable action) {
        try { action.run(); throw new AssertionError("checkpoint did not interrupt"); }
        catch (Interrupted expected) { /* simulate process interruption at this persistence boundary */ }
    }
}
