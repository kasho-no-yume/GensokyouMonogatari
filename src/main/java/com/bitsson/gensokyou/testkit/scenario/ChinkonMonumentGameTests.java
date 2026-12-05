package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.item.codex.BossResidualData;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.registry.ModDataComponents;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.RitualBehaviors;
import com.bitsson.gensokyou.ritual.behavior.ChinkonHanshouBehavior;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Consumer;

/** Exercises the placed monument's four offerings and its existing ritual-core menu (no custom GUI). */
@GameTestHolder("gensokyou_mirror")
@PrefixGameTestTemplate(false)
public final class ChinkonMonumentGameTests {
    private static final String TEMPLATE = "test/chinkon_monument";
    private static final BlockPos ANCHOR = new BlockPos(4, 3, 4);
    private static final int[][] CORNERS = {{-1, -1}, {-1, 1}, {1, -1}, {1, 1}};

    private ChinkonMonumentGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void placedMonumentOffersAndExistingCoreMenu(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos anchor = test.absolutePos(ANCHOR);
        BlockPos[] pedestals = new BlockPos[CORNERS.length];
        CapturingFakePlayer player = new CapturingFakePlayer(level);
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setPos(anchor.getX() + 0.5D, anchor.getY(), anchor.getZ() + 3.0D);

        // The template has clearance above and around the full authored mesh; only the anchor has support.
        level.setBlockAndUpdate(anchor.below(), Blocks.STONE.defaultBlockState());
        player.setItemInHand(InteractionHand.MAIN_HAND,
                new ItemStack(ModItems.CHINKON_MONUMENT_ITEM.get()));
        BlockHitResult placementHit = new BlockHitResult(Vec3.atBottomCenterOf(anchor), Direction.UP,
                anchor.below(), false);
        player.gameMode.useItemOn(player, level, player.getMainHandItem(),
                InteractionHand.MAIN_HAND, placementHit);

        test.assertTrue(level.getBlockEntity(anchor) instanceof com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity,
                "placing a fresh core creates only the shared preview package");
        var packed = (com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity) level.getBlockEntity(anchor);
        test.assertTrue(packed.token() == null && packed.getUpdateTag(level.registryAccess()).contains("Preview"), "fresh preview is stateless and immediately synchronized");
        var layout = com.bitsson.gensokyou.ritual.model.ModelRitualLayout.chinkon(1);
        for (BlockPos pos : layout.targets(anchor).keySet()) level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(level, anchor);
        com.bitsson.gensokyou.ritual.migration.RitualMigration.useFresh(player, anchor, packed);

        test.assertTrue(level.getBlockState(anchor).is(ModBlocks.CHINKON_MONUMENT.get()),
                "the monument item places its anchor/core in the world");
        test.assertTrue(player.getMainHandItem().isEmpty(), "survival placement consumes the monument item");
        for (int i = 0; i < CORNERS.length; i++) {
            int[] corner = CORNERS[i];
            BlockPos tray = anchor.offset(corner[0], 0, corner[1]);
            BlockPos pedestalPos = tray.above();
            pedestals[i] = pedestalPos;
            test.assertTrue(level.getBlockState(pedestalPos).is(ModBlocks.CHINKON_MONUMENT_PEDESTAL.get()),
                    "placement creates each real monument pedestal at its authored offset");
            test.assertTrue(level.getBlockEntity(pedestalPos) instanceof RitualPedestalBlockEntity,
                    "each monument pedestal has the ordinary ritual-pedestal block entity");
        }

        ItemStack codex = new ItemStack(ModItems.BOSS_RESIDUAL_CODEX.get());
        codex.set(ModDataComponents.BOSS_RESIDUAL_DATA.get(),
                new BossResidualData(Gensokyou.id("yamame"), 1));
        ItemStack[] offerings = {
                codex,
                new ItemStack(Items.DIAMOND),
                new ItemStack(Items.EMERALD),
                new ItemStack(Items.AMETHYST_SHARD)
        };
        test.runAfterDelay(2, () -> placeReadOpenAndRetrieve(test, level, anchor, pedestals, offerings, player));
    }

