package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.ReiyokuState;
import com.bitsson.gensokyou.ritual.behavior.ReiyokuBehavior;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.ModAttachments;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.bitsson.gensokyou.spirit.SpiritPowerData;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Registered once by ModelRitualIndependentGameTests, always without legacy templates. */
public final class ReiyokuModelGameTests {
    private static final String TEMPLATE = "gensokyou_model_only:test/model_ritual";
    private static final int FLAGS = 2 | 16 | 32;
    private static final BlockPos LOCAL_ANCHOR = new BlockPos(16, 3, 16);

    public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 1; tier <= 5; tier++) {
            int currentTier = tier;
            tests.add(new TestFunction("reiyokuModel", "gensokyou_model_only:reiyoku_t" + tier + "_charging",
                    TEMPLATE, 400, 0, true,
                    helper -> ModelRitualFrameworkGameTests.withoutLegacy(() -> charging(helper, currentTier))));
            tests.add(new TestFunction("reiyokuModel", "gensokyou_model_only:reiyoku_t" + tier + "_migration",
                    TEMPLATE, 400, 0, true,
                    helper -> ModelRitualFrameworkGameTests.withoutLegacy(() -> migration(helper, currentTier))));
            tests.add(new TestFunction("reiyokuModel", "gensokyou_model_only:reiyoku_t" + tier + "_protection",
                    TEMPLATE, 400, 0, true,
                    helper -> ModelRitualFrameworkGameTests.withoutLegacy(() -> protection(helper, currentTier))));
        }
        tests.add(new TestFunction("reiyokuModel", "gensokyou_model_only:reiyoku_creative", TEMPLATE, 400, 0, true,
                ReiyokuModelGameTests::creative));
        return tests;
    }

    private static ModelRitualLayout layout(int tier) {
        return ModelRitualLayout.byId("gensokyou:reiyoku_circle" + (tier == 1 ? "" : "_t" + tier));
    }

    private static FakePlayer actor(ServerLevel level, BlockPos anchor) {
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "reiyoku-model"));
        player.getAbilities().mayBuild = true;
        player.setPos(anchor.getX() + .5, anchor.getY() + .125, anchor.getZ() + 2.5);
        return player;
    }

    private static PackedRitualBlockEntity fresh(GameTestHelper helper, ModelRitualLayout layout,
                                                 BlockPos anchor, FakePlayer actor) {
        var level = helper.getLevel();
        ModelRitualFrameworkGameTests.loadNeighborFixtures(level, anchor);
        for (var pos : layout.targets(anchor).keySet()) level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        level.setBlock(anchor.below(), Blocks.STONE.defaultBlockState(), FLAGS);
        actor.setItemInHand(InteractionHand.MAIN_HAND, layout.coreStack());
        actor.gameMode.useItemOn(actor, level, actor.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(anchor), Direction.UP, anchor.below(), false));
        helper.assertTrue(level.getBlockEntity(anchor) instanceof PackedRitualBlockEntity, "shared core places a package preview");
        var packed = (PackedRitualBlockEntity) level.getBlockEntity(anchor);
        helper.assertTrue(actor.getMainHandItem().isEmpty() && packed.token() == null, "fresh core is consumed once without a voucher");
        helper.assertValueEqual(ModelRitualCoreItem.layout(packed.packageStack()), layout, "package retains exact layout identity");
        return packed;
    }

    private static RitualCoreBlockEntity build(GameTestHelper helper, ModelRitualLayout layout,
                                                BlockPos anchor, FakePlayer actor) {
        RitualMigration.useFresh(actor, anchor, fresh(helper, layout, anchor, actor));
        helper.assertTrue(helper.getLevel().getBlockEntity(anchor) instanceof RitualCoreBlockEntity, "preview expands the actual model");
        var core = (RitualCoreBlockEntity) helper.getLevel().getBlockEntity(anchor);
        tick(core, 20);
        return core;
    }

    private static void charging(GameTestHelper helper, int tier) {
        List<ServerPlayer> players = new ArrayList<>();
        try {
            charging(helper, tier, players);
        } finally {
            players.forEach(player -> player.getServer().getPlayerList().remove(player));
        }
    }

    private static void charging(GameTestHelper helper, int tier, List<ServerPlayer> players) {
        ServerLevel level = helper.getLevel();
        BlockPos anchor = helper.absolutePos(LOCAL_ANCHOR);
        var actor = actor(level, anchor);
        var core = build(helper, layout(tier), anchor, actor);
        helper.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(),
                "the authored bath model forms without the legacy ritual template");
        helper.assertValueEqual(core.activeMatch().level(), tier, "model anchor keeps its business tier");
        helper.assertTrue(core.pedestalPositions().isEmpty(), "the player-in-bath ritual has no offering seats");
        helper.assertValueEqual(core.getCapacity(), ReiyokuBehavior.capacity(tier),
                "the shared core uses the original Reiyoku cache capacity");
        helper.assertTrue(ReiyokuBehavior.insideBath(anchor.offset(3, 0, 0), anchor), "the bath includes its radius boundary");
        helper.assertTrue(ReiyokuBehavior.insideBath(anchor.offset(0, 2, 0), anchor), "the bath includes its upper feet-block boundary");
        helper.assertFalse(ReiyokuBehavior.insideBath(anchor.offset(3, 0, 1), anchor), "the bath uses a circle rather than a square");
        helper.assertFalse(ReiyokuBehavior.insideBath(anchor.below(), anchor), "players below the bath are excluded");
        helper.assertFalse(ReiyokuBehavior.insideBath(anchor.above(3), anchor), "players above the bath are excluded");

        ServerPlayer eligible = player(helper, anchor, tier, -1.5, 0.5, players);
        ServerPlayer second = player(helper, anchor, tier, 1.5, 0.5, players);
        ServerPlayer full = player(helper, anchor, tier, 0.5, 0.5, players);
        ModAttachments.setQuiet(full, ModAttachments.get(full).withAddedCurrent(Float.MAX_VALUE));
        ServerPlayer tooAdvanced = tier < 5 ? player(helper, anchor, tier + 1, 2.5, 0.5, players) : null;
        ServerPlayer outside = player(helper, anchor, tier, 4.5, 0.5, players);
        core.receive(core.getCapacity());
        var menu = new RitualCoreMenu(1, actor.getInventory(), anchor);
        actor.containerMenu = menu;
        helper.assertTrue(menu.stillValid(actor) && menu.coreSocketShown(), "the original menu and battery socket are accessible");
        helper.assertTrue(menu.clickMenuButton(actor, RitualCoreMenu.BUTTON_START), "the original GUI enables Reiyoku");
        helper.assertTrue(core.isEnabled(), "charging remains controlled by the original enabled toggle");

        float eligibleBefore = ModAttachments.get(eligible).current();
        float secondBefore = ModAttachments.get(second).current();
        float fullBefore = ModAttachments.get(full).current();
        float advancedBefore = tooAdvanced == null ? 0F : ModAttachments.get(tooAdvanced).current();
        float outsideBefore = ModAttachments.get(outside).current();
        long storedBefore = core.getStored();
        tick(core, 20);

        helper.assertTrue(ModAttachments.get(eligible).current() > eligibleBefore,
                "an eligible player standing in the r<=3 bath receives spirit");
        helper.assertValueEqual(ModAttachments.get(eligible).current() - eligibleBefore,
                ModAttachments.get(second).current() - secondBefore, "two eligible bathers receive equal shares");
        helper.assertValueEqual(ModAttachments.get(full).current(), fullBefore, "a full bather is excluded from charging");
        helper.assertValueEqual(((ReiyokuState) core.behaviorState()).batherCount(), 2, "only qualified, non-full bathers share the cost");
        helper.assertValueEqual(ModAttachments.get(outside).current(), outsideBefore,
                "a same-tier player outside the bath is not charged");
        if (tooAdvanced != null) {
            helper.assertValueEqual(ModAttachments.get(tooAdvanced).current(), advancedBefore,
                    "a player above the ritual tier is not charged");
        }
        long spent = storedBefore - core.getStored();
        helper.assertValueEqual(spent, ReiyokuBehavior.cachePerTickFixed(tier) * 20 / 1000,
                "twenty ticks spend the exact configured cache budget");
        double gained = ModAttachments.get(eligible).current() - eligibleBefore + ModAttachments.get(second).current() - secondBefore;
        helper.assertTrue(Math.abs(gained * ReiyokuBehavior.cachePerSpirit() - spent) < Math.max(.01, spent * .00001),
                "player gains account for all cache spent");

        helper.assertTrue(menu.clickMenuButton(actor, RitualCoreMenu.BUTTON_STOP), "the original GUI stops charging");
        float stoppedCurrent = ModAttachments.get(eligible).current();
        long stoppedStored = core.getStored();
        tick(core, 20);
        helper.assertValueEqual(ModAttachments.get(eligible).current(), stoppedCurrent,
                "stopping immediately gates the original player charging behavior");
        helper.assertValueEqual(core.getStored(), stoppedStored, "a stopped bath no longer spends cache");
        core.extract(Long.MAX_VALUE);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getLast().get());
        SpiritCoreItem.receive(battery, Long.MAX_VALUE);
        long batteryBefore = SpiritCoreItem.getStored(battery);
        core.setBatteryStack(battery);
        menu.clickMenuButton(actor, RitualCoreMenu.BUTTON_START);
        tick(core, 20);
        helper.assertTrue(ModAttachments.get(eligible).current() > stoppedCurrent, "socket-only supply resumes actual charging");
        helper.assertTrue(SpiritCoreItem.getStored(core.batteryStack()) < batteryBefore, "supply flows from battery into cache");
        Gensokyou.LOGGER.info("[REIYOKU-MODEL] T{} charging/sharing/tier-gate/socket/GUI PASS", tier);
        helper.succeed();
    }

    private static List<ItemEntity> drops(ServerLevel level, BlockPos anchor) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(anchor).inflate(8));
    }

    private static void migration(GameTestHelper helper, int tier) {
        var level = helper.getLevel(); var anchor = helper.absolutePos(LOCAL_ANCHOR);
        var actor = actor(level, anchor); var layout = layout(tier); var core = build(helper, layout, anchor, actor);
        core.receive(321);
        var battery = new ItemStack(ModItems.SPIRIT_CORES.getFirst().get());
        SpiritCoreItem.receive(battery, Long.MAX_VALUE); core.setBatteryStack(battery);
        var state = (ReiyokuState) core.behaviorState(); state.setRateCarry(731); state.setSplitCarry(1);
        var positions = layout.cells().keySet().stream().map(anchor::offset).toList();
        var body = positions.stream().filter(pos -> !pos.equals(anchor)).findFirst().orElseThrow();
        var original = core;
        RitualMigration.persistWorld(level, MigrationContents.snapshot(level, positions));
        ModelRitualGameTests.reloadBEs(level, positions);
        core = (RitualCoreBlockEntity) level.getBlockEntity(anchor); tick(core, 20);
        helper.assertTrue(original.isRemoved() && ModelRitualAssembly.core(level, body) == core, "reloaded proxy resolves the replacement owner");
        helper.assertValueEqual(core.getStored(), 321L, "cache survives reload");
        helper.assertValueEqual(((ReiyokuState) core.behaviorState()).rateCarry(), 731L, "fractional rate carry survives reload");
        helper.assertValueEqual(((ReiyokuState) core.behaviorState()).splitCarry(), 1L, "sharing carry survives reload");
        var stale = Objects.requireNonNull(level.getCapability(Capabilities.ItemHandler.BLOCK, body, Direction.UP));
        helper.assertValueEqual(stale.getSlots(), 0, "the zero-seat bath exposes no offering inventory");
        var menu = new RitualCoreMenu(1, actor.getInventory(), anchor); actor.containerMenu = menu;
        helper.assertTrue(menu.clickMenuButton(actor, RitualMigration.BUTTON_MIGRATE), "original GUI packs the model");
        helper.assertTrue(level.getBlockState(anchor).isAir() && core.isRemoved() && stale.getSlots() == 0, "packing removes the original owner");
        helper.assertValueEqual(drops(level, anchor).stream().map(ItemEntity::getItem)
                .filter(stack -> ItemStack.isSameItemSameComponents(stack, battery)).mapToInt(ItemStack::getCount).sum(), 1,
                "the charged socket battery is physically returned exactly once");
        var token = drops(level, anchor).stream().map(ItemEntity::getItem)
                .filter(stack -> stack.has(ModDataComponents.RITUAL_MIGRATION.get()))
                .map(stack -> stack.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        var record = MigrationLedger.get(level).record(token.id());
        helper.assertValueEqual(record.data().getCompound("Structure"), layout.structure(), "migration keeps the versioned layout fingerprint");
        level.setBlock(anchor, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        ((PackedRitualBlockEntity) level.getBlockEntity(anchor)).setToken(token); RitualMigration.use(actor, anchor, token);
        var restored = (RitualCoreBlockEntity) level.getBlockEntity(anchor); tick(restored, 20);
        helper.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "voucher commits once");
        helper.assertValueEqual(ModelRitualLayout.forMatch(restored.activeMatch()), layout, "replay keeps exact family and tier");
        helper.assertValueEqual(restored.getStored(), 321L, "cache is conserved through packing and replay");
        helper.assertTrue(restored.batteryStack().isEmpty(), "physically returned battery is not duplicated");
        helper.assertFalse(restored.isEnabled(), "migration restores a stopped ritual");
        helper.assertValueEqual(((ReiyokuState) restored.behaviorState()).rateCarry(), 0L, "migration resets runtime rate carry");
        helper.assertValueEqual(((ReiyokuState) restored.behaviorState()).splitCarry(), 0L, "migration resets runtime sharing carry");
        RitualMigration.use(actor, anchor, token);
        helper.assertValueEqual(restored.getStored(), 321L, "spent voucher cannot restore twice");
        Gensokyou.LOGGER.info("[REIYOKU-MODEL] T{} reload/migration/accounting PASS", tier); helper.succeed();
    }

    private static void protection(GameTestHelper helper, int tier) {
        var level = helper.getLevel(); var anchor = helper.absolutePos(LOCAL_ANCHOR);
        var actor = actor(level, anchor); var layout = layout(tier); var packed = fresh(helper, layout, anchor, actor);
        var obstacle = layout.targets(anchor).entrySet().stream().filter(entry -> entry.getValue().isAir()).findFirst().orElseThrow().getKey();
        level.setBlock(obstacle, Blocks.CHEST.defaultBlockState(), FLAGS); RitualMigration.useFresh(actor, anchor, packed);
        helper.assertTrue(level.getBlockEntity(anchor) == packed && level.getBlockState(obstacle).is(Blocks.CHEST), "a container is never overwritten");
        level.setBlock(obstacle, Blocks.STONE.defaultBlockState(), FLAGS); RitualMigration.useFresh(actor, anchor, packed);
        helper.assertTrue(level.getBlockEntity(anchor) == packed, "ordinary obstructions require confirmation");
        RitualMigration.useFresh(actor, anchor, packed);
        var core = (RitualCoreBlockEntity) level.getBlockEntity(anchor); tick(core, 20); core.receive(987);
        var token = RitualMigration.pack(actor, core, phase -> {}); var record = MigrationLedger.get(level).record(token.id());
        level.setBlock(anchor, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        ((PackedRitualBlockEntity) level.getBlockEntity(anchor)).setToken(token);
        try {
            RitualMigration.expand(actor, anchor, record, RitualMigration.expansionPlan(level, anchor, record), List.of(), phase -> {
                if (phase.equals("target_written")) throw new IllegalStateException("reiyoku rollback");
            });
            helper.fail("injected expansion failure did not throw");
        } catch (IllegalStateException expected) {
            helper.assertValueEqual(expected.getMessage(), "reiyoku rollback", "failure occurred at the intended transaction phase");
        }
        helper.assertTrue(level.getBlockEntity(anchor) instanceof PackedRitualBlockEntity && record.stage() == MigrationLedger.Stage.SEALED,
                "rollback retains the sealed package and reusable voucher");
        RitualMigration.use(actor, anchor, token);
        helper.assertValueEqual(((RitualCoreBlockEntity) level.getBlockEntity(anchor)).getStored(), 987L, "retry restores the cache once");
        Gensokyou.LOGGER.info("[REIYOKU-MODEL] T{} conflict/confirmation/rollback PASS", tier); helper.succeed();
    }

    private static void creative(GameTestHelper helper) {
        var level = helper.getLevel(); var tab = ModCreativeTabs.RITUAL_CORES_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), true, level.registryAccess()));
        var display = new ArrayList<>(tab.getDisplayItems()); int previous = -1;
        for (int tier = 1; tier <= 5; tier++) {
            var layout = layout(tier);
            int index = java.util.stream.IntStream.range(0, display.size())
                    .filter(i -> ModelRitualCoreItem.layout(display.get(i)) == layout).findFirst().orElseThrow();
            helper.assertTrue(previous < 0 || index == previous + 1, "all five tiers are adjacent and ascending"); previous = index;
            var stack = display.get(index);
            helper.assertTrue(stack.is(ModItems.MODEL_RITUAL_CORE.get()) && !stack.has(ModDataComponents.RITUAL_MIGRATION.get()), "creative entry is a fresh shared component core");
            helper.assertValueEqual(ModelRitualCoreItem.layout(ItemStack.parse(level.registryAccess(), stack.save(level.registryAccess())).orElseThrow()), layout,
                    "layout component survives item serialization");
        }
        helper.succeed();
    }

    private static ServerPlayer player(GameTestHelper helper, BlockPos anchor, int tier, double dx, double dz,
                                       List<ServerPlayer> players) {
        var server = helper.getLevel().getServer();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "reiyoku-bather"), false);
        var player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation()) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return true; }
        };
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        players.add(player);
        float maximum = (float) ReiyokuBehavior.standardMaxSpirit(tier);
        ModAttachments.setQuiet(player, new SpiritPowerData(0F, maximum, tier, 0F,
                0F, List.of(), 0F, true));
        player.setPos(anchor.getX() + dx, anchor.getY() + 0.125, anchor.getZ() + dz);
        return player;
    }

    private static void tick(RitualCoreBlockEntity core, int ticks) {
        for (int i = 0; i < ticks; i++) {
            RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
        }
    }

    private ReiyokuModelGameTests() {}
}
