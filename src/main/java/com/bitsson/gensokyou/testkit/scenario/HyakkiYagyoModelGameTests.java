package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.balance.BalanceNumbers;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.entity.AbstractTouhouBoss;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.HyakkiYagyoBehavior;
import com.bitsson.gensokyou.ritual.behavior.SummonBossEffects;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.*;
import java.util.function.Consumer;

/** Real summon recipes, exact payment, boss arrival and migration without old structures. */
public final class HyakkiYagyoModelGameTests {
    private static final int FLAGS = 2 | 16 | 32;

    public static Collection<TestFunction> tests() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 1; tier <= 3; tier++) {
            int t = tier;
            tests.add(test("t" + t + "_summon", h -> business(h, t)));
            tests.add(test("t" + t + "_cancel", h -> cancel(h, t)));
            tests.add(test("t" + t + "_migration", h -> migration(h, t)));
            tests.add(test("t" + t + "_protection", h -> protection(h, t)));
            tests.add(test("t" + t + "_inventory", h -> ModelRitualFrameworkGameTests.sharedContract(h, layout(t))));
        }
        return tests;
    }

    private static TestFunction test(String name, Consumer<GameTestHelper> body) {
        return new TestFunction("hyakkiModel", "gensokyou_model_only:hyakki_" + name,
                "gensokyou_model_only:test/model_ritual", 400, 0, true,
                h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> body.accept(h)));
    }

    public static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:hyakki_yagyo" + (tier == 1 ? "" : "_t" + tier));
    }

    public static void tick(RitualCoreBlockEntity core, int ticks) {
        for (int i = 0; i < ticks; i++)
            RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }

    /** T2 and T3 use the actual eight-ingredient Ran recipe, T1 the teaching fairy. */
    public static void offerings(ServerLevel world, RitualCoreBlockEntity core) {
        String[] items = core.activeMatch().level() == 1
                ? new String[]{"guide_book", "ritual_stone_1", "refined_cinnabar", "ppoint"}
                : new String[]{"fairy_nectar", "tide_crystal", "star_silver", "ritual_stone_2",
                    "spirit_iron", "refined_cinnabar", "memory_fragment", "yen"};
        // Reverse the authored order to verify that recipes remain unordered.
        var positions = core.pedestalPositions();
        for (int i = 0; i < items.length; i++) pedestal(world, positions.get(positions.size() - 1 - i))
                .setHeld(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("gensokyou", items[i]))));
    }

    private static RitualPedestalBlockEntity pedestal(ServerLevel world, BlockPos at) {
        return (RitualPedestalBlockEntity) world.getBlockEntity(at);
    }

    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "hyakki-model"));
        player.getAbilities().mayBuild = true;
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        return player;
    }

    private static PackedRitualBlockEntity fresh(GameTestHelper h, BlockPos at, int tier, FakePlayer player) {
        var world = h.getLevel(); var layout = layout(tier);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world, at);
        for (var pos : layout.targets(at).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++)
            world.setBlock(at.offset(x, -1, z), Blocks.STONE.defaultBlockState(), FLAGS);
        player.setItemInHand(InteractionHand.MAIN_HAND, layout.coreStack());
        player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
        h.assertTrue(player.getMainHandItem().isEmpty() && world.getBlockEntity(at) instanceof PackedRitualBlockEntity,
                "a shared component-bearing core places the exact tier package");
        return (PackedRitualBlockEntity) world.getBlockEntity(at);
    }

    private static RitualCoreBlockEntity build(GameTestHelper h, BlockPos at, int tier, FakePlayer player) {
        h.assertTrue(RitualPatternLoader.all().isEmpty(), "legacy patterns are absent");
        RitualMigration.useFresh(player, at, fresh(h, at, tier, player));
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "model forms independently");
        h.assertValueEqual(core.activeMatch().level(), tier, "business tier");
        h.assertValueEqual(core.pedestalPositions(), layout(tier).pedestalPositions(at), "authored seats share the real inventories");
        h.assertValueEqual(core.getCapacity(), 0L, "idle summons do not cache spirit");
        var hit = h.getLevel().clip(new ClipContext(player.getEyePosition(), Vec3.atLowerCornerOf(at).add(.5, .9, .5),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        h.assertTrue(hit.getBlockPos().equals(at) && hit.getType() == HitResult.Type.BLOCK, "the visible crystal has a reachable real hit target");
        return core;
    }

    private static void start(GameTestHelper h, FakePlayer player, RitualCoreBlockEntity core) {
        player.containerMenu = new RitualCoreMenu(1, player.getInventory(), core.getBlockPos());
        h.assertTrue(((RitualCoreMenu) player.containerMenu).coreSocketShown(), "original socket/menu is available");
        h.assertTrue(player.containerMenu.clickMenuButton(player, RitualCoreMenu.BUTTON_ACTION_BASE + HyakkiYagyoBehavior.ACTION_SUMMON),
                "the real GUI action starts the session");
        h.assertValueEqual(core.summonPhase(), SummonPhase.CHARGING, "no admission fee");
        h.assertValueEqual(core.getStored(), 0L, "nothing is charged on start");
        h.assertTrue(core.pedestalPositions().stream().allMatch(pos -> pedestal(player.serverLevel(), pos).getHeld().isEmpty()),
                "all exact recipe offerings are spent immediately");
    }

    private static void business(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, at, tier, player); offerings(world, core); start(h, player, core);
        long cost = tier == 1 ? 100_000 : 1_000_000;
        h.assertValueEqual(core.getCapacity(), cost, "capacity is the actual locked recipe cost");
        h.assertValueEqual(HyakkiYagyoBehavior.effectOf(core), tier == 1 ? "hyakki:big_fairy" : "hyakki:ran", "correct boss recipe");
        tick(core, 40);
        h.assertValueEqual(core.summonPhase(), SummonPhase.CHARGING, "missing power waits without cancelling or replaying FX");
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getLast().get()); SpiritCoreItem.receive(battery, cost + 123);
        core.setBatteryStack(battery); long supplied = SpiritCoreItem.getStored(battery);
        tick(core, 220);
        h.assertValueEqual(core.summonPhase(), SummonPhase.BURST, "socket supply actually fills the buffer");
        h.assertValueEqual(core.getStored(), cost, "cache stops exactly at recipe cost");
        h.assertValueEqual(supplied - SpiritCoreItem.getStored(core.batteryStack()), cost, "battery and buffer reconcile exactly");
        int eventClock = core.summonFxStart();
        var occupied = layout(tier).targets(at).keySet();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, occupied)); ModelRitualGameTests.reloadBEs(world, occupied);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        h.assertValueEqual(core.summonPhase(), SummonPhase.BURST, "save/reload keeps the active phase");
        h.assertValueEqual(core.summonFxStart(), eventClock, "save/reload does not restart the FX clock");
        core.markSummonBurst((int) world.getGameTime() - BalanceNumbers.FX_SUMMON_BURST_TICKS); tick(core, 1);
        var bosses = world.getEntitiesOfClass(AbstractTouhouBoss.class, new AABB(at).inflate(12));
        h.assertValueEqual(bosses.size(), 1, "the real effect creates exactly one boss");
        var boss = bosses.getFirst();
        h.assertTrue(boss.getType() == SummonBossEffects.resolve(tier == 1 ? "hyakki:big_fairy" : "hyakki:ran").orElseThrow(), "correct entity type");
        h.assertTrue(Math.abs(boss.getX() - at.getX() - .5) < 1e-6 && Math.abs(boss.getZ() - at.getZ() - .5) < 1e-6,
                "summon stays at the original core-centered anchor");
        h.assertValueEqual(boss.getY(), at.getY() + 2.0, "clearY finds the model's unobstructed shaft immediately");
        h.assertTrue(world.noCollision(boss), "the actual boss fits without intersecting model collision");
        tick(core, 40);
        h.assertValueEqual(world.getEntitiesOfClass(AbstractTouhouBoss.class, new AABB(at).inflate(12)).size(), 1, "pillar ticks never summon twice");
        // Let the real world clock finish the pillar. Backdating a fresh test
        // world's event before tick zero would intentionally invalidate its FX
        // anchor and cannot simulate a completed performance.
        h.runAfterDelay(BalanceNumbers.FX_SUMMON_PILLAR_HOLD_TICKS + BalanceNumbers.FX_SUMMON_PILLAR_RETRACT_TICKS + 2, () -> {
            var settled = (RitualCoreBlockEntity) world.getBlockEntity(at);
            h.assertTrue(!settled.isEnabled() && settled.summonPhase() == SummonPhase.IDLE
                            && settled.getStored() == 0 && settled.getCapacity() == 0,
                    "performance settles back to an empty idle session");
            h.assertFalse(boss.isRemoved(), "a completed or closed ritual does not remove its boss"); boss.discard();
            Gensokyou.LOGGER.info("[HYAKKI-MODEL] T{} exact-offerings/socket-cost={}/reload/boss-once PASS", tier, cost);
            h.succeed();
        });
    }

    private static void cancel(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, at, tier, player); offerings(world, core); start(h, player, core); core.receive(1234);
        h.assertTrue(player.containerMenu.clickMenuButton(player, RitualCoreMenu.BUTTON_ACTION_BASE), "same action cancels");
        h.assertTrue(core.summonPhase() == SummonPhase.IDLE && core.getStored() == 0 && core.getCapacity() == 0 && !core.isEnabled(), "cancel clears session/cache");
        h.assertTrue(core.pedestalPositions().stream().allMatch(pos -> pedestal(world, pos).getHeld().isEmpty()), "cancel never refunds spent offerings");
        h.assertFalse(HyakkiYagyoBehavior.trigger(world, at, player), "empty stands cannot restart");
        h.succeed();
    }

    private static void migration(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, at, tier, player); offerings(world, core); start(h, player, core); core.receive(777);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery, 321); core.setBatteryStack(battery);
        pedestal(world, core.pedestalPositions().getFirst()).setHeld(new ItemStack(Items.DIAMOND));
        var oldHandler = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
        h.assertTrue(RitualMigration.packingPlan(player, core).getBoolean("Risk"), "an active paid summon requires existing migration confirmation");
        var token = RitualMigration.pack(player, core, phase -> {});
        h.assertTrue(world.getBlockState(at).isAir() && oldHandler.getSlots() == 0, "packing clears proxies and stale handlers");
        var drops = world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(12));
        h.assertValueEqual(drops.stream().map(ItemEntity::getItem).filter(s -> s.is(Items.DIAMOND)).mapToInt(ItemStack::getCount).sum(), 1, "unspent new offering returns once");
        h.assertValueEqual(drops.stream().map(ItemEntity::getItem).filter(s -> s.getItem() instanceof SpiritCoreItem).mapToLong(SpiritCoreItem::getStored).sum(), 321L, "socket returns separately with its exact remaining spirit");
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token); RitualMigration.use(player, at, token);
        var restored = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(restored, 20);
        h.assertValueEqual(MigrationLedger.get(world).record(token.id()).stage(), MigrationLedger.Stage.COMPLETED, "voucher commits once");
        h.assertTrue(restored.summonPhase() == SummonPhase.IDLE && restored.getStored() == 0 && restored.getCapacity() == 0 && !restored.isEnabled(), "migration abandons paid work rather than replaying or refunding it");
        h.assertTrue(restored.batteryStack().isEmpty() && restored.pedestalPositions().stream().allMatch(pos -> pedestal(world, pos).getHeld().isEmpty()), "returned inventory is never cloned");
        h.succeed();
    }

    private static void protection(GameTestHelper h, int tier) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var packed = fresh(h, at, tier, player); var obstacle = at.above(2);
        world.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(obstacle).is(Blocks.CHEST), "boss-shaft conflicts preserve the package and obstacle");
        world.setBlock(obstacle, Blocks.AIR.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        var token = RitualMigration.pack(player, core, phase -> {}); var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS); ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), phase -> {
                if (phase.equals("target_written")) throw new IllegalStateException("hyakki rollback");
            }); h.fail("expected injected expansion failure");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "hyakki rollback", "expected failure phase"); }
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED, "failed expansion preserves the voucher");
        RitualMigration.use(player, at, token);
        h.assertTrue(world.getBlockEntity(at) instanceof RitualCoreBlockEntity && record.stage() == MigrationLedger.Stage.COMPLETED, "retry completes the same package");
        h.succeed();
    }

    private HyakkiYagyoModelGameTests() {}
}
