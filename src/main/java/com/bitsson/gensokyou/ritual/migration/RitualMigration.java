package com.bitsson.gensokyou.ritual.migration;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.CrystalBlock;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.menu.*;
import com.bitsson.gensokyou.network.*;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.*;
import com.bitsson.gensokyou.ritual.doll.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualPlayerSafety;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;

/** Server-thread migration coordinator. No best-effort writes and no inventory in the voucher. */
public final class RitualMigration {
    public static final int BUTTON_MIGRATE = 3;
    private static final int WRITE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final ThreadLocal<ServerLevel> WRITING = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> PUBLISHING = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<Boolean> CHECKING_PERMISSIONS = ThreadLocal.withInitial(() -> false);
    private static final Map<MinecraftServer, Map<UUID, Confirmation>> CONFIRMATIONS = new WeakHashMap<>();
    private record Confirmation(UUID nonce, String dimension, BlockPos anchor, UUID token, String identity, long expires) {}

    private RitualMigration() {}
    public static boolean writing(Level level) { return WRITING.get() == level; }
    public static boolean checkingPermissions() { return CHECKING_PERMISSIONS.get(); }
    public static boolean suppressingDrops(Level level) { return writing(level) && !PUBLISHING.get(); }
    public static int flightDisposition(ServerLevel level, UUID flight) {
        try { return MigrationLedger.get(level).flightDisposition(flight); }
        catch (RuntimeException failure) { return 1; }
    }

    public static boolean reserved(ServerLevel level, BlockPos pos) {
        try { return MigrationLedger.get(level).blocked(level, pos); }
        catch (RuntimeException failure) { return true; }
    }

    public static boolean blocked(ServerLevel level, BlockPos pos, CompoundTag persistent) {
        try { return MigrationLedger.get(level).receiptBlocked(level, pos, persistent); }
        catch (RuntimeException failure) { return true; }
    }

    /** Internal binding permission is narrower than the public inventory access gates. */
    public static boolean allowsCrystalBinding(ServerLevel level, BlockPos pos, UUID id) {
        if (!writing(level)) return false;
        var record = MigrationLedger.get(level).record(id);
        return record != null && record.stage() == MigrationLedger.Stage.APPLYING
                && record.data().getString("TargetDim").equals(level.dimension().location().toString())
                && record.data().getCompound("TargetBefore").contains(Long.toString(pos.asLong()))
                && level.getBlockEntity(pos) instanceof CrystalBlockEntity crystal
                && crystal.getPersistentData().hasUUID("RitualMigrationId")
                && crystal.getPersistentData().getUUID("RitualMigrationId").equals(id);
    }

    private static Map<UUID, Confirmation> confirmations(ServerLevel level) {
        return CONFIRMATIONS.computeIfAbsent(level.getServer(), key -> new HashMap<>());
    }

    public static ItemStack voucher(MigrationToken token) {
        ItemStack stack = new ItemStack(ModItems.PACKED_RITUAL_ITEM.get());
        stack.set(ModDataComponents.RITUAL_MIGRATION.get(), token);
        return stack;
    }

    private static ItemStack voucher(ServerLevel level, MigrationLedger.Record record) {
        ItemStack stack = voucher(record.token());
        stack.applyComponents(MigrationContents.itemComponents(record.data().getCompound("Cells")
                .getCompound(Long.toString(BlockPos.ZERO.asLong())).getCompound("Config"), level.registryAccess()));
        return stack;
    }

    public static void request(ServerPlayer player, BlockPos anchor) {
        try {
            validateMenu(player, anchor);
            var core = core(player.serverLevel(), anchor);
            CompoundTag plan = packingPlan(player, core);
            if (plan.getBoolean("Risk")) {
                UUID nonce = UUID.randomUUID();
                confirmations(player.serverLevel()).put(player.getUUID(), new Confirmation(nonce,
                        player.serverLevel().dimension().location().toString(), anchor.immutable(), null,
                        riskIdentity(core, plan), player.serverLevel().getGameTime() + 200));
                PacketDistributor.sendToPlayer(player, new MigrationPromptPayload(anchor, nonce));
            } else pack(player, core, plan, stage -> {});
        } catch (RuntimeException failure) { report(player, failure); }
    }

    public static void confirm(ServerPlayer player, BlockPos anchor, UUID nonce, boolean accepted) {
        Confirmation confirmation = confirmations(player.serverLevel()).remove(player.getUUID());
        if (!accepted || confirmation == null) return;
        try {
            if (!confirmation.nonce.equals(nonce) || confirmation.token != null || !confirmation.anchor.equals(anchor)
                    || !confirmation.dimension.equals(player.serverLevel().dimension().location().toString())
                    || confirmation.expires < player.serverLevel().getGameTime()) throw new IllegalArgumentException("confirmation_changed");
            validateMenu(player, anchor);
            var core = core(player.serverLevel(), anchor);
            CompoundTag plan = packingPlan(player, core);
            if (!riskIdentity(core, plan).equals(confirmation.identity)) {
                request(player, anchor);
                return;
            }
            pack(player, core, plan, stage -> {});
        } catch (RuntimeException failure) { report(player, failure); }
    }

    private static void validateMenu(ServerPlayer player, BlockPos anchor) {
        var menu = player.containerMenu;
        boolean same = menu instanceof RitualCoreMenu normal && normal.pos().equals(anchor)
                || menu instanceof WujinzangTerminalMenu terminal && terminal.pos().equals(anchor);
        if (!same || !menu.stillValid(player)) throw new IllegalArgumentException("permission");
    }

    private static RitualCoreBlockEntity core(ServerLevel level, BlockPos anchor) {
        if (reserved(level, anchor) || !(level.getBlockEntity(anchor) instanceof RitualCoreBlockEntity core)
                || core.migrationBlocked() || core.activeMatch() == null) throw new IllegalArgumentException("structure_changed");
        return core;
    }