    private static void placeReadOpenAndRetrieve(GameTestHelper test, ServerLevel level, BlockPos anchor,
                                                 BlockPos[] pedestals, ItemStack[] offerings,
                                                 CapturingFakePlayer player) {
        RitualCoreBlockEntity core = level.getBlockEntity(anchor) instanceof RitualCoreBlockEntity found
                ? found : null;
        test.assertTrue(core != null && core.activeMatch() != null,
                "the placed monument forms its real ritual core after its first scan");
        if (core == null || core.activeMatch() == null) {
            return;
        }
        test.assertValueEqual(core.activeMatch().patternId(), RitualBehaviors.CHINKON_HANSHOU,
                "the fixed monument matches the Chinkon Hanshou behavior");
        test.assertValueEqual(core.activeMatch().level(), 1, "the placed monument is the T1 structure");

        for (int i = 0; i < CORNERS.length; i++) {
            BlockPos tray = anchor.offset(CORNERS[i][0], 0, CORNERS[i][1]);
            player.setItemInHand(InteractionHand.MAIN_HAND, offerings[i].copy());
            BlockHitResult trayHit = new BlockHitResult(Vec3.atCenterOf(tray), Direction.UP, tray, false);
            player.gameMode.useItemOn(player, level, player.getMainHandItem(),
                    InteractionHand.MAIN_HAND, trayHit);
            test.assertTrue(player.getMainHandItem().isEmpty(), "a tray accepts exactly one held offering");
            RitualPedestalBlockEntity pedestal = (RitualPedestalBlockEntity) level.getBlockEntity(pedestals[i]);
            test.assertTrue(ItemStack.isSameItemSameComponents(pedestal.getHeld(), offerings[i]),
                    "the tray stores the exact offering and its components");
        }

        var foundOffering = ChinkonHanshouBehavior.findOffering(level, core.activeMatch());
        test.assertTrue(foundOffering != null, "the existing Chinkon behavior recognizes a placed residual codex");
        if (foundOffering != null) {
            test.assertValueEqual(foundOffering.boss(), Gensokyou.id("yamame"),
                    "the recognized offering retains its hosted boss identity");
            test.assertValueEqual(foundOffering.tier(), 1, "the recognized offering retains its tier");
        }

        // Click the +Z/front face while holding an unrelated item: the ordinary ritual menu must open.
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        BlockHitResult coreHit = new BlockHitResult(Vec3.atCenterOf(anchor), Direction.SOUTH, anchor, false);
        player.gameMode.useItemOn(player, level, player.getMainHandItem(),
                InteractionHand.MAIN_HAND, coreHit);
        RitualCoreMenu menu = menuOpenedBy(player);
        test.assertTrue(menu != null, "right-clicking the monument opens the existing RitualCoreMenu");
        test.assertValueEqual(player.getMainHandItem().getCount(), 1,
                "opening the core menu does not consume the held item");
        if (menu != null) {
            test.assertTrue(menu.coreSocketShown(), "the ordinary ritual menu exposes the spirit-core socket");
            ItemStack battery = new ItemStack(ModItems.SPIRIT_CORES.get(0).get());
            test.assertTrue(menu.getSlot(0).mayPlace(battery), "the menu socket accepts a real spirit core");
            test.assertFalse(menu.getSlot(0).mayPlace(new ItemStack(Items.STICK)),
                    "the menu socket rejects unrelated items");
            ItemStack remainder = core.batteryHandler().insertItem(0, battery.copy(), false);
            test.assertTrue(remainder.isEmpty(), "the menu's backing core slot stores a spirit core");
            test.assertTrue(menu.getSlot(0).getItem().is(battery.getItem()),
                    "the real menu immediately reads the core's backing battery slot");
            test.assertTrue(menu.getSlot(0).remove(1).is(battery.getItem()),
                    "the real menu slot can return the inserted spirit core");
        }

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        for (int i = 0; i < CORNERS.length; i++) {
            BlockPos tray = anchor.offset(CORNERS[i][0], 0, CORNERS[i][1]);
            BlockHitResult trayHit = new BlockHitResult(Vec3.atCenterOf(tray), Direction.UP, tray, false);
            player.gameMode.useItemOn(player, level, player.getMainHandItem(),
                    InteractionHand.MAIN_HAND, trayHit);
            test.assertTrue(((RitualPedestalBlockEntity) level.getBlockEntity(pedestals[i]))
                            .getHeld().isEmpty(),
                    "empty-hand tray interaction clears that pedestal");
            test.assertValueEqual(player.getInventory().countItem(offerings[i].getItem()), 1,
                    "taking a tray item returns exactly one original offering to the player");
        }
        test.succeed();
    }

    private static RitualCoreMenu menuOpenedBy(CapturingFakePlayer player) {
        return player.openedMenu();
    }

    private static final class CapturingFakePlayer extends FakePlayer {
        private RitualCoreMenu openedMenu;

        private CapturingFakePlayer(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "chinkon_monument_test"));
        }

        @Override
        public OptionalInt openMenu(MenuProvider provider,
                                    Consumer<RegistryFriendlyByteBuf> extraDataWriter) {
            if (provider != null) {
                var menu = provider.createMenu(1, getInventory(), this);
                if (menu instanceof RitualCoreMenu ritualMenu) {
                    openedMenu = ritualMenu;
                }
            }
            return OptionalInt.of(1);
        }

        private RitualCoreMenu openedMenu() {
            return openedMenu;
        }
    }
}
