package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.item.DollItem;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.RitualBuilderPlacement;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.RitualMatcher;
import com.bitsson.gensokyou.ritual.RitualPattern;
import com.bitsson.gensokyou.ritual.RitualPatternLoader;
import com.bitsson.gensokyou.ritual.doll.DollWorkshopState;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.List;

/** Dedicated-server coverage for the tier-three doll workshop and its real item ports. */
@GameTestHolder(Gensokyou.MODID)
@PrefixGameTestTemplate(false)
public final class DollWorkshopGameTests {
    private static final String TEMPLATE = "test/doll_workshop";
    private static final BlockPos CORE = new BlockPos(15, 3, 15);
    private static final BlockPos CHEST = CORE.offset(6, 4, -13);
    private static final BlockPos OTHER_CHEST = CHEST.east();

    private static final String STICK_PROGRAM = """
            {"version":1,"name":"stick-batch","steps":[
              {"op":"take","dx":6,"dy":4,"dz":-13,"id":"minecraft:stick","count":4},
              {"op":"take","dx":6,"dy":4,"dz":-13,"id":"minecraft:oak_planks","count":2},
              {"op":"craft","id":"minecraft:stick","count":1}
            ]}
            """;
    private static final String CAKE_AND_SHORTAGE_PROGRAM = """
            {"version":1,"name":"cake-and-shortage","steps":[
              {"op":"wait","ticks":180},
              {"op":"take","dx":6,"dy":4,"dz":-13,"id":"minecraft:milk_bucket","count":3},
              {"op":"take","dx":6,"dy":4,"dz":-13,"id":"minecraft:sugar","count":2},
              {"op":"take","dx":6,"dy":4,"dz":-13,"id":"minecraft:egg","count":1},
              {"op":"take","dx":6,"dy":4,"dz":-13,"id":"minecraft:wheat","count":3},
              {"op":"craft","id":"minecraft:cake","count":1},
              {"op":"take","dx":6,"dy":4,"dz":-13,"id":"minecraft:stick","count":4}
            ]}
            """;