    public static CompoundTag packingPlan(ServerPlayer player, RitualCoreBlockEntity core) {
        ServerLevel level = player.serverLevel();
        BlockPos anchor = core.getBlockPos();
        if (core.getLevel() != level || core.isRemoved() || core.migrationBlocked()
                || !com.bitsson.gensokyou.block.ModelRitualAssembly.withinReach(player, anchor) || !player.mayBuild()) throw new IllegalArgumentException("permission");
        RitualMatch old = core.activeMatch();
        if (old == null) throw new IllegalArgumentException("structure_changed");
        RitualMatch match = MigrationStructure.matchLoaded(level, anchor).orElseThrow(() -> new IllegalArgumentException("structure_changed"));
        if (!old.patternId().equals(match.patternId()) || old.level() != match.level()) throw new IllegalArgumentException("structure_changed");
        if (!old.representation().equals(match.representation()) || old.layoutVersion() != match.layoutVersion()) throw new IllegalArgumentException("structure_changed");
        if (!WujinzangRecovery.get(level).unresolved(level, anchor).isEmpty()) throw new IllegalArgumentException("legacy_pending");
        if (core.existingBehaviorState(RitualBehaviors.WUJINZANG) instanceof WujinzangState history
                && history.rawVault() != null && !history.rawVault().getCompound("Orp").isEmpty()) throw new IllegalArgumentException("legacy_pending");
        CompoundTag structure = MigrationStructure.capture(level, match);
        Map<BlockPos, BlockState> cells = MigrationStructure.resolve(structure, anchor);
        cells.entrySet().removeIf(entry -> entry.getValue().isAir());
        if (match.patternId().equals(RitualBehaviors.WUJINZANG)) {
            var vault = WujinzangStorage.segments(level, old, core.getWujinzangVault());
            if (vault.size() != RitualPedestals.positions(match).size()) throw new IllegalArgumentException("ownership");
            for (var segment : vault) {
                if (segment.crystal() == null || !segment.crystal().ownedBy(level.dimension().location().toString(), anchor)) throw new IllegalArgumentException("ownership");
                if (!CrystalBlockEntity.canRestoreContents(segment.crystal().exportContents(), level.registryAccess())) throw new IllegalArgumentException("capacity");
                cells.put(segment.pos(), level.getBlockState(segment.pos()));
            }
        }
        rejectShared(level, anchor, cells.keySet());
        List<ItemStack> drops = new ArrayList<>();
        CompoundTag configs = new CompoundTag();
        boolean risk = core.burnRemainingTicks() > 0 || core.activeRecipeId() != null || core.hasMigrationSessionWork()
                || RitualBehaviors.get(match.patternId()).map(behavior -> behavior.hasMigrationWork(core)).orElse(core.isEnabled());
        for (BlockPos pos : cells.keySet()) {
            validatePosition(player, pos, true);
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof RitualCoreBlockEntity && !pos.equals(anchor)) throw new IllegalArgumentException("ownership");
            CompoundTag config = MigrationContents.export(level, be, drops);
            if (be != null) {
                CompoundTag cell = new CompoundTag();
                BlockState idle = MigrationContents.idleState(cells.get(pos), be);
                if (be instanceof CrystalBlockEntity) idle = idle.setValue(CrystalBlock.CONCEALED, true);
                cell.put("State", NbtUtils.writeBlockState(idle));
                cell.put("Config", config);
                configs.put(Long.toString(pos.subtract(anchor).asLong()), cell);
                var saved = be.saveWithFullMetadata(level.registryAccess());
                risk |= saved.getInt("BurnTime") > 0 || saved.getInt("CookTime") > 0 || saved.getInt("BrewTime") > 0;
            }
        }
        CompoundTag plan = new CompoundTag();
        plan.putString("SourceDim", level.dimension().location().toString());
        plan.putLong("Source", anchor.asLong());
        plan.put("Structure", structure);
        plan.put("Cells", configs);
        plan.put("SourceBefore", MigrationContents.snapshot(level, cells.keySet()));
        if (core.behaviorState() instanceof DollWorkshopState doll && doll.available()) plan.put("DollBefore", doll.migrationSnapshot());
        plan.put("PackDrops", MigrationContents.writeDrops(drops, level));
        ListTag flights = new ListTag();
        if (core.behaviorState() instanceof CraftSession craft) for (int id : craft.flightIds()) {
            if (!(level.getEntity(id) instanceof com.bitsson.gensokyou.entity.ZaohuaFlightItem flight)) throw new IllegalArgumentException("ownership");
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Id", flight.getUUID());
            entry.put("Entity", flight.saveWithoutId(new CompoundTag()));
            flights.add(entry);
        }
        plan.put("SourceFlights", flights);
        plan.putBoolean("Risk", risk);
        return plan;
    }

    private static String riskIdentity(RitualCoreBlockEntity core, CompoundTag plan) {
        CompoundTag identity = plan.getCompound("Structure").copy();
        identity.putBoolean("Risk", plan.getBoolean("Risk"));
        identity.putBoolean("Enabled", core.isEnabled());
        identity.put("Work", core.migrationWorkIdentity());
        if (core.behaviorState() instanceof DollWorkshopState state) {
            var workshop = plan.getCompound("DollBefore");
            identity.putLong("Epoch", workshop.getLong("Epoch"));
            identity.putLong("RunRevision", workshop.getLong("Revision"));
            ListTag tasks = new ListTag();
            for (var task : state.tasks()) {
                CompoundTag entry = new CompoundTag();
                entry.putLong("Id", task.id());
                entry.putInt("Revision", task.programRevision());
                tasks.add(entry);
            }
            identity.put("Tasks", tasks);
        }
        // Exclude changing energy/progress; the full authoritative inventory is recaptured on confirmation.
        return WujinzangRecovery.fingerprint(identity);
    }

    public static MigrationToken pack(ServerPlayer player, RitualCoreBlockEntity core, Consumer<String> checkpoint) {
        return pack(player, core, packingPlan(player, core), checkpoint);
    }

    private static MigrationToken pack(ServerPlayer player, RitualCoreBlockEntity core, CompoundTag plan, Consumer<String> checkpoint) {
        ServerLevel level = player.serverLevel();
        MigrationLedger ledger = MigrationLedger.get(level);
        MigrationLedger.Record record = ledger.begin(level, plan);
        checkpoint.accept("pack_reserved");
        WRITING.set(level);
        boolean publishing = false;
        try {
            CompoundTag before = record.data().getCompound("SourceBefore");
            closeMenus(level, positions(before));
            DollJobLedger.freezeMigration(level, record);
            RitualBehaviors.get(core.activeMatch().patternId()).ifPresent(behavior -> behavior.cancelForMigration(level, core));
            core.stop();
            for (BlockPos pos : core.pedestalPositions()) DollFlights.release(level, pos);
            // Lifecycle cleanup needs the old match; drop callbacks themselves are bypassed by detaching BEs first.
            RitualBehaviors.get(core.activeMatch().patternId()).ifPresent(behavior -> behavior.onCoreRemoved(level, core.getBlockPos(), core.activeMatch(), core));
            for (BlockPos pos : positions(before)) write(level, pos, Blocks.AIR.defaultBlockState(), null);
            checkpoint.accept("source_removed");
            CompoundTag after = MigrationContents.snapshot(level, positions(before));
            record.data().put("SourceAfter", after);
            persistWorld(level, after);
            checkpoint.accept("source_persisted");
            record.data().putBoolean("SourceCommitted", true);
            ledger.transition(level, record, MigrationLedger.Stage.PACKED);
            checkpoint.accept("pack_committed");
            for (Tag value : record.data().getList("SourceFlights", Tag.TAG_COMPOUND)) {
                var flight = level.getEntity(((CompoundTag) value).getUUID("Id"));
                if (flight != null) flight.discard();
            }
            publishing = true;
            ledger.transition(level, record, MigrationLedger.Stage.PACK_PUBLISHING);
            checkpoint.accept("pack_publish_reserved");
            List<ItemStack> drops = readDrops(level, record.data().getList("PackDrops", Tag.TAG_COMPOUND));
            drops.add(voucher(level, record));
            publish(level, BlockPos.of(record.data().getLong("Source")), record.id(), "pack", drops);
            checkpoint.accept("pack_drops_spawned");
            persistWorld(level, after);
            DollJobLedger.finishMigration(level, record, false);
            ledger.transition(level, record, MigrationLedger.Stage.SEALED);
            checkpoint.accept("sealed");
            notifyNeighbors(level, positions(before));
            return record.token();
        } catch (RuntimeException failure) {
            if (publishing || record.stage() == MigrationLedger.Stage.FROZEN) ledger.freeze(level, record, "uncertain_pack_commit");
            else rollback(level, ledger, record, "SourceBefore", MigrationLedger.Stage.CANCELLED);
            throw failure;
        } finally { WRITING.remove(); }
    }

    public static void use(ServerPlayer player, BlockPos anchor, MigrationToken token) {
        try {
            if (token == null) throw new IllegalArgumentException("invalid_token");
            ServerLevel level = player.serverLevel();
            var record = MigrationLedger.get(level).record(token.id());
            if (record == null || !record.token().equals(token) || record.stage() != MigrationLedger.Stage.SEALED) throw new IllegalArgumentException("invalid_token");
            if (!(level.getBlockEntity(anchor) instanceof PackedRitualBlockEntity packed) || !token.equals(packed.token()))
                throw new IllegalArgumentException("invalid_token");
            var destination = packed.upgradeLayout();
            var targets = expansionPlan(level, anchor, record, destination);
            List<BlockPos> obstacles = new ArrayList<>();
            for (var entry : targets.entrySet()) {
                BlockPos pos = entry.getKey();
                validatePosition(player, pos, false);
                if (pos.equals(anchor)) {
                    continue;
                }
                BlockState current = level.getBlockState(pos);
                if (current.isAir()) continue;
                if (current.hasBlockEntity() || current.getDestroySpeed(level, pos) < 0 || current.is(ModBlocks.RITUAL_CORE.get())
                        || current.is(ModBlocks.RITUAL_PEDESTAL.get())) throw new IllegalArgumentException("protected_obstacle");
                obstacles.add(pos);
            }
            rejectShared(level, anchor, targets.keySet());
            checkSupport(level, targets);
            String signature = WujinzangRecovery.fingerprint(MigrationContents.snapshot(level, targets.keySet()));
            if (!obstacles.isEmpty()) {
                Confirmation previous = confirmations(level).get(player.getUUID());
                if (previous == null || !token.id().equals(previous.token) || !anchor.equals(previous.anchor)
                        || !level.dimension().location().toString().equals(previous.dimension)
                        || previous.expires < level.getGameTime() || !previous.identity.equals(signature)) {
                    confirmations(level).put(player.getUUID(), new Confirmation(UUID.randomUUID(), level.dimension().location().toString(),
                            anchor.immutable(), token.id(), signature, level.getGameTime() + 200));
                    ModNetworking.sendMigrationConflicts(player, anchor, obstacles);
                    player.displayClientMessage(Component.translatable("msg.gensokyou.migration.obstacles"), false);
                    return;
                }
            }
            confirmations(level).remove(player.getUUID());
            expand(player, anchor, record, targets, obstacles, stage -> {}, destination);
        } catch (RuntimeException failure) { report(player, failure); }
    }

    /** Fresh cores share validation and commit, but retain their original preview as rollback evidence. */
    public static void useFresh(ServerPlayer player, BlockPos anchor, PackedRitualBlockEntity packed) {
        useFresh(player, anchor, packed, stage -> {});
    }

    /** Test seam uses the same journal and world writes as the player interaction. */
    public static void useFresh(ServerPlayer player, BlockPos anchor, PackedRitualBlockEntity packed, Consumer<String> checkpoint) {
        long phase = traceStart();
        try {
            ServerLevel level = player.serverLevel();
            if (packed.isRemoved() || packed.getLevel() != level || !packed.getBlockPos().equals(anchor)
                    || level.getBlockEntity(anchor) != packed || packed.token() != null || player.distanceToSqr(anchor.getCenter()) > 64) throw new IllegalArgumentException("invalid_token");
            var layout = com.bitsson.gensokyou.ritual.model.ModelRitualLayout.fromStructure(packed.freshStructure());
            var targets = freshTargets(layout, anchor);
            List<BlockPos> obstacles = new ArrayList<>();
            for (var entry : targets.entrySet()) {
                BlockPos pos = entry.getKey(); validatePosition(player, pos, false);
                if (pos.equals(anchor)) continue;
                BlockState current = level.getBlockState(pos);
                if (current.isAir()) continue;
                if (current.hasBlockEntity() || current.getDestroySpeed(level, pos) < 0
                        || current.is(ModBlocks.RITUAL_CORE.get()) || current.is(ModBlocks.RITUAL_PEDESTAL.get())
                        || com.bitsson.gensokyou.block.ModelRitualAssembly.isPart(current)) throw new IllegalArgumentException("protected_obstacle");
                obstacles.add(pos);
            }
            rejectShared(level, anchor, targets.keySet()); checkSupport(level, targets);
            String signature = WujinzangRecovery.fingerprint(MigrationContents.snapshot(level, targets.keySet()));
            UUID freshId = packed.freshId();
            if (freshId == null) throw new IllegalArgumentException("invalid_token");
            if (!obstacles.isEmpty()) {
                Confirmation previous = confirmations(level).get(player.getUUID());
                if (previous == null || !freshId.equals(previous.token) || !anchor.equals(previous.anchor)
                        || !level.dimension().location().toString().equals(previous.dimension)
                        || previous.expires < level.getGameTime() || !previous.identity.equals(signature)) {
                    confirmations(level).put(player.getUUID(), new Confirmation(UUID.randomUUID(), level.dimension().location().toString(), anchor.immutable(), freshId, signature, level.getGameTime() + 200));
                    ModNetworking.sendMigrationConflicts(player, anchor, obstacles);
                    player.displayClientMessage(Component.translatable("msg.gensokyou.migration.obstacles"), false); return;
                }
            }
            confirmations(level).remove(player.getUUID());
            phase = tracePhase("fresh.preflight", phase);
            CompoundTag plan = new CompoundTag(); plan.putString("SourceDim", level.dimension().location().toString()); plan.putLong("Source", anchor.asLong());
            plan.put("Structure", layout.structure()); plan.put("SourceBefore", new CompoundTag());
            CompoundTag configs = new CompoundTag(), core = new CompoundTag();
            core.put("State", NbtUtils.writeBlockState(targets.get(anchor))); core.put("Config", new CompoundTag());
            configs.put(Long.toString(BlockPos.ZERO.asLong()), core); plan.put("Cells", configs);
            var ledger = MigrationLedger.get(level); var record = ledger.beginFresh(plan);
            phase = tracePhase("fresh.ledger", phase);
            expand(player, anchor, record, targets, obstacles, checkpoint);
        } catch (RuntimeException failure) { report(player, failure); }
    }

    private static Map<BlockPos, BlockState> freshTargets(
            com.bitsson.gensokyou.ritual.model.ModelRitualLayout layout, BlockPos anchor) {
        var targets = layout.targets(anchor);
        if (layout.pattern().equals(RitualBehaviors.WUJINZANG)) {
            for (BlockPos pedestal : layout.pedestalPositions(anchor)) {
                BlockPos crystal = pedestal.above();
                if (!targets.containsKey(crystal) || !targets.get(crystal).isAir()) throw new IllegalArgumentException("template_changed");
                // Preflight and journal replay must agree on each real host written by first expansion.
                targets.put(crystal, ModBlocks.CRYSTAL.get().defaultBlockState().setValue(CrystalBlock.CONCEALED, true));
            }
        }
        return targets;
    }

    public static Map<BlockPos, BlockState> expansionPlan(ServerLevel level, BlockPos anchor, MigrationLedger.Record record) {
        return expansionPlan(level, anchor, record, record.data().contains("UpgradeLayout")
                ? ResourceLocation.parse(record.data().getString("UpgradeLayout")) : null);
    }

    public static Map<BlockPos, BlockState> expansionPlan(ServerLevel level, BlockPos anchor, MigrationLedger.Record record,
                                                       ResourceLocation upgradeLayout) {
        var facing = level.getBlockState(anchor).hasProperty(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING)
                ? com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.facing(level.getBlockState(anchor))
                : com.bitsson.gensokyou.ritual.model.ModelRitualLayout.fromStructure(
                        RitualCoreUpgrade.configuration(record, upgradeLayout).getCompound("Structure")).facing();
        CompoundTag data = RitualCoreUpgrade.orientedConfiguration(record, upgradeLayout, facing);
        var token = record.token();
        var structure = data.getCompound("Structure");
        if (!token.pattern().toString().equals(structure.getString("Pattern"))
                || upgradeLayout == null && token.level() != structure.getInt("Level"))
            throw new IllegalArgumentException("template_changed");
        Map<BlockPos, BlockState> targets = data.getBoolean("Fresh") || upgradeLayout != null
                ? freshTargets(com.bitsson.gensokyou.ritual.model.ModelRitualLayout.fromStructure(structure), anchor)
                : MigrationStructure.resolve(structure, anchor);
        CompoundTag configs = data.getCompound("Cells");
        for (String key : configs.getAllKeys()) {
            BlockPos relative = BlockPos.of(Long.parseLong(key));
            CompoundTag cell = configs.getCompound(key);
            BlockState desired = MigrationStructure.readState(cell.getCompound("State"));
            BlockPos pos = anchor.offset(relative);
            if (cell.getCompound("Config").contains("CrystalContents")) {
                if (!token.pattern().equals(RitualBehaviors.WUJINZANG) || !desired.is(ModBlocks.CRYSTAL.get())
                        || !(targets.getOrDefault(pos.below(), Blocks.AIR.defaultBlockState()).getBlock()
                                instanceof com.bitsson.gensokyou.block.RitualPedestalBlock)
                        || !CrystalBlockEntity.canRestoreContents(cell.getCompound("Config").getCompound("CrystalContents"), level.registryAccess())) throw new IllegalArgumentException("capacity");
            } else if (!targets.containsKey(pos) || targets.get(pos).getBlock() != desired.getBlock()) throw new IllegalArgumentException("template_changed");
            targets.put(pos, desired);
        }
        return targets;
    }

    /** Test seam interrupts the real persistence boundaries, not a parallel mock transaction. */
    public static void expand(ServerPlayer player, BlockPos anchor, MigrationLedger.Record record,
                              Map<BlockPos, BlockState> targets, List<BlockPos> obstacles, Consumer<String> checkpoint) {
        expand(player, anchor, record, targets, obstacles, checkpoint, record.data().contains("UpgradeLayout")
                ? ResourceLocation.parse(record.data().getString("UpgradeLayout")) : null);
    }

    public static void expand(ServerPlayer player, BlockPos anchor, MigrationLedger.Record record,
                              Map<BlockPos, BlockState> targets, List<BlockPos> obstacles, Consumer<String> checkpoint,
                              ResourceLocation upgradeLayout) {
        long phase = traceStart();
        ServerLevel level = player.serverLevel();
        MigrationLedger ledger = MigrationLedger.get(level);
        if (record.stage() != MigrationLedger.Stage.SEALED) throw new IllegalArgumentException("invalid_token");
        CompoundTag data = record.data();
        CompoundTag configuration = RitualCoreUpgrade.orientedConfiguration(record, upgradeLayout,
                com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.facing(targets.get(anchor)));
        var layout = com.bitsson.gensokyou.ritual.model.ModelRitualLayout.fromStructure(configuration.getCompound("Structure"));
        if (!targets.equals(expansionPlan(level, anchor, record, upgradeLayout))) throw new IllegalArgumentException("template_changed");
        if (upgradeLayout == null) data.remove("UpgradeLayout");
        else data.putString("UpgradeLayout", upgradeLayout.toString());
        data.putString("TargetDim", level.dimension().location().toString());
        data.putLong("Target", anchor.asLong());
        data.put("TargetBefore", MigrationContents.snapshot(level, targets.keySet()));
        List<ItemStack> drops = new ArrayList<>();
        for (BlockPos pos : obstacles) {
            var state = level.getBlockState(pos);
            if (!player.hasInfiniteMaterials() && player.hasCorrectToolForDrops(state)) {
                drops.addAll(Block.getDrops(state, level, pos, null, player, player.getMainHandItem()));
            }
        }
        data.put("UnpackDrops", MigrationContents.writeDrops(drops, level));
        ledger.transition(level, record, MigrationLedger.Stage.APPLYING);
        phase = tracePhase("expand.reserve", phase);
        checkpoint.accept("target_reserved");
        WRITING.set(level);
        boolean publishing = false;
        List<ModelRitualPlayerSafety.Relocation> relocations = List.of();
        DataComponentMap itemComponents = level.getBlockEntity(anchor) instanceof PackedRitualBlockEntity packed
                ? packed.components() : DataComponentMap.EMPTY;
        try {
            for (var entry : targets.entrySet()) write(level, entry.getKey(), entry.getValue(), null);
            com.bitsson.gensokyou.block.ModelRitualAssembly.bind(level, anchor, layout);
            phase = tracePhase("expand.blocksAndBind", phase);
            var core = (RitualCoreBlockEntity) level.getBlockEntity(anchor);
            var match = MigrationStructure.matchLoaded(level, anchor).orElseThrow(() -> new IllegalArgumentException("support"));
            if (!match.patternId().equals(layout.pattern()) || match.level() != layout.level()) throw new IllegalArgumentException("support");
            CompoundTag configs = configuration.getCompound("Cells");
            for (String key : configs.getAllKeys()) {
                BlockPos pos = anchor.offset(BlockPos.of(Long.parseLong(key)));
                CompoundTag config = configs.getCompound(key).getCompound("Config");
                BlockEntity be = level.getBlockEntity(pos);
                if (!MigrationContents.supported(be) || be == null) throw new IllegalArgumentException("unsupported_block_entity");
                if (be instanceof RitualCoreBlockEntity targetCore) {
                    if (match.patternId().equals(com.bitsson.gensokyou.Gensokyou.id("doll_orchestration_circle"))
                            && !config.getCompound("Behavior").contains("Library")) {
                        config = config.copy();
                        if (record.data().contains("SourceDim")) config.putString("SourceDim", record.data().getString("SourceDim"));
                        if (record.data().contains("Source")) config.putLong("Source", record.data().getLong("Source"));
                    }
                    targetCore.restoreMigrationConfiguration(config, match);
                    targetCore.setComponents(DataComponentMap.builder().addAll(MigrationContents.itemComponents(config, level.registryAccess()))
                            .addAll(itemComponents).set(ModDataComponents.MODEL_RITUAL_LAYOUT.get(), null)
                            .set(ModDataComponents.RITUAL_MIGRATION.get(), null).build());
                } else if (be instanceof CrystalBlockEntity crystal) {
                    if (!crystal.restoreContentsExact(config.getCompound("CrystalContents"))) throw new IllegalArgumentException("capacity");
                } else if (!(be instanceof RitualPedestalBlockEntity) && !(be instanceof ModelRitualPartBlockEntity)) be.loadWithComponents(config.copy(), level.registryAccess());
                be.getPersistentData().putUUID("RitualMigrationId", record.id());
                be.setChanged();
            }
            if (match.patternId().equals(RitualBehaviors.WUJINZANG)) {
                if (!WujinzangStorage.ensureCrystals(core, level, match, record.id())) throw new IllegalArgumentException("ownership");
            } else RitualBehaviors.get(match.patternId()).ifPresent(behavior -> behavior.onFormed(level, anchor, match));
            notifyNeighbors(level, targets.keySet());
            checkSupport(level, targets);
            for (var entry : targets.entrySet()) if (level.getBlockState(entry.getKey()).getBlock() != entry.getValue().getBlock()) throw new IllegalArgumentException("support");
            var verified = MigrationStructure.matchLoaded(level, anchor).orElseThrow(() -> new IllegalArgumentException("support"));
            if (!verified.patternId().equals(match.patternId()) || verified.level() != match.level()) throw new IllegalArgumentException("support");
            // Neighbor updates while committing cannot invent an initial redstone rise.
            core.setWasPowered(level.hasNeighborSignal(anchor));
            if (match.patternId().equals(RitualBehaviors.WUJINZANG)) {
                for (String key : configs.getAllKeys()) {
                    var config = configs.getCompound(key).getCompound("Config");
                    if (config.contains("CrystalContents")) {
                        var crystal = (CrystalBlockEntity) level.getBlockEntity(anchor.offset(BlockPos.of(Long.parseLong(key))));
                        if (!config.getCompound("CrystalContents").equals(crystal.exportContents())
                                || !crystal.ownedBy(level.dimension().location().toString(), anchor)) throw new IllegalArgumentException("capacity");
                    }
                }
            }
            relocations = ModelRitualPlayerSafety.plan(level, anchor, layout, player);
            data.put("TargetAfter", MigrationContents.snapshot(level, targets.keySet()));
            phase = tracePhase("expand.validateAndSnapshot", phase);
            checkpoint.accept("target_written");
            if (drops.isEmpty()) persistBlocks(level, data.getCompound("TargetAfter"));
            else persistWorld(level, data.getCompound("TargetAfter"));
            phase = tracePhase("expand.commitWorld", phase);
            checkpoint.accept("target_persisted");
            ledger.transition(level, record, MigrationLedger.Stage.RESTORED);
            checkpoint.accept("target_committed");
            if (!drops.isEmpty()) {
                publishing = true;
                ledger.transition(level, record, MigrationLedger.Stage.UNPACK_PUBLISHING);
                checkpoint.accept("unpack_publish_reserved");
                publish(level, anchor, record.id(), "unpack", drops);
                checkpoint.accept("unpack_drops_spawned");
                persistWorld(level, data.getCompound("TargetAfter"));
            }
            phase = tracePhase("expand.ledgerAndPublish", phase);
            ledger.transition(level, record, MigrationLedger.Stage.COMPLETED);
            if (core.behaviorState() instanceof DollWorkshopState doll) doll.bindContext(core);
            checkpoint.accept("completed");
            targets.keySet().forEach(level::invalidateCapabilities);
            tracePhase("expand.finish", phase);
        } catch (RuntimeException failure) {
            // Terminal compaction has intentionally discarded rollback inventories. A diagnostic
            // callback after the durable receipt must never turn completion into an empty rollback.
            if (record.stage() == MigrationLedger.Stage.COMPLETED) throw failure;
            if (publishing || record.stage() == MigrationLedger.Stage.FROZEN) ledger.freeze(level, record, "uncertain_unpack_commit");
            else rollback(level, ledger, record, "TargetBefore", data.getBoolean("Fresh")
                    ? MigrationLedger.Stage.CANCELLED : MigrationLedger.Stage.SEALED);
            throw failure;
        } finally { WRITING.remove(); }
        relocations.forEach(ModelRitualPlayerSafety.Relocation::apply);
    }

    private static void rollback(ServerLevel level, MigrationLedger ledger, MigrationLedger.Record record, String key, MigrationLedger.Stage next) {
        try {
            CompoundTag before = record.data().getCompound(key);
            for (BlockPos pos : positions(before)) {
                CompoundTag cell = before.getCompound(Long.toString(pos.asLong()));
                write(level, pos, MigrationStructure.readState(cell.getCompound("State")), cell.contains("BE") ? cell.getCompound("BE") : null);
            }
            persistWorld(level, before);
            if (next == MigrationLedger.Stage.SEALED) {
                record.data().remove("TargetDim");
                record.data().remove("Target");
                record.data().remove("TargetBefore");
                record.data().remove("TargetAfter");
                record.data().remove("UpgradeLayout");
                record.data().remove("UnpackDrops");
            }
            if (key.equals("SourceBefore")) DollJobLedger.finishMigration(level, record, true);
            ledger.transition(level, record, next);
            notifyNeighbors(level, positions(before));
        } catch (RuntimeException rollbackFailure) {
            Gensokyou.LOGGER.error("Ritual migration rollback could not be confirmed", rollbackFailure);
            ledger.freeze(level, record, "rollback_persistence_failed");
        }
    }

    private static void write(ServerLevel level, BlockPos pos, BlockState state, CompoundTag beTag) {
        // Removing a BE first prevents vanilla/container onRemove from publishing uncommitted drops.
        level.removeBlockEntity(pos);
        if (level.getBlockState(pos) != state && !level.setBlock(pos, state, WRITE_FLAGS)) throw new IllegalStateException("write_failed");
        if (beTag != null) {
            var restored = BlockEntity.loadStatic(pos, state, beTag.copy(), level.registryAccess());
            if (restored == null) throw new IllegalStateException("write_failed");
            level.setBlockEntity(restored);
        } else if (state.hasBlockEntity() && level.getBlockEntity(pos) == null && state.getBlock() instanceof EntityBlock factory) {
            BlockEntity created = factory.newBlockEntity(pos, state);
            if (created == null) throw new IllegalStateException("write_failed");
            level.setBlockEntity(created);
        }
        level.invalidateCapabilities(pos);
    }

    private static final boolean TRACE_PERSISTENCE = Boolean.getBoolean("gensokyou.modelRitualPerfSupplement");

    private static long traceStart() { return TRACE_PERSISTENCE ? System.nanoTime() : 0; }

    private static long tracePhase(String name, long start) {
        if (!TRACE_PERSISTENCE) return 0;
        long end = System.nanoTime();
        Gensokyou.LOGGER.info("[RITUAL-PERF] migration phase={} ms={}", name, (end - start) / 1e6);
        return System.nanoTime();
    }

    public static void persistWorld(ServerLevel level, CompoundTag expected) {
        long phase = traceStart();
        level.save(null, true, false);
        phase = tracePhase("persist.levelSave", phase);
        level.getChunkSource().chunkMap.flushWorker();
        phase = tracePhase("persist.flush", phase);
        verifyPersisted(level, expected);
        tracePhase("persist.readVerify", phase);
    }

    /** Block-only targets have no entity publication to persist. Never force-load an absent chunk. */
    public static void persistBlocks(ServerLevel level, CompoundTag expected) {
        long phase = traceStart();
        Set<ChunkPos> positions = new LinkedHashSet<>();
        for (BlockPos pos : positions(expected)) positions.add(new ChunkPos(pos));
        var writes = new ArrayList<java.util.concurrent.CompletableFuture<Void>>();
        var storage = level.getChunkSource().chunkMap;
        for (ChunkPos pos : positions) {
            var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null) throw new IllegalArgumentException("unloaded");
            level.getPoiManager().flush(pos);
            CompoundTag saved = net.minecraft.world.level.chunk.storage.ChunkSerializer.write(level, chunk);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.ChunkDataEvent.Save(chunk, level, saved));
            writes.add(storage.write(pos, saved));
            // Leave vanilla's dirty flag intact: its later autosave still owns its normal bookkeeping.
        }
        writes.forEach(java.util.concurrent.CompletableFuture::join);
        phase = tracePhase("persist.targetChunks", phase);
        storage.flushWorker();
        phase = tracePhase("persist.flush", phase);
        verifyPersisted(level, expected);
        tracePhase("persist.readVerify", phase);
    }

    private record SavedChunk(CompoundTag data, Map<Long, CompoundTag> entities) {}

    private static void verifyPersisted(ServerLevel level, CompoundTag expected) {
        Map<ChunkPos, SavedChunk> chunks = new HashMap<>();
        for (BlockPos pos : positions(expected)) {
            SavedChunk saved = chunks.computeIfAbsent(new ChunkPos(pos), key -> {
                CompoundTag chunk = level.getChunkSource().chunkMap.read(key).join()
                        .orElseThrow(() -> new IllegalStateException("persistence_failed"));
                Map<Long, CompoundTag> entities = new HashMap<>();
                for (Tag value : chunk.getList("block_entities", Tag.TAG_COMPOUND)) {
                    CompoundTag candidate = ((CompoundTag) value).copy();
                    candidate.remove("keepPacked");
                    long at = BlockPos.asLong(candidate.getInt("x"), candidate.getInt("y"), candidate.getInt("z"));
                    if (entities.put(at, candidate) != null) throw new IllegalStateException("Duplicate persisted block entity at " + BlockPos.of(at));
                }
                return new SavedChunk(chunk, entities);
            });
            CompoundTag chunk = saved.data();
            CompoundTag cell = expected.getCompound(Long.toString(pos.asLong()));
            if (!cell.getCompound("State").equals(savedState(chunk, pos))) {
                throw new IllegalStateException("Persisted state differs at " + pos + ": expected " + cell.getCompound("State") + ", saved " + savedState(chunk, pos));
            }
            CompoundTag savedBE = saved.entities().get(pos.asLong());
            if (cell.contains("BE") ? !cell.getCompound("BE").equals(savedBE) : savedBE != null) {
                throw new IllegalStateException("Persisted block entity differs at " + pos + ": expected keys "
                        + cell.getCompound("BE").getAllKeys() + ", saved keys " + (savedBE == null ? Set.of() : savedBE.getAllKeys()));
            }
        }
    }

    static CompoundTag savedState(CompoundTag chunk, BlockPos pos) {
        for (Tag value : chunk.getList("sections", Tag.TAG_COMPOUND)) {
            CompoundTag section = (CompoundTag) value;
            if (section.getByte("Y") != pos.getY() >> 4) continue;
            CompoundTag states = section.getCompound("block_states");
            ListTag palette = states.getList("palette", Tag.TAG_COMPOUND);
            if (palette.isEmpty()) break;
            if (palette.size() == 1) return palette.getCompound(0);
            int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
            int index = (pos.getY() & 15) * 256 + (pos.getZ() & 15) * 16 + (pos.getX() & 15);
            int perLong = 64 / bits;
            long[] packed = states.getLongArray("data");
            int stateIndex = (int) (packed[index / perLong] >>> (index % perLong * bits) & (1L << bits) - 1);
            return palette.getCompound(stateIndex);
        }
        return NbtUtils.writeBlockState(Blocks.AIR.defaultBlockState());
    }

    private static void validatePosition(ServerPlayer player, BlockPos pos, boolean breaking) {
        ServerLevel level = player.serverLevel();
        if (!level.hasChunkAt(pos)) throw new IllegalArgumentException("unloaded");
        if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(player, pos)
                || !player.mayBuild() || level.isDebug() || reserved(level, pos)
                || com.bitsson.gensokyou.worldgen.forest.ForestSites.isProtected(level, pos)) throw new IllegalArgumentException("permission");
        if (WujinzangRecovery.get(level).blocked(level, pos, null)) throw new IllegalArgumentException("legacy_pending");
        if (breaking) {
            CHECKING_PERMISSIONS.set(true);
            try {
                if (NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, level.getBlockState(pos), player)).isCanceled()) throw new IllegalArgumentException("permission");
            } finally { CHECKING_PERMISSIONS.remove(); }
        } else {
            if (NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(level.dimension(), level, pos),
                    level.getBlockState(pos.below()), player)).isCanceled()) throw new IllegalArgumentException("permission");
            if (!level.getBlockState(pos).isAir() && NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, level.getBlockState(pos), player)).isCanceled()) throw new IllegalArgumentException("permission");
        }
    }

    private static void rejectShared(ServerLevel level, BlockPos anchor, Collection<BlockPos> cells) {
        Set<BlockPos> actual = new HashSet<>(cells);
        int radius = com.bitsson.gensokyou.ritual.model.ModelRitualLayout.all().stream()
                .mapToInt(com.bitsson.gensokyou.ritual.model.ModelRitualLayout::radiusXZ).max().orElse(0) * 2 + 1;
        // Inspect loaded chunk BEs as well as the runtime registry: a freshly placed core may not be registered yet.
        Set<RitualCoreBlockEntity> candidates = new HashSet<>(RitualCoreRegistry.formedWithin(level, anchor, radius, null));
        for (int x = (anchor.getX() - radius) >> 4; x <= (anchor.getX() + radius) >> 4; x++) {
            for (int z = (anchor.getZ() - radius) >> 4; z <= (anchor.getZ() + radius) >> 4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk != null) for (BlockEntity be : chunk.getBlockEntities().values()) if (be instanceof RitualCoreBlockEntity core) candidates.add(core);
            }
        }
        for (var other : candidates) {
            if (other.getBlockPos().equals(anchor)) continue;
            var match = MigrationStructure.matchLoaded(level, other.getBlockPos()).orElse(null);
            if (match == null) continue;
            for (var positions : match.keyedPositions().values()) for (BlockPos pos : positions) {
                if (actual.contains(pos) && !level.getBlockState(pos).isAir()) throw new IllegalArgumentException("ownership");
            }
        }
    }

    public static void checkSupport(ServerLevel level, Map<BlockPos, BlockState> targets) {
        LevelReader view = (LevelReader) Proxy.newProxyInstance(LevelReader.class.getClassLoader(), new Class<?>[]{LevelReader.class}, (proxy, method, args) -> {
            if (args != null && args.length == 1 && args[0] instanceof BlockPos pos) {
                if (method.getName().equals("getBlockState")) return targets.getOrDefault(pos, level.getBlockState(pos));
                if (method.getName().equals("getFluidState")) return targets.getOrDefault(pos, level.getBlockState(pos)).getFluidState();
                if (method.getName().equals("getBlockEntity") && targets.containsKey(pos)) return null;
            }
            try { return method.invoke(level, args); }
            catch (InvocationTargetException failure) { throw failure.getCause(); }
        });
        for (var entry : targets.entrySet()) {
            var state = entry.getValue();
            if (!state.canSurvive(view, entry.getKey()) || state.getBlock() instanceof FallingBlock
                    && FallingBlock.isFree(view.getBlockState(entry.getKey().below()))) throw new IllegalArgumentException("support");
        }
    }

    private static void closeMenus(ServerLevel level, Collection<BlockPos> positions) {
        for (ServerPlayer player : List.copyOf(level.players())) {
            var menu = player.containerMenu;
            boolean related = menu instanceof RitualCoreMenu core && positions.contains(core.pos())
                    || menu instanceof WujinzangTerminalMenu terminal && positions.contains(terminal.pos())
                    || menu instanceof CrystalStorageMenu crystal && positions.contains(crystal.pos())
                    || menu.slots.stream().anyMatch(slot -> slot.container instanceof BlockEntity be && positions.contains(be.getBlockPos()));
            if (related) player.closeContainer();
        }
    }

    private static List<ItemStack> readDrops(ServerLevel level, ListTag list) {
        List<ItemStack> result = new ArrayList<>();
        for (Tag value : list) result.add(ItemStack.parse(level.registryAccess(), value).orElseThrow(() -> new IllegalArgumentException("capacity")));
        return result;
    }

    /** Only records with a durable pre-publication boundary may resume. Never replay an uncertain outbox. */
    public static boolean reconcile(MinecraftServer server, MigrationLedger.Record record) {
        if (record.stage() != MigrationLedger.Stage.FROZEN || !record.data().getString("Reason").startsWith("interrupted_")) return false;
        var data = record.data();
        try { com.bitsson.gensokyou.ritual.model.ModelRitualLayout.fromStructure(data.getCompound("Structure")); }
        catch (IllegalArgumentException retiredRepresentation) { return false; }
        var interrupted = MigrationLedger.Stage.valueOf(data.getString("InterruptedStage"));
        boolean target = data.contains("TargetDim");
        var dimension = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.parse(data.getString(target ? "TargetDim" : "SourceDim")));
        ServerLevel level = server.getLevel(dimension);
        if (level == null) return false;
        var before = data.getCompound(target ? "TargetBefore" : "SourceBefore");
        if (positions(before).stream().anyMatch(pos -> !level.hasChunkAt(pos))) return false;
        var ledger = MigrationLedger.get(level);
        WRITING.set(level);
        try {
            if ((interrupted == MigrationLedger.Stage.PACKING || interrupted == MigrationLedger.Stage.APPLYING)
                    && before.equals(MigrationContents.snapshot(level, positions(before)))) {
                // No world write survived. Confirm disk as well before releasing the reservation.
                persistWorld(level, before);
                if (target) {
                    data.remove("TargetDim");
                    data.remove("Target");
                    data.remove("TargetBefore");
                    data.remove("TargetAfter");
                }
                ledger.transition(level, record, target && !data.getBoolean("Fresh")
                        ? MigrationLedger.Stage.SEALED : MigrationLedger.Stage.CANCELLED);
                return true;
            }
            if (interrupted != MigrationLedger.Stage.PACKED && interrupted != MigrationLedger.Stage.RESTORED) return false;
            CompoundTag after = data.getCompound(target ? "TargetAfter" : "SourceAfter");
            if (after.isEmpty() || !after.equals(MigrationContents.snapshot(level, positions(after)))) return false;
            boolean emptyPublication = target && data.getList("UnpackDrops", Tag.TAG_COMPOUND).isEmpty();
            if (emptyPublication) {
                persistBlocks(level, after);
                ledger.transition(level, record, MigrationLedger.Stage.COMPLETED);
                positions(after).forEach(level::invalidateCapabilities);
                return true;
            }
            persistWorld(level, after);
            // The old durable stage proves publication never began; save a new outbox reservation first.
            ledger.transition(level, record, target ? MigrationLedger.Stage.UNPACK_PUBLISHING : MigrationLedger.Stage.PACK_PUBLISHING);
            List<ItemStack> drops = readDrops(level, data.getList(target ? "UnpackDrops" : "PackDrops", Tag.TAG_COMPOUND));
            if (!target) drops.add(voucher(level, record));
            publish(level, BlockPos.of(data.getLong(target ? "Target" : "Source")), record.id(), target ? "unpack" : "pack", drops);
            persistWorld(level, after);
            ledger.transition(level, record, target ? MigrationLedger.Stage.COMPLETED : MigrationLedger.Stage.SEALED);
            positions(after).forEach(level::invalidateCapabilities);
            return true;
        } catch (RuntimeException failure) {
            ledger.freeze(level, record, "uncertain_reconciliation");
            Gensokyou.LOGGER.error("Migration {} reconciliation failed", record.id(), failure);
            return false;
        } finally { WRITING.remove(); }
    }

    private static void publish(ServerLevel level, BlockPos anchor, UUID id, String phase, List<ItemStack> drops) {
        PUBLISHING.set(true);
        try {
        int index = 0;
        for (ItemStack stack : drops) {
            ItemStack remaining = stack.copy();
            while (!remaining.isEmpty()) {
                ItemStack split = remaining.split(Math.min(remaining.getCount(), remaining.getMaxStackSize()));
                ItemEntity entity = new ItemEntity(level, anchor.getX() + .5, anchor.getY() + .5, anchor.getZ() + .5, split);
                entity.setUUID(UUID.nameUUIDFromBytes((id + ":" + phase + ":" + index++).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                entity.setDefaultPickUpDelay();
                if (!level.addFreshEntity(entity)) throw new IllegalStateException("write_failed");
            }
        }
        } finally { PUBLISHING.remove(); }
    }

    private static List<BlockPos> positions(CompoundTag snapshot) {
        return snapshot.getAllKeys().stream().map(key -> BlockPos.of(Long.parseLong(key))).sorted(Comparator.<BlockPos>comparingInt(BlockPos::getY)
                .thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getX)).toList();
    }

    private static void notifyNeighbors(ServerLevel level, Collection<BlockPos> positions) {
        for (BlockPos pos : positions) {
            level.updateNeighborsAt(pos, level.getBlockState(pos).getBlock());
            level.getBlockState(pos).updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
        }
    }

    public static void report(ServerPlayer player, RuntimeException failure) {
        String reason = failure.getMessage();
        Component detail = switch (reason == null ? "" : reason) {
            case "permission" -> Component.translatable("msg.gensokyou.migration.permission");
            case "unloaded" -> Component.translatable("msg.gensokyou.migration.unloaded");
            case "legacy_pending" -> Component.translatable("msg.gensokyou.migration.legacy_pending");
            case "ownership" -> Component.translatable("msg.gensokyou.migration.ownership");
            case "capacity" -> Component.translatable("msg.gensokyou.migration.capacity");
            case "template_changed" -> Component.translatable("msg.gensokyou.migration.template_changed");
            case "unsupported_block_entity" -> Component.translatable("msg.gensokyou.migration.unsupported_block_entity");
            case "invalid_token" -> Component.translatable("msg.gensokyou.migration.invalid_token");
            case "support" -> Component.translatable("msg.gensokyou.migration.support");
            case "unsafe_player_position" -> Component.translatable("msg.gensokyou.migration.unsafe_player_position");
            case "protected_obstacle" -> Component.translatable("msg.gensokyou.migration.protected_obstacle");
            case "structure_changed", "confirmation_changed" -> Component.translatable("msg.gensokyou.migration.structure_changed");
            default -> Component.translatable("msg.gensokyou.migration.persistence_failed");
        };
        player.displayClientMessage(Component.translatable("msg.gensokyou.migration.failed", detail), false);
        if (!(failure instanceof IllegalArgumentException)) Gensokyou.LOGGER.error("Ritual migration failed for {}", player.getUUID(), failure);
    }
}
