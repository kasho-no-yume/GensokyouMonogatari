package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.RitualPatternLoader;
import com.bitsson.gensokyou.ritual.behavior.SairEnergyBehavior;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.*;
import java.util.function.Consumer;

/** The actual passive debug source, tested with the legacy pattern table removed. */
public final class SairEnergyModelGameTests {
    private static final int FLAGS = 2 | 16 | 32;

    public static Collection<TestFunction> tests() {
        return List.of(test("business", SairEnergyModelGameTests::business),
                test("migration", SairEnergyModelGameTests::migration),
                test("conflict_rollback", SairEnergyModelGameTests::protection),
                test("shared_contract", h -> ModelRitualFrameworkGameTests.sharedContract(h, layout())));
    }

    private static TestFunction test(String name, Consumer<GameTestHelper> body) {
        return new TestFunction("sairEnergyModel", "gensokyou_model_only:sair_energy_" + name,
                "gensokyou_model_only:test/model_ritual", 400, 0, true,
                h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> body.accept(h)));
    }

    public static ModelRitualLayout layout() { return ModelRitualLayout.byId("gensokyou:sair_energy"); }

    public static void tick(RitualCoreBlockEntity core, int count) {
        for (int i = 0; i < count; i++)
            RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
    }

    private static FakePlayer actor(ServerLevel world, BlockPos at) {
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "sair-model"));
        player.getAbilities().mayBuild = true;
        player.setPos(at.getX() + .5, at.getY() + 1, at.getZ() + 2);
        return player;
    }

    private static PackedRitualBlockEntity fresh(GameTestHelper h, BlockPos at, FakePlayer player) {
        var world = h.getLevel();
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world, at);
        for (var pos : layout().targets(at).keySet()) world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        world.setBlock(at.below(), Blocks.STONE.defaultBlockState(), FLAGS);
        player.setItemInHand(InteractionHand.MAIN_HAND, layout().coreStack());
        player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
        h.assertTrue(player.getMainHandItem().isEmpty() && world.getBlockEntity(at) instanceof PackedRitualBlockEntity,
                "one fresh creative-supplied core places a preview");
        return (PackedRitualBlockEntity) world.getBlockEntity(at);
    }

    private static RitualCoreBlockEntity build(GameTestHelper h, BlockPos at, FakePlayer player) {
        h.assertTrue(RitualPatternLoader.all().isEmpty(), "no legacy bedrock pattern is loaded");
        RitualMigration.useFresh(player, at, fresh(h, at, player));
        var core = (RitualCoreBlockEntity) h.getLevel().getBlockEntity(at);
        tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "independent model source forms");
        h.assertValueEqual(ModelRitualLayout.forMatch(core.activeMatch()), layout(), "exact T0 Sair identity");
        return core;
    }

    private static void business(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), true, world.registryAccess()));
        h.assertValueEqual(tab.getDisplayItems().stream().filter(s -> ModelRitualCoreItem.layout(s) == layout()).count(), 1L,
                "the creative tab supplies exactly one T0 variant");
        var core = build(h, at, player);
        h.assertTrue(core.pedestalPositions().isEmpty(), "no offering inventories are invented");
        h.assertFalse(core.isEnabled(), "passive production needs no enable button");
        h.assertTrue(core.getCapacity() > 0 && core.getStored() == core.getCapacity(), "one passive cycle fills the source");
        var menu = new RitualCoreMenu(1, player.getInventory(), at);
        h.assertTrue(menu.coreSocketShown() && menu.stillValid(player), "original menu and battery socket");
        var handler = Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK, at, Direction.UP));
        h.assertValueEqual(handler.getSlots(), 0, "automation exposes zero offerings");
        long supplied = core.extractRouted(Long.MAX_VALUE);
        h.assertTrue(supplied > 0, "the original routed endpoint supplies spirit");
        h.assertValueEqual(core.receiveRouted(1), 0L, "the source keeps its zero input rate");
        core.extract(Long.MAX_VALUE);
        tick(core, 20);
        h.assertValueEqual(core.getStored(), core.getCapacity(), "an exhausted source refills while disabled");
        core.setBatteryStack(new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()));
        tick(core, 20);
        long charged = SpiritCoreItem.getStored(core.batteryStack());
        h.assertTrue(charged > 0, "the passive source charges a real spirit core");
        h.assertValueEqual(core.getStored() + charged, core.getCapacity(), "one refill and battery transfer reconcile");
        var occupied = layout().targets(at).keySet();
        RitualMigration.persistWorld(world, MigrationContents.snapshot(world, occupied));
        ModelRitualGameTests.reloadBEs(world, occupied);
        core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        h.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(), "source survives BE reload");
        h.assertTrue(SpiritCoreItem.getStored(core.batteryStack()) >= charged, "battery charge survives reload");
        h.assertTrue(new SairEnergyBehavior().spiritOutRatePerSecond(world, at, core.activeMatch(), core) > 0,
                "reloaded source retains its constant routing rate");
        h.succeed();
    }

    private static void migration(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var core = build(h, at, player);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery, 123);
        core.setBatteryStack(battery); long stored = core.getStored();
        player.containerMenu = new RitualCoreMenu(1, player.getInventory(), at);
        h.assertTrue(player.containerMenu.clickMenuButton(player, RitualMigration.BUTTON_MIGRATE), "GUI packs the passive model");
        h.assertTrue(layout().targets(at).keySet().stream().allMatch(p -> world.getBlockState(p).isAir()), "all owned proxies are removed");
        var drops = world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(8));
        h.assertValueEqual(drops.stream().map(ItemEntity::getItem).filter(s -> s.is(battery.getItem()))
                .mapToInt(ItemStack::getCount).sum(), 1, "the socket core is returned once");
        var voucher = drops.stream().map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow().copy();
        var token = voucher.get(ModDataComponents.RITUAL_MIGRATION.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, voucher);
        player.gameMode.useItemOn(player, world, voucher, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
        RitualMigration.use(player, at, token);
        var restored = (RitualCoreBlockEntity) world.getBlockEntity(at);
        h.assertValueEqual(restored.getStored(), stored, "cached spirit survives the committed expansion");
        h.assertTrue(restored.batteryStack().isEmpty(), "returned socket core is not duplicated");
        h.assertValueEqual(MigrationLedger.get(world).record(token.id()).stage(), MigrationLedger.Stage.COMPLETED, "voucher commits once");
        tick(restored, 20);
        h.assertValueEqual(restored.getStored(), restored.getCapacity(), "passive refill resumes after migration");
        h.succeed();
    }

    private static void protection(GameTestHelper h) {
        var world = h.getLevel(); var at = h.absolutePos(new BlockPos(16, 3, 16)); var player = actor(world, at);
        var packed = fresh(h, at, player); var obstacle = at.above(2);
        world.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        h.assertTrue(world.getBlockEntity(at) == packed && world.getBlockState(obstacle).is(Blocks.CHEST), "crystal clearance conflict preserves the chest and preview");
        world.setBlock(obstacle, Blocks.AIR.defaultBlockState(), FLAGS); RitualMigration.useFresh(player, at, packed);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(at); tick(core, 20);
        core.extract(Long.MAX_VALUE); core.receive(789);
        var token = RitualMigration.pack(player, core, phase -> {}); var record = MigrationLedger.get(world).record(token.id());
        world.setBlock(at, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        ((PackedRitualBlockEntity) world.getBlockEntity(at)).setToken(token);
        try {
            RitualMigration.expand(player, at, record, RitualMigration.expansionPlan(world, at, record), List.of(), phase -> {
                if (phase.equals("target_written")) throw new IllegalStateException("sair rollback");
            }); h.fail("injected expansion failure did not throw");
        } catch (IllegalStateException expected) { h.assertValueEqual(expected.getMessage(), "sair rollback", "correct failure phase"); }
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED,
                "rollback preserves the package and sealed voucher");
        RitualMigration.use(player, at, token);
        h.assertValueEqual(((RitualCoreBlockEntity) world.getBlockEntity(at)).getStored(), 789L, "retry conserves cached spirit");
        h.succeed();
    }

    private SairEnergyModelGameTests() {}
}
