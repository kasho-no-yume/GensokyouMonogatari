package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.CrystalBlock;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.menu.*;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.WujinzangStorage;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.*;
import java.util.function.Consumer;

/** Every tier exercises the actual crystal inventories without legacy patterns. */
public final class WujinzangModelGameTests {
    private static final int FLAGS = 2 | 16 | 32;
    public static Collection<TestFunction> tests() {
        List<TestFunction> result = new ArrayList<>();
        result.add(test("lighting_unloaded", WujinzangModelGameTests::lighting));
        for (int tier = 0; tier <= 5; tier++) {
            int t = tier;
            result.add(test("t" + t + "_storage_reload", h -> storage(h, t)));
            result.add(test("t" + t + "_migration", h -> migration(h, t)));
            result.add(test("t" + t + "_protection", h -> protection(h, t)));
            result.add(test("t" + t + "_flat_ground", h -> groundClearance(h, t)));
        }
        // Reuse the original ordinary-inventory/menu contracts after changing
        // shared model capabilities and the real-crystal migration transaction.
        result.add(new TestFunction("wujinzangShared", "gensokyou_model_only:wujinzang_shared_chinkon_menu",
                "gensokyou_model_only:test/model_ritual", 400, 0, true,
                ChinkonMonumentGameTests::placedMonumentOffersAndExistingCoreMenu));
        result.add(new TestFunction("wujinzangShared", "gensokyou_model_only:wujinzang_shared_kagutsuchi_migration",
                "gensokyou_model_only:test/model_ritual", 400, 0, true, h -> KagutsuchiModelGameTests.migration(h, 0)));
        return result;
    }
    private static void lighting(GameTestHelper h) {
        net.minecraft.world.level.BlockGetter unavailable = new net.minecraft.world.level.BlockGetter() {
            @Override public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos pos) { throw new AssertionError("lighting read ownership"); }
            @Override public net.minecraft.world.level.block.state.BlockState getBlockState(BlockPos pos) { throw new AssertionError("lighting requested a chunk"); }
            @Override public net.minecraft.world.level.material.FluidState getFluidState(BlockPos pos) { throw new AssertionError("lighting read world fluid"); }
            @Override public int getHeight() { return 384; }
            @Override public int getMinBuildHeight() { return -64; }
        };
        for (var state : List.of(ModBlocks.WUJINZANG_VAULT.get().defaultBlockState(),
                ModBlocks.WUJINZANG_VAULT_PART.get().defaultBlockState(), ModBlocks.WUJINZANG_VAULT_TRAY.get().defaultBlockState(),
                ModBlocks.WUJINZANG_VAULT_PEDESTAL.get().defaultBlockState())) {
            h.assertValueEqual(state.getLightBlock(unavailable, BlockPos.ZERO), 0, "model proxies do not block light");
            h.assertTrue(state.propagatesSkylightDown(unavailable, BlockPos.ZERO), "skylight never resolves ownership");
            h.assertTrue(state.getOcclusionShape(unavailable, BlockPos.ZERO).isEmpty(), "occlusion never resolves ownership");
        }
        h.succeed();
    }
    private static TestFunction test(String name, Consumer<GameTestHelper> action) {
        return new TestFunction("wujinzangModel", "gensokyou_model_only:wujinzang_" + name,
                "gensokyou_model_only:test/model_ritual", 400, 0, true,
                h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> action.accept(h)));
    }
    public static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:wujinzang_vault" + (tier == 0 ? "" : "_t" + tier));
    }
    public static void tick(RitualCoreBlockEntity core, int count) {
        for (int i = 0; i < count; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }
    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var p = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "vault-model")) {
            @Override public void displayClientMessage(Component message, boolean actionBar) {
                Gensokyou.LOGGER.info("[WUJINZANG-TEST-MESSAGE] {}", message.getString());
            }
        };
        p.getAbilities().mayBuild = true; p.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        return p;
    }
    private static PackedRitualBlockEntity fresh(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        var w = h.getLevel(); var l = layout(tier);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(w, at);
        for (var pos : l.targets(at).keySet()) w.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        w.setBlock(at.below(), Blocks.STONE.defaultBlockState(), FLAGS);
        player.setItemInHand(InteractionHand.MAIN_HAND, l.coreStack());
        player.gameMode.useItemOn(player, w, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
        h.assertTrue(w.getBlockEntity(at) instanceof PackedRitualBlockEntity && player.getMainHandItem().isEmpty(), "shared core places its own tier preview");
        var occupied = l.targets(at).keySet().stream().filter(pos -> !pos.equals(at) && !w.getBlockState(pos).isAir()).limit(8)
                .map(pos -> pos.subtract(at) + "=" + w.getBlockState(pos)).toList();
        h.assertTrue(occupied.isEmpty(), "fixture clearance: " + occupied);
        return (PackedRitualBlockEntity) w.getBlockEntity(at);
    }
    private static RitualCoreBlockEntity build(GameTestHelper h, int tier, BlockPos at, FakePlayer player) {
        h.assertTrue(RitualPatternLoader.all().isEmpty(), "no old template is available");
        RitualMigration.useFresh(player, at, fresh(h, tier, at, player));
        h.assertTrue(h.getLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity, "fresh model expands");
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "model forms independently");
        h.assertValueEqual(core.pedestalPositions(), layout(tier).pedestalPositions(at), "one authored logical order");
        verifyCrystals(h, core, tier, false);
        return core;
    }
    private static void verifyCrystals(GameTestHelper h, RitualCoreBlockEntity core, int tier, boolean visible) {
        var w = h.getLevel(); var segments = WujinzangStorage.segments(w, core.activeMatch(), core.getWujinzangVault());
        h.assertValueEqual(segments.size(), 4 << tier, "all crystal segments exist");
        for (var segment : segments) {
            var crystal = segment.crystal();
            h.assertTrue(crystal != null && crystal.segment() == segment.index()
                    && crystal.ownedBy(w.dimension().location().toString(), core.getBlockPos()), "real host ownership and index");
            h.assertValueEqual(w.getBlockState(segment.pos()).getValue(CrystalBlock.CONCEALED), !visible, "visibility follows enable state");
            h.assertTrue(((RitualPedestalBlockEntity) w.getBlockEntity(core.pedestalPositions().get(segment.index()))).getHeld().isEmpty(), "crystal never occupies the offering inventory");
            var offset = WujinzangCrystalAttachment.offset(w, segment.pos());
            h.assertValueEqual(offset, WujinzangCrystalAttachment.offset(layout(tier).logicalSlotAt(segment.index())), "actual crystal uses authored attachment");
            var sync = crystal.getUpdateTag(w.registryAccess());
            h.assertTrue(sync.getAllKeys().equals(Set.of("OwnerDim", "OwnerPos", "Segment")), "binding sync carries no inventory, modes or recovery credentials");
            var clientCopy = new CrystalBlockEntity(segment.pos(), crystal.getBlockState());
            clientCopy.handleUpdateTag(sync, w.registryAccess());
            h.assertTrue(clientCopy.ownedBy(crystal.ownerDim(), core.getBlockPos()) && clientCopy.segment() == segment.index(), "client reads the same binding");
            clientCopy.handleUpdateTag(new net.minecraft.nbt.CompoundTag(), w.registryAccess());
            h.assertTrue(!clientCopy.hasOwner() && clientCopy.segment() == -1, "empty detach sync clears the old attachment");
        }
    }
    public static void start(GameTestHelper h, RitualCoreBlockEntity core, FakePlayer player) {
        core.receive(core.getCapacity());
        player.containerMenu = new WujinzangTerminalMenu(1, player.getInventory(), core.getBlockPos());
        h.assertTrue(player.containerMenu.clickMenuButton(player, RitualCoreMenu.BUTTON_START), "original terminal starts the vault");
        tick(core, 1);
    }
    private static IItemHandler handler(ServerLevel w, BlockPos at) {
        return Objects.requireNonNull(w.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
    }
    private static void groundClearance(GameTestHelper h, int tier) {
        var w = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var p = actor(w, at);
        var l = layout(tier); var packed = fresh(h, tier, at, p); var originalStructure = packed.freshStructure();
        Set<BlockPos> foundation = new HashSet<>();
        for (var offset : BlockPos.betweenClosed((int) Math.floor(l.bounds().minX), -2, (int) Math.floor(l.bounds().minZ),
                (int) Math.ceil(l.bounds().maxX), -1, (int) Math.ceil(l.bounds().maxZ))) {
            BlockPos pos = at.offset(offset); foundation.add(pos);
            w.setBlock(pos, Blocks.STONE.defaultBlockState(), FLAGS);
        }
        var preview = MigrationPreview.decode(packed.getUpdateTag(w.registryAccess()).getCompound("Preview"));
        h.assertTrue(!preview.isEmpty() && MigrationPreview.classify(at, preview, w::getBlockState, w::hasChunkAt).conflicts().isEmpty(),
                "solid flat ground produces no decorative conflict outlines");
        RitualMigration.persistWorld(w, MigrationContents.snapshot(w, Set.of(at)));
        ModelRitualGameTests.reloadBEs(w, Set.of(at));
        packed = (PackedRitualBlockEntity) w.getBlockEntity(at);
        h.assertValueEqual(packed.freshStructure(), originalStructure, "saved previews retain their published identity");
        RitualMigration.useFresh(p, at, packed);
        h.assertTrue(w.getBlockEntity(at) instanceof RitualCoreBlockEntity, "first confirmation expands directly on flat ground");
        var core = (RitualCoreBlockEntity) w.getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "all physical model parts form above the foundation");
        verifyCrystals(h, core, tier, false); start(h, core, p);
        h.assertTrue(handler(w, at).insertItem(0, new ItemStack(Items.DIAMOND, 37), false).isEmpty(), "flat-ground vault uses real storage");
        var token = RitualMigration.pack(p, core, phase -> {});
        w.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        ((PackedRitualBlockEntity) w.getBlockEntity(at)).setToken(token);
        RitualMigration.use(p, at, token);
        h.assertTrue(w.getBlockEntity(at) instanceof RitualCoreBlockEntity, "migration expands on the same flat ground without a second confirmation");
        core = (RitualCoreBlockEntity) w.getBlockEntity(at); tick(core, 20);
        verifyCrystals(h, core, tier, false);
        h.assertValueEqual(WujinzangStorage.aggregate(w, core.activeMatch()).stream().mapToLong(WujinzangStorage.Agg::count).sum(),
                37L, "flat-ground migration conserves real crystal contents");
        h.assertTrue(foundation.stream().allMatch(pos -> w.getBlockState(pos).is(Blocks.STONE)), "preview, expansion and migration preserve every foundation block");
        Gensokyou.LOGGER.info("[WUJINZANG-MODEL] T{} flat-ground/preview/reload/migration PASS", tier); h.succeed();
    }
    static void storage(GameTestHelper h, int tier) {
        var w = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var p = actor(w, at);
        var core = build(h, tier, at, p); start(h, core, p); verifyCrystals(h, core, tier, true);
        var input = handler(w, at);
        var body = layout(tier).cells().values().stream().filter(c -> c.slot() < 0 && !c.offset().equals(BlockPos.ZERO)).findFirst().orElseThrow();
        var bodyInput = handler(w, at.offset(body.offset()));
        h.assertValueEqual(bodyInput.getSlots(), 0, "empty warehouse has no aggregate entries");
        h.assertTrue(bodyInput.isItemValid(0, new ItemStack(Items.IRON_INGOT)), "body retains the empty warehouse insertion contract");
        h.assertTrue(bodyInput.insertItem(0, new ItemStack(Items.IRON_INGOT, 32), true).isEmpty(), "empty warehouse simulation accepts the first item");
        h.assertValueEqual(bodyInput.getSlots(), 0, "simulation leaves the real crystals empty");
        h.assertTrue(bodyInput.insertItem(0, new ItemStack(Items.IRON_INGOT, 32), false).isEmpty(), "body automation can fill an empty real warehouse");
        h.assertTrue(input.insertItem(0, new ItemStack(Items.IRON_INGOT, 32), false).isEmpty(), "original core warehouse accepts typed inventory");
        for (int i = 0; i < core.pedestalPositions().size(); i++) {
            var seat = handler(w, core.pedestalPositions().get(i));
            var paper = new ItemStack(Items.PAPER, 3); paper.set(DataComponents.CUSTOM_NAME, Component.literal("seat " + i));
            h.assertValueEqual(seat.getSlots(), 1, "crystal stands keep their original single offering inventory");
            h.assertValueEqual(seat.insertItem(0, paper, false).getCount(), 2, "one item per stand");
            var returned = seat.extractItem(0, 3, false);
            h.assertTrue(returned.getCount() == 1 && ItemStack.isSameItemSameComponents(returned, paper), "each stand returns its own exact item");
        }
        var named = new ItemStack(Items.DIAMOND_SWORD); named.set(DataComponents.CUSTOM_NAME, Component.literal("vault T" + tier));
        h.assertTrue(input.insertItem(0, named, false).isEmpty(), "component item uses total mode");
        var segments = WujinzangStorage.segments(w, core.activeMatch(), core.getWujinzangVault());
        h.assertTrue(segments.stream().anyMatch(s -> s.group() == WujinzangStorage.GROUP_TYPED)
                && segments.stream().anyMatch(s -> s.group() == WujinzangStorage.GROUP_TOTAL), "both real crystal modes are retained");
        long before = core.getStored(); tick(core, 20);
        h.assertValueEqual(before - core.getStored(), RitualCoreBlockEntity.wujinzangDrain(tier), "unchanged per-second cost");
        var occupied = new HashSet<>(layout(tier).targets(at).keySet());
        segments.forEach(s -> occupied.add(s.pos()));
        RitualMigration.persistWorld(w, MigrationContents.snapshot(w, occupied)); ModelRitualGameTests.reloadBEs(w, occupied);
        var restored = (RitualCoreBlockEntity) w.getBlockEntity(at); tick(restored, 20);
        h.assertTrue(input.insertItem(0, new ItemStack(Items.GOLD_INGOT), false).getCount() == 1, "old handler cannot reach a reloaded owner");
        h.assertTrue(bodyInput.getSlots() == 0 && bodyInput.insertItem(0, new ItemStack(Items.GOLD_INGOT), false).getCount() == 1, "old body handler cannot reach replacement BEs");
        verifyCrystals(h, restored, tier, true);
        h.assertValueEqual(WujinzangStorage.aggregate(w, restored.activeMatch()).stream().mapToLong(WujinzangStorage.Agg::count).sum(), 65L, "save/reload conserves both modes");
        var first = WujinzangStorage.extract(w, restored.activeMatch(), new ItemStack(Items.IRON_INGOT), 64);
        var second = WujinzangStorage.extract(w, restored.activeMatch(), new ItemStack(Items.IRON_INGOT), 64);
        h.assertValueEqual(first.getCount(), 64, "first consumer gets the last stack"); h.assertTrue(second.isEmpty(), "second consumer cannot duplicate it");
        h.assertTrue(ItemStack.isSameItemSameComponents(named, WujinzangStorage.extract(w, restored.activeMatch(), named, 1)), "components round-trip exactly");
        restored.stop(); tick(restored, 1); verifyCrystals(h, restored, tier, false);
        var terminal = new WujinzangTerminalMenu(2, p.getInventory(), at);
        terminal.setCarried(new ItemStack(Items.GOLD_INGOT));
        terminal.handleClick(p, com.bitsson.gensokyou.network.CrystalStorageClickPayload.PUT_ALL, ItemStack.EMPTY);
        h.assertValueEqual(terminal.getCarried().getCount(), 1, "stopped terminal refuses storage writes");
        var upper = layout(tier).logicalSlotAt((4 << tier) - 1).cell();
        p.setPos(at.getX() + upper.getX(), at.getY() + upper.getY(), at.getZ() + upper.getZ());
        h.assertTrue(terminal.stillValid(p), "terminal remains usable from upper model floors");
        p.setPos(at.getX() + 100, at.getY(), at.getZ());
        h.assertFalse(terminal.stillValid(p), "leaving the building closes the terminal");
        Gensokyou.LOGGER.info("[WUJINZANG-MODEL] T{} storage/typed-total/reload/conservation PASS", tier); h.succeed();
    }
    private static void migration(GameTestHelper h, int tier) {
        var w = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var p = actor(w, at);
        var core = build(h, tier, at, p); start(h, core, p);
        handler(w, at).insertItem(0, new ItemStack(Items.DIAMOND, 37), false);
        var named = new ItemStack(Items.DIAMOND_SWORD); named.set(DataComponents.CUSTOM_NAME, Component.literal("migrated T" + tier));
        handler(w, at).insertItem(0, named, false);
        var old = handler(w, at); var token = RitualMigration.pack(p, core, phase -> {});
        h.assertTrue(old.getSlots() == 0 && w.getBlockState(at).isAir(), "packing removes the old host and invalidates automation");
        w.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        ((PackedRitualBlockEntity) w.getBlockEntity(at)).setToken(token); RitualMigration.use(p, at, token);
        var restored = (RitualCoreBlockEntity) w.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(MigrationLedger.get(w).record(token.id()).stage(), MigrationLedger.Stage.COMPLETED, "same credential commits once");
        h.assertFalse(restored.isEnabled(), "migration returns idle"); verifyCrystals(h, restored, tier, false);
        h.assertValueEqual(WujinzangStorage.aggregate(w, restored.activeMatch()).stream().mapToLong(WujinzangStorage.Agg::count).sum(), 38L, "real crystal inventory survives migration once");
        h.assertTrue(ItemStack.isSameItemSameComponents(named, WujinzangStorage.extract(w, restored.activeMatch(), named, 1)), "total-mode component item survives migration");
        h.assertTrue(old.insertItem(0, new ItemStack(Items.DIAMOND), false).getCount() == 1, "old handler stays invalid after re-expansion");
        Gensokyou.LOGGER.info("[WUJINZANG-MODEL] T{} migration/real-crystals/stale-handler PASS", tier); h.succeed();
    }
    private static void protection(GameTestHelper h, int tier) {
        var w = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var p = actor(w, at);
        var packed = fresh(h, tier, at, p);
        var body = layout(tier).cells().values().stream().filter(c -> !c.offset().equals(BlockPos.ZERO)
                && c.slot() < 0 && !c.collisionShape().isEmpty()).findFirst().orElseThrow();
        var physicalObstacle = at.offset(body.offset());
        w.setBlock(physicalObstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(p, at, packed);
        h.assertTrue(w.getBlockEntity(at) == packed && w.getBlockState(physicalObstacle).is(Blocks.CHEST),
                "physical floor and stair conflicts still preserve the package and obstacle");
        w.setBlock(physicalObstacle, Blocks.AIR.defaultBlockState(), FLAGS);
        var obstacle = at.offset(layout(tier).logicalSlotAt(0).cell()).above();
        w.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(p, at, packed);
        h.assertTrue(w.getBlockEntity(at) == packed && w.getBlockState(obstacle).is(Blocks.CHEST), "real crystal host conflict preserves the package and obstacle");
        w.setBlock(obstacle, Blocks.AIR.defaultBlockState(), FLAGS);
        RitualMigration.useFresh(p, at, packed, phase -> {
            if (phase.equals("target_written")) throw new IllegalStateException("fresh vault rollback");
        });
        h.assertTrue(w.getBlockEntity(at) instanceof PackedRitualBlockEntity retry && retry.token() == null
                && retry.freshStructure().equals(layout(tier).structure()), "failed fresh expansion restores its original preview and layout");
        h.assertTrue(layout(tier).targets(at).keySet().stream().filter(pos -> !pos.equals(at)).allMatch(pos -> w.getBlockState(pos).isAir()),
                "failed fresh expansion leaves no model proxies or real crystal hosts");
        RitualMigration.useFresh(p, at, (PackedRitualBlockEntity) w.getBlockEntity(at));
        var core = (RitualCoreBlockEntity) w.getBlockEntity(at); tick(core, 20);
        start(h, core, p); handler(w, at).insertItem(0, new ItemStack(Items.IRON_INGOT, 11), false); core.stop(); tick(core, 1);
        var token = RitualMigration.pack(p, core, phase -> {}); var record = MigrationLedger.get(w).record(token.id());
        w.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) w.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(p, at, record, RitualMigration.expansionPlan(w, at, record), List.of(), phase -> {
                if (phase.equals("target_written")) throw new IllegalStateException("vault rollback");
            }); h.fail("expected injected failure");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "vault rollback", "injected failure"); }
        h.assertTrue(w.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED, "rollback retains the sealed credential");
        RitualMigration.use(p, at, token); core = (RitualCoreBlockEntity) w.getBlockEntity(at); tick(core, 20);
        verifyCrystals(h, core, tier, false);
        h.assertValueEqual(WujinzangStorage.aggregate(w, core.activeMatch()).stream().mapToLong(WujinzangStorage.Agg::count).sum(), 11L, "failed expansion and retry preserve inventory once");
        h.succeed();
    }
    private WujinzangModelGameTests() {}
}
