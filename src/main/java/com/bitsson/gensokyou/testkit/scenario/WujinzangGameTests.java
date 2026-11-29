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
    public static void downgradeReattachOwnershipAndLoss(GameTestHelper test) {
        var core = build(test, 3);
        ServerLevel level = test.getLevel();
        var pattern = pattern();
        Set<Long> lowPositions = new HashSet<>();
        for (BlockPos offset : RitualPedestals.offsets(pattern, 2)) lowPositions.add(core.getBlockPos().offset(offset).above().asLong());
        List<BlockPos> leaving = RitualPedestals.positions(core.activeMatch()).stream().map(BlockPos::above)
                .filter(position -> !lowPositions.contains(position.asLong())).toList();
        test.assertValueEqual(leaving.size(), 16, "3 to 2 leaves sixteen physical crystals");
        CrystalBlockEntity typed = crystal(level, leaving.get(0));
        CrystalBlockEntity total = crystal(level, leaving.get(1));
        CrystalBlockEntity buildingMaterial = crystal(level, leaving.get(2));
        buildingMaterial.insert(new ItemStack(Items.COBBLESTONE, 12));
        test.assertTrue(typed.restoreContentsExact(contents(level, new ItemStack(Items.DIAMOND), 2_000_000_000L, "TYPED")), "long count import");
        ItemStack named = new ItemStack(Items.DIAMOND_SWORD);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("custody regression"));
        total.setMode(CrystalBlockEntity.Mode.TOTAL, true);
        total.insert(named.copyWithCount(5));
        var cachedDirect = typed.itemHandler();
        var cachedCore = new WujinzangStorage.ProxyHandler(core);
        test.assertValueEqual(cachedDirect.getSlots(), 0, "bound direct handler is locked");
        core.receive(10000);
        core.setEnabled(true);
        BlockPos broken = breakTier(test, core, 3, 2);
        tick(core);
        test.assertValueEqual(core.activeMatch().level(), 2, "actual matcher downgrades");
        test.assertFalse(typed.hasOwner(), "leaving crystal becomes independent");
        test.assertFalse(typed.getBlockState().getValue(CrystalBlock.CONCEALED), "independent crystal is visible");
        test.assertValueEqual(typed.totalCount(), 2_000_000_000L, "long inventory remains in its physical crystal");
        test.assertValueEqual(total.mode(), CrystalBlockEntity.Mode.TOTAL, "nonempty mode retained");
        test.assertTrue(ItemStack.isSameItemSameComponents(total.icon(0), named), "components preserved");
        test.assertValueEqual(cachedCore.getSlots(), 0, "old core snapshot excludes independent inventory");
        test.assertTrue(cachedCore.extractItem(0, 64, false).isEmpty(), "old proxy cannot extract independent inventory");
        test.assertValueEqual(VaultPositions.set(core.getWujinzangVault().getLongArray("Seg")), lowPositions,
                "migration boundary contains exactly the current physical custody set");
        var bind = new com.bitsson.gensokyou.item.BuilderBind(level.dimension().location(), core.getBlockPos());
        test.assertFalse(BoundSupply.tryConsumeOne(level, bind, Blocks.COBBLESTONE), "builder cannot consume independent higher-tier material");
        test.assertValueEqual(buildingMaterial.totalCount(), 12L, "builder exclusion preserves independent inventory");
        test.assertValueEqual(cachedDirect.extractItem(0, 64, false).getCount(), 64, "cached direct handler becomes usable after detach");
        cachedDirect.insertItem(0, new ItemStack(Items.DIAMOND, 7), false);
        long modified = typed.totalCount();
        // A foreign binding remains a conflict even if the foreign core is not visible.
        total.setBinding(level.dimension().location().toString(), core.getBlockPos().offset(1000, 0, 0), 0);
        restoreTierBlock(core, 3, broken);
        tick(core);
        test.assertFalse(core.isEnabled(), "running upgrade with a foreign crystal stops");
        test.assertValueEqual(total.ownerPos(), core.getBlockPos().offset(1000, 0, 0), "foreign owner is not stolen");
        test.assertValueEqual(typed.totalCount(), modified, "standalone changes survive reattachment");
        test.assertValueEqual(cachedDirect.getSlots(), 0, "old standalone handler is locked again");
        test.assertTrue(cachedDirect.extractItem(0, 64, false).isEmpty(), "old standalone extraction is denied");
        total.setBinding(null, null, -1);
        tick(core);
        test.assertFalse(core.isEnabled(), "conflict resolution never restarts automatically");
        test.assertTrue(total.hasOwner(), "independent total-mode crystal reattaches");
        test.assertValueEqual(total.mode(), CrystalBlockEntity.Mode.TOTAL, "reattachment preserves mode");
        test.assertTrue(WujinzangStorage.segments(level, core.activeMatch(), core.getWujinzangVault()).stream()
                .anyMatch(segment -> segment.crystal() == total && segment.group() == WujinzangStorage.GROUP_TOTAL),
                "grouping is rebuilt from the actual nonempty crystal mode");
        test.assertFalse(core.getWujinzangVault().contains("Orp"), "new downgrade creates no orphan inventory");
        // Break the base slice so the current match is null when the old behavior receives its callback.
        var base = pattern.levels().getFirst().blocks().stream().filter(entry -> entry.key() != pattern.anchorKey()
                && pattern.palette().get(entry.key()).kind() != RitualPattern.Kind.AIR).findFirst().orElseThrow();
        level.setBlock(core.getBlockPos().offset(base.x(), base.y(), base.z()), Blocks.AIR.defaultBlockState(), 3);
        tick(core);
        test.assertTrue(core.activeMatch() == null, "structure is fully invalid");
        test.assertFalse(typed.hasOwner(), "loss callback detaches via old state despite null current match");
        test.assertValueEqual(typed.totalCount(), modified, "structure loss never moves inventory");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void reloadLowerTierOtherPatternAndUnformedRemoval(GameTestHelper test) {
        var core = build(test, 3);
        ServerLevel level = test.getLevel();
        List<BlockPos> high = RitualPedestals.positions(core.activeMatch()).stream().map(BlockPos::above).toList();
        for (int i = 0; i < high.size(); i++) crystal(level, high.get(i)).insert(new ItemStack(Items.COBBLESTONE, i + 1));
        CompoundTag saved = core.saveWithFullMetadata(level.registryAccess());
        breakTier(test, core, 3, 2);
        RitualCoreBlockEntity reloaded = (RitualCoreBlockEntity) BlockEntity.loadStatic(core.getBlockPos(), core.getBlockState(), saved, level.registryAccess());
        level.setBlockEntity(reloaded);
        tick(reloaded);
        test.assertValueEqual(reloaded.activeMatch().level(), 2, "first reload scan recognizes lower tier");
        long independent = high.stream().map(position -> crystal(level, position)).filter(crystal -> !crystal.hasOwner()).count();
        test.assertValueEqual(independent, 16L, "persisted high positions are reconciled before replacement");
        for (int i = 0; i < high.size(); i++) test.assertValueEqual(crystal(level, high.get(i)).totalCount(), (long) i + 1, "no remapped inventories");
        CompoundTag legacy = new CompoundTag();
        CompoundTag orphans = new CompoundTag();
        orphans.put("127", contents(level, new ItemStack(Items.EMERALD), 1234, "TYPED"));
        legacy.put("Orp", orphans);
        reloaded.setWujinzangVault(legacy);
        // A fresh BE with no runtime match must still preserve historical data on removal.
        CompoundTag unformed = reloaded.saveWithFullMetadata(level.registryAccess());
        RitualCoreBlockEntity fresh = (RitualCoreBlockEntity) BlockEntity.loadStatic(reloaded.getBlockPos(), reloaded.getBlockState(), unformed, level.registryAccess());
        level.setBlockEntity(fresh);
        test.assertTrue(fresh.activeMatch() == null, "newly loaded core has no runtime match");
        level.removeBlock(fresh.getBlockPos(), false);
        var records = WujinzangRecovery.get(level).unresolved(level, fresh.getBlockPos());
        test.assertValueEqual(records.size(), 1, "unformed removal preserves one legacy identity");
        test.assertValueEqual(records.getFirst().status, WujinzangRecovery.Status.FROZEN, "legacy indices without origins are frozen");
        test.assertValueEqual(records.getFirst().original().getList("Entries", Tag.TAG_COMPOUND).getCompound(0).getLong("Count"), 1234L, "raw legacy count preserved");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void recoveryReceiptsAndInterruptedWrites(GameTestHelper test) {
        var level = test.getLevel();
        test.setBlock(CORE, ModBlocks.RITUAL_CORE.get());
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
        test.setBlock(CORE, ModBlocks.RITUAL_CORE.get());
        test.setBlock(CORE.east(), ModBlocks.RITUAL_CORE.get());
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
                reloaded.getBlockPos(), Map.of(), 0)).isEmpty(), "unverified reload has no accessible inventory");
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
    public static void patternSwitchAndFirstReloadScanPreserveHistory(GameTestHelper test) {
        var core = build(test, 0);
        ServerLevel level = test.getLevel();
        BlockPos position = RitualPedestals.positions(core.activeMatch()).getFirst().above();
        var crystal = crystal(level, position);
        crystal.insert(new ItemStack(Items.IRON_INGOT, 17));
        var oldState = core.existingBehaviorState(RitualBehaviors.WUJINZANG);
        core.setWujinzangVault(withLegacy(core.getWujinzangVault(), contents(level, new ItemStack(Items.GOLD_INGOT), 42, "TYPED")));
        switchToSair(core);
        tick(core);
        test.assertTrue(core.isPattern(RitualBehaviors.SAIR_ENERGY), "real matcher switches directly to another pattern");
        test.assertFalse(crystal.hasOwner(), "old state cleaned while current match is the new pattern");
        test.assertValueEqual(crystal.totalCount(), 17L, "switch preserves physical inventory");
        test.assertTrue(((WujinzangState) oldState).rawVault() == null, "old state clears after preservation");
        var records = WujinzangRecovery.get(level).unresolved(level, core.getBlockPos());
        test.assertValueEqual(records.size(), 1, "migration preflight still finds unresolved source after pattern change");
        test.assertTrue(!records.getFirst().reason.isEmpty(), "unresolved diagnostics retain reason");

        // Recreate a historical save with no previous runtime match and an independent current pattern.
        crystal.setBinding(level.dimension().location().toString(), core.getBlockPos(), 0);
        CompoundTag history = new CompoundTag();
        history.putLongArray("Seg", new long[]{position.asLong()});
        core.setWujinzangVault(history);
        var reloaded = reloadCore(level, core, core.saveWithFullMetadata(level.registryAccess()));
        test.assertTrue(reloaded.activeMatch() == null, "reload starts without previous match");
        tick(reloaded);
        test.assertTrue(reloaded.isPattern(RitualBehaviors.SAIR_ENERGY), "first scan matches other pattern");
        test.assertFalse(crystal.hasOwner(), "first scan processes historical binding before new formation");
        test.assertValueEqual(WujinzangRecovery.get(level).unresolved(level, reloaded.getBlockPos()).getFirst().id,
                records.getFirst().id, "unresolved identity survives reload and pattern cleanup");
        // A first scan with no match also has to release historical custody.
        crystal.setBinding(level.dimension().location().toString(), core.getBlockPos(), 0);
        reloaded.setWujinzangVault(history.copy());
        level.removeBlock(core.getBlockPos().south(), false);
        var mismatched = reloadCore(level, reloaded, reloaded.saveWithFullMetadata(level.registryAccess()));
        tick(mismatched);
        test.assertTrue(mismatched.activeMatch() == null, "first scan can be completely mismatched");
        test.assertFalse(crystal.hasOwner(), "no previous match still releases historical binding");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void recoveryConflictsCapacityAndEvidenceRemainIntact(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        test.setBlock(CORE, ModBlocks.RITUAL_CORE.get());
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
        test.setBlock(CORE, ModBlocks.RITUAL_CORE.get());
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
        switchToSair(core);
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
            test.assertTrue(core.isPattern(RitualBehaviors.SAIR_ENERGY), "current match updates despite deferred cleanup");
            test.assertTrue(core.getWujinzangVault().contains("Orp"), "failed preservation leaves source inventory intact");
            test.assertTrue(crystal.hasOwner(), "failed cleanup does not detach historical custody");
            test.assertValueEqual(core.getStored(), 0L, "new pattern has not run while cleanup is pending");
            test.assertTrue(WujinzangStorage.aggregate(level, core.activeMatch()).isEmpty(), "pending cleanup exposes no old inventory to new pattern");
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

    private static void switchToSair(RitualCoreBlockEntity core) {
        var slice = pattern().levels().getFirst();
        for (var entry : slice.blocks()) {
            BlockPos position = core.getBlockPos().offset(entry.x(), entry.y(), entry.z());
            if (!position.equals(core.getBlockPos()) && !(core.getLevel().getBlockEntity(position) instanceof CrystalBlockEntity))
                core.getLevel().setBlock(position, Blocks.AIR.defaultBlockState(), 3);
        }
        var next = RitualPatternLoader.byId(RitualBehaviors.SAIR_ENERGY).orElseThrow();
        for (var entry : next.levels().getFirst().blocks()) {
            var state = RitualBuilderPlacement.resolveState(next, entry, 0);
            if (state != null) core.getLevel().setBlock(core.getBlockPos().offset(entry.x(), entry.y(), entry.z()), state, 3);
        }
    }

    private static RitualPattern pattern() {
        return RitualPatternLoader.byId(RitualBehaviors.WUJINZANG).orElseThrow();
    }

    private static RitualCoreBlockEntity build(GameTestHelper test, int tier) {
        var pattern = pattern();
        var slice = pattern.levels().stream().filter(level -> level.level() == tier).findFirst().orElseThrow();
        for (var entry : slice.blocks()) {
            var state = RitualBuilderPlacement.resolveState(pattern, entry, tier);
            if (state != null) test.setBlock(CORE.offset(entry.x(), entry.y(), entry.z()), state);
        }
        var core = (RitualCoreBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(CORE));
        tick(core);
        test.assertTrue(core.isPattern(RitualBehaviors.WUJINZANG), "real matcher selects Wujinzang");
        test.assertValueEqual(core.activeMatch().level(), tier, "real matcher selects requested tier");
        return core;
    }

    private static void tick(RitualCoreBlockEntity core) {
        for (int i = 0; i < 20; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }

    private static CrystalBlockEntity crystal(ServerLevel level, BlockPos position) {
        return (CrystalBlockEntity) Objects.requireNonNull(level.getBlockEntity(position));
    }

    private static BlockPos breakTier(GameTestHelper test, RitualCoreBlockEntity core, int from, int to) {
        var pattern = pattern();
        Set<BlockPos> lower = new HashSet<>();
        for (var entry : pattern.levels().get(to).blocks()) lower.add(new BlockPos(entry.x(), entry.y(), entry.z()));
        var chosen = pattern.levels().get(from).blocks().stream().filter(entry -> !lower.contains(new BlockPos(entry.x(), entry.y(), entry.z()))
                && pattern.palette().get(entry.key()).kind() != RitualPattern.Kind.AIR
                && pattern.palette().get(entry.key()).kind() != RitualPattern.Kind.IGNORE).findFirst().orElseThrow();
        BlockPos relative = new BlockPos(chosen.x(), chosen.y(), chosen.z());
        test.getLevel().setBlock(core.getBlockPos().offset(relative), Blocks.AIR.defaultBlockState(), 3);
        return relative;
    }

    private static void restoreTierBlock(RitualCoreBlockEntity core, int tier, BlockPos relative) {
        var pattern = pattern();
        var entry = pattern.levels().get(tier).blocks().stream().filter(block -> block.x() == relative.getX()
                && block.y() == relative.getY() && block.z() == relative.getZ()).findFirst().orElseThrow();
        core.getLevel().setBlock(core.getBlockPos().offset(relative), RitualBuilderPlacement.resolveState(pattern, entry, tier), 3);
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
