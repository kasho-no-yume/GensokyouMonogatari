package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.BarrierBreakBehavior;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.*;
import java.util.function.Consumer;

/** Real T2 business, passage and migration in the model-only namespace. */
public final class BarrierBreakModelGameTests {
    private static final int FLAGS = 2 | 16 | 32;

    public static Collection<TestFunction> tests() {
        return List.of(test("business", BarrierBreakModelGameTests::business),
                test("walking", BarrierBreakModelGameTests::walking),
                test("migration", BarrierBreakModelGameTests::migration),
                test("conflict_rollback", BarrierBreakModelGameTests::protection),
                test("shared_inventory", h -> ModelRitualFrameworkGameTests.sharedContract(h, layout())));
    }

    private static TestFunction test(String name, Consumer<GameTestHelper> body) {
        return new TestFunction("barrierBreakModel", "gensokyou_model_only:barrier_break_" + name,
                "gensokyou_model_only:test/model_ritual", 400, 0, true,
                h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> body.accept(h)));
    }

    public static ModelRitualLayout layout() { return ModelRitualLayout.byId("gensokyou:barrier_break_circle"); }

    public static void tick(RitualCoreBlockEntity core, int ticks) {
        for (int i = 0; i < ticks; i++) RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }

    public static void offerings(ServerLevel world, RitualCoreBlockEntity core) {
        for (int i = 0; i < 8; i++) pedestal(world, core.pedestalPositions().get(i))
                .setHeld(new ItemStack((i & 1) == 0 ? ModItems.STAR_SILVER.get() : ModItems.TIDE_CRYSTAL.get()));
    }

    private static RitualPedestalBlockEntity pedestal(ServerLevel world, BlockPos at) {
        return (RitualPedestalBlockEntity) world.getBlockEntity(at);
    }

    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "barrier-model"));
        player.getAbilities().mayBuild = true;
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        return player;
    }

    private static PackedRitualBlockEntity fresh(GameTestHelper h, BlockPos at, FakePlayer player) {
        var world = h.getLevel();
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world, at);
        for (var pos : layout().targets(at).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++)
            world.setBlock(at.offset(x, -1, z), Blocks.STONE.defaultBlockState(), FLAGS);
        player.setItemInHand(InteractionHand.MAIN_HAND, layout().coreStack());
        player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
        h.assertTrue(player.getMainHandItem().isEmpty() && world.getBlockEntity(at) instanceof PackedRitualBlockEntity,
                "one shared core places the exact T2 package");
        return (PackedRitualBlockEntity) world.getBlockEntity(at);
    }

    private static RitualCoreBlockEntity build(GameTestHelper h, BlockPos at, FakePlayer player) {
        h.assertTrue(RitualPatternLoader.all().isEmpty(), "the legacy pattern set is empty");
        RitualMigration.useFresh(player, at, fresh(h, at, player));
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "model forms independently");
        h.assertValueEqual(core.pedestalPositions(), layout().pedestalPositions(at), "all eight authored seats map to real inventories");
        h.assertValueEqual(core.activeMatch().level(), 2, "only T2 business is registered");
        return core;
    }

    private static void business(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, at, player); var behavior = new BarrierBreakBehavior();
        var menu = new RitualCoreMenu(1, player.getInventory(), at);
        h.assertTrue(menu.coreSocketShown() && menu.stillValid(player), "original GUI and local spirit-core socket remain available");
        h.assertFalse(core.isEnabled(), "passive charging does not require the ordinary enabled flag");
        core.receive(core.getCapacity() / 2);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery, Long.MAX_VALUE);
        core.setBatteryStack(battery); long batteryBefore = SpiritCoreItem.getStored(battery), cacheBefore = core.getStored();
        tick(core, 20);
        long supplied = batteryBefore - SpiritCoreItem.getStored(core.batteryStack());
        h.assertTrue(supplied > 0, "the existing battery-to-cache supply runs on the model");
        h.assertValueEqual(core.getStored(), cacheBefore + supplied - RitualCoreBlockEntity.barrierDrainPerSecond(),
                "cache, socket and one second of passive drain reconcile exactly");
        core.setBatteryStack(ItemStack.EMPTY);
        core.receive(core.getCapacity()); tick(core, 4);
        h.assertFalse(core.isBarrierLatched(), "a full cache without offerings does not open");
        offerings(world, core);
        h.assertTrue(BarrierBreakBehavior.offerings(world, core.activeMatch()).satisfied(), "alternating item order satisfies unordered offerings");
        tick(core, 4);
        h.assertTrue(core.isBarrierLatched(), "full charge and four of each item permanently latch the ritual");
        h.assertTrue(core.pedestalPositions().stream().allMatch(pos -> pedestal(world, pos).getHeld().isEmpty()), "exactly eight single offerings are consumed");
        h.assertTrue(world.getBlockEntity(at.above(2)) instanceof SukimaBlockEntity, "the real main portal is placed at (0,2,0)");
        var state = behavior.buildRenderState(core.activeMatch(), core);
        h.assertTrue(state.barrierOpening(), "a new latch starts the once-only model clip");
        long start = ((BarrierBreakState) core.behaviorState()).openingStart(), stored = core.getStored();
        var occupied = layout().targets(at).keySet();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, occupied)); ModelRitualGameTests.reloadBEs(world, occupied);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.isBarrierLatched() && core.activeMatch() != null, "reload and an occupied portal do not invalidate the model");
        h.assertValueEqual(((BarrierBreakState) core.behaviorState()).openingStart(), start, "reload keeps the original animation event clock");
        h.assertValueEqual(core.getStored(), stored, "latched maintenance consumes no more spirit");
        h.assertTrue(BarrierBreakBehavior.mainPortalPos(at).equals(core.portalPos()), "maintenance does not drift the portal");
        BarrierBreakBehavior.removePortals(world, at, core);
        Gensokyou.LOGGER.info("[BARRIER-MODEL] T2 charge/socket/drain/offerings/latch/portal/reload PASS");
        h.succeed();
    }

    private static void walking(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, at, player); offerings(world, core); core.receive(core.getCapacity()); tick(core, 4);
        h.assertTrue(world.getBlockEntity(at.above(2)) instanceof SukimaBlockEntity, "walk through the actual spawned portal");
        // Exercise its real collision while keeping this geometry test in one dimension.
        player.setPortalCooldown();
        for (int direction : new int[]{-1, 1}) {
            player.setPos(at.getX() + .5, at.getY(), at.getZ() + .5 - direction * 5.3);
            boolean stoodAtGate = false;
            for (int step = 0; step < 110; step++) {
                player.setOnGround(true); player.move(MoverType.SELF, new Vec3(0, -.08, direction * .1));
                if (Math.abs(player.getZ() - at.getZ() - .5) < .4) {
                    h.assertTrue(player.getY() >= at.getY() + .99, "walking deck reaches y=16");
                    stoodAtGate = true;
                }
            }
            h.assertTrue(stoodAtGate && direction * (player.getZ() - at.getZ() - .5) > 4.5,
                    "both ramps and the portal passage are walkable without jumping: " + player.position());
        }
        BarrierBreakBehavior.removePortals(world, at, core); h.succeed();
    }

    private static ItemStack named(int slot) {
        var stack = new ItemStack(Items.PAPER); stack.set(DataComponents.CUSTOM_NAME, Component.literal("barrier-seat-" + slot)); return stack;
    }

    private static void migration(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, at, player); core.setBarrierLatched(true); core.receive(357); tick(core, 20);
        for (int i = 0; i < 8; i++) pedestal(world, core.pedestalPositions().get(i)).setHeld(named(i));
        var old = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
        player.containerMenu = new RitualCoreMenu(1, player.getInventory(), at);
        h.assertTrue(player.containerMenu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "the original GUI packs a latched model");
        h.assertTrue(world.getBlockState(at).isAir() && old.getSlots() == 0, "packing removes proxies and invalidates stale handlers");
        var drops = world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(8));
        for (int i = 0; i < 8; i++) {
            var expected = named(i);
            h.assertValueEqual(drops.stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s, expected))
                    .mapToInt(ItemStack::getCount).sum(), 1, "each remaining offering is returned exactly once");
        }
        var token = drops.stream().map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get()))
                .map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        // The source portal closes through its real lifecycle before the same space is reused.
        if (world.getBlockEntity(at.above(2)) instanceof SukimaBlockEntity portal)
            for (int tick = 0; tick < 40; tick++) portal.serverTick(20);
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        RitualMigration.use(player, at, token);
        var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(MigrationLedger.get(world).record(token.id()).stage(), MigrationLedger.Stage.COMPLETED, "voucher commits once");
        h.assertTrue(restored.isBarrierLatched() && restored.getStored() == 357, "the permanent paid unlock and cache survive migration");
        h.assertTrue(restored.pedestalPositions().stream().allMatch(pos -> pedestal(world, pos).getHeld().isEmpty()), "returned offerings are not cloned");
        h.assertFalse(new BarrierBreakBehavior().buildRenderState(restored.activeMatch(), restored).barrierOpening(), "restoring a paid latch uses open_idle without replay");
        h.assertTrue(world.getBlockEntity(at.above(2)) instanceof SukimaBlockEntity, "the migrated latch restores its real portal");
        BarrierBreakBehavior.removePortals(world, at, restored); h.succeed();
    }

    private static void protection(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var packed = fresh(h, at, player); var obstacle = at.above(2);
        world.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(obstacle).is(Blocks.CHEST), "portal clearance conflicts preserve the obstacle and package");
        world.setBlock(obstacle, Blocks.AIR.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20); core.receive(789);
        var token = RitualMigration.pack(player, core, phase -> {}); var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), phase -> {
                if (phase.equals("target_written")) throw new IllegalStateException("barrier rollback");
            }); h.fail("injected expansion failure did not throw");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "barrier rollback", "correct failure phase"); }
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED, "rollback preserves the voucher and package");
        RitualMigration.use(player, at, token); var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 1);
        h.assertValueEqual(restored.getStored(), 789L, "retry conserves the cache"); h.succeed();
    }

    private BarrierBreakModelGameTests() {}
}