    private DollWorkshopGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 900)
    public static void tierThreeWorkshopCraftsAndTransfersAtomically(GameTestHelper test) {
        var pattern = RitualPatternLoader.byId(Gensokyou.id("doll_orchestration_circle"))
                .orElseThrow(() -> new AssertionError("doll orchestration pattern did not load"));
        var tierThree = pattern.levels().stream().filter(slice -> slice.level() == 3).findFirst()
                .orElseThrow(() -> new AssertionError("doll orchestration tier three is missing"));
        for (RitualPattern.BlockEntry entry : tierThree.blocks()) {
            var state = RitualBuilderPlacement.resolveState(pattern, entry, 3);
            if (state != null) {
                test.setBlock(CORE.offset(entry.x(), entry.y(), entry.z()), state);
            }
        }

        placeAdjacentChests(test);
        ServerPlayer owner = mockPlayer(test);
        owner.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
        owner.setPos(test.absolutePos(CORE).getX() + 0.5, test.absolutePos(CORE).getY() + 1,
                test.absolutePos(CORE).getZ() + 0.5);
        var chest = chestContainer(test);
        test.assertTrue(chest != null && chest.getContainerSize() == 54,
                "adjacent chests are exposed as one double-chest inventory");
        chest.setItem(0, new ItemStack(Items.STICK, 6));
        chest.setItem(1, new ItemStack(Items.OAK_PLANKS, 2));
        chest.setItem(2, new ItemStack(Items.MILK_BUCKET));
        chest.setItem(27, new ItemStack(Items.MILK_BUCKET));
        chest.setItem(28, new ItemStack(Items.MILK_BUCKET));
        chest.setItem(3, new ItemStack(Items.SUGAR, 2));
        chest.setItem(4, new ItemStack(Items.EGG, 1));
        chest.setItem(5, new ItemStack(Items.WHEAT, 3));

        test.runAfterDelay(1, () -> awaitFormed(test, owner, 0));
    }

    private static void awaitFormed(GameTestHelper test, ServerPlayer owner, int waited) {
        BlockPos corePos = test.absolutePos(CORE);
        if (!(test.getLevel().getBlockEntity(corePos) instanceof RitualCoreBlockEntity core)) {
            cleanup(owner);
            test.assertTrue(false, "tier-three ritual core block entity exists");
            return;
        }
        RitualMatch match = core.activeMatch();
        if (match == null) {
            if (waited >= 20) {
                cleanup(owner);
                test.assertTrue(false, "server core scan recognizes the tier-three doll array");
                return;
            }
            test.runAfterDelay(1, () -> awaitFormed(test, owner, waited + 1));
            return;
        }

        test.assertValueEqual(match.patternId(), Gensokyou.id("doll_orchestration_circle"),
                "the real core scan selects the doll workshop");
        test.assertValueEqual(match.level(), 3, "the lower tier-three slice is recognized");
        List<BlockPos> stands = core.pedestalPositions();
        test.assertTrue(stands.size() >= 2, "tier-three workshop exposes at least two doll stands");
        RitualPedestalBlockEntity first = test.getLevel().getBlockEntity(stands.get(0))
                instanceof RitualPedestalBlockEntity pedestal ? pedestal : null;
        RitualPedestalBlockEntity second = test.getLevel().getBlockEntity(stands.get(1))
                instanceof RitualPedestalBlockEntity pedestal ? pedestal : null;
        test.assertTrue(first != null && second != null, "two formed ritual stands have block entities");
        first.setHeld(ModItems.DOLL.get().getDefaultInstance());
        second.setHeld(ModItems.DOLL.get().getDefaultInstance());

        var workshop = (DollWorkshopState) core.behaviorState();
        test.assertTrue(workshop != null, "the formed core owns a per-core DollWorkshopState");
        test.assertTrue(workshop.submit(owner, core, 0, STICK_PROGRAM, true).startsWith("已派工"),
                "first doll accepts the stick and crafting program");
        test.assertTrue(workshop.submit(owner, core, 1, CAKE_AND_SHORTAGE_PROGRAM, true).startsWith("已派工"),
                "second doll accepts the cake and competing transfer program");
        core.receive(8192);
        core.setEnabled(true);
        pollTasks(test, owner, core, workshop, first, second, 0);
    }

    private static void pollTasks(GameTestHelper test, ServerPlayer owner, RitualCoreBlockEntity core,
                                  DollWorkshopState workshop, RitualPedestalBlockEntity first,
                                  RitualPedestalBlockEntity second, int waited) {
        List<DollWorkshopState.TaskView> tasks = workshop.tasks();
        boolean finished = tasks.size() == 2 && tasks.stream().allMatch(task ->
                task.status() == DollWorkshopState.TaskStatus.COMPLETED
                        || task.status() == DollWorkshopState.TaskStatus.FAILED);
        if (!finished) {
            if (waited >= 700) {
                cleanup(owner);
                test.assertTrue(false, "both doll jobs reach terminal states: " + tasks);
                return;
            }
            test.runAfterDelay(1, () -> pollTasks(test, owner, core, workshop, first, second, waited + 1));
            return;
        }

        cleanup(owner);
        test.assertValueEqual(tasks.get(0).status(), DollWorkshopState.TaskStatus.COMPLETED,
                "the first sufficiency claim finishes");
        test.assertValueEqual(tasks.get(1).status(), DollWorkshopState.TaskStatus.FAILED,
                "the second four-stick claim fails after only two remain");
        test.assertTrue(tasks.get(1).message().contains("实际只有 2 个"),
                "shortage reports the merged chest's remaining count");

        var combined = chestContainer(test);
        test.assertTrue(combined != null, "double chest remains accessible after jobs finish");
        test.assertValueEqual(combined.countItem(Items.STICK), 2,
                "failed transfer leaves the exact two-stick remainder in the double chest");
        test.assertValueEqual(combined.countItem(Items.OAK_PLANKS), 0, "stick recipe consumes both planks");
        test.assertValueEqual(combined.countItem(Items.MILK_BUCKET), 0, "cake job takes all milk buckets");
        test.assertValueEqual(combined.countItem(Items.SUGAR), 0, "cake job takes both sugar");
        test.assertValueEqual(combined.countItem(Items.EGG), 0, "cake job takes the egg");
        test.assertValueEqual(combined.countItem(Items.WHEAT), 0, "cake job takes all wheat");

        ItemStack firstDoll = first.getHeld();
        ItemStack secondDoll = second.getHeld();
        test.assertValueEqual(countDoll(firstDoll, Items.STICK), 8,
                "first doll retains four transferred and four crafted sticks");
        test.assertValueEqual(countDoll(firstDoll, Items.OAK_PLANKS), 0, "no plank disappears into the doll bag");
        test.assertValueEqual(countDoll(secondDoll, Items.CAKE), 1, "second doll crafts one cake");
        test.assertValueEqual(countDoll(secondDoll, Items.BUCKET), 3,
                "cake crafting returns all three milk buckets to the doll bag");
        test.assertValueEqual(countDoll(secondDoll, Items.STICK), 0,
                "failed final step moves none of the two remaining sticks");

        CompoundTag saved = new CompoundTag();
        workshop.save(saved);
        var restored = new DollWorkshopState();
        restored.load(saved);
        test.assertValueEqual(restored.revision(), 2, "workshop draft revision survives NBT reload");
        test.assertValueEqual(restored.tasks().stream().map(DollWorkshopState.TaskView::status).toList(),
                tasks.stream().map(DollWorkshopState.TaskView::status).toList(),
                "completed and failed task summaries survive NBT reload");
        test.assertValueEqual(RitualMatcher.matchAt(test.getLevel(), test.absolutePos(CORE))
                        .map(RitualMatch::level).orElse(-1), 3,
                "workshop operations leave the tier-three array formed");
        test.succeed();
    }

    private static int countDoll(ItemStack doll, net.minecraft.world.item.Item item) {
        int count = 0;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = DollItem.getSlot(doll, slot);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    private static void placeAdjacentChests(GameTestHelper test) {
        var facing = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        test.getLevel().setBlock(test.absolutePos(CHEST), facing.setValue(ChestBlock.TYPE, ChestType.LEFT), 2);
        test.getLevel().setBlock(test.absolutePos(OTHER_CHEST), facing.setValue(ChestBlock.TYPE, ChestType.RIGHT), 2);
    }

    private static net.minecraft.world.Container chestContainer(GameTestHelper test) {
        var state = test.getLevel().getBlockState(test.absolutePos(CHEST));
        if (!(state.getBlock() instanceof ChestBlock chest)
                || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
            return null;
        }
        return ChestBlock.getContainer(chest, state, test.getLevel(), test.absolutePos(CHEST), false);
    }

    private static ServerPlayer mockPlayer(GameTestHelper test) {
        var server = test.getLevel().getServer();
        var cookie = CommonListenerCookie.createInitial(
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "doll_workshop_test"), false);
        var player = new ServerPlayer(server, test.getLevel(), cookie.gameProfile(), cookie.clientInformation()) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return true; }
        };
        var connection = new Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static void cleanup(ServerPlayer player) {
        player.getServer().getPlayerList().remove(player);
    }
}
