package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.block.*;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.menu.WujinzangTerminalMenu;
import com.bitsson.gensokyou.network.CrystalStorageClickPayload;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.behavior.WujinzangStorage;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

@GameTestHolder("gensokyou_ritual_issues")
@PrefixGameTestTemplate(false)
public final class RitualIssueFixGameTests {
    private static final int FLAGS = 2 | 16 | 32;

    @GameTestGenerator public static Collection<TestFunction> issues() {
        var tests = new ArrayList<TestFunction>();
        tests.add(new TestFunction("ritualIssues", "gensokyou_ritual_issues:mining_and_lava",
                "gensokyou_ritual_issues:test/model_ritual", 100, 0, true, RitualIssueFixGameTests::miningAndLava));
        for (String id : List.of("chinkon_monument_t1", "yumewatari_circle", "wujinzang_vault", "wujinzang_vault_t5"))
            for (var facing : Direction.Plane.HORIZONTAL) {
                var layout = ModelRitualLayout.byId("gensokyou:" + id);
                // Published T1 Chinkon uses an unsuffixed identity.
                if (layout == null && id.equals("chinkon_monument_t1")) layout = ModelRitualLayout.chinkon(1);
                var selected = Objects.requireNonNull(layout);
                tests.add(new TestFunction("ritualIssues", "gensokyou_ritual_issues:" + id + "_" + facing.getName(),
                        "gensokyou_ritual_issues:test/model_ritual", 400, 0, true, h -> orientation(h, selected, facing)));
            }
        return tests;
    }

    private static void miningAndLava(GameTestHelper h) {
        var level = h.getLevel(); var pos = h.absolutePos(new BlockPos(16, 3, 16));
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "mining-issues"));
        player.setOnGround(true);
        for (var block : List.of(ModBlocks.RITUAL_CORE.get(), ModBlocks.RITUAL_PEDESTAL.get(), ModBlocks.PACKED_RITUAL.get())) {
            var state = block.defaultBlockState();
            h.assertTrue(player.hasCorrectToolForDrops(state), "independent ritual blocks allow empty-hand harvesting");
            double ticks = 1 / state.getDestroyProgress(player, level, pos);
            h.assertTrue(ticks >= 19 && ticks <= 21, "empty-hand mining is about one second: " + ticks);
        }
        var stones = new ArrayList<net.minecraft.world.level.block.Block>();
        ModBlocks.RITUAL_STONES.forEach(b -> stones.add(b.get()));
        ModBlocks.RITUAL_STONE_SLABS.forEach(b -> stones.add(b.get()));
        ModBlocks.RITUAL_STONE_STAIRS.forEach(b -> stones.add(b.get()));
        ModBlocks.RITUAL_STONE_WALLS.forEach(b -> stones.add(b.get()));
        for (var block : stones) {
            var state = block.defaultBlockState();
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            h.assertFalse(player.hasCorrectToolForDrops(state), "ritual stone products require a pickaxe");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WOODEN_PICKAXE));
            h.assertTrue(player.hasCorrectToolForDrops(state), "wooden pickaxe harvests every tier and shape");
            double ticks = 1 / state.getDestroyProgress(player, level, pos);
            h.assertTrue(ticks >= 18 && ticks <= 21, "wooden pickaxe mines in about one second: " + ticks);
        }
        level.setBlock(pos, Blocks.LAVA.defaultBlockState(), FLAGS);
        var drop = new net.minecraft.world.entity.item.ItemEntity(level, pos.getX() + .5, pos.getY() + .1, pos.getZ() + .5,
                new ItemStack(ModItems.SPIRIT_BOMB.get()));
        drop.setNoGravity(true); drop.setDeltaMovement(Vec3.ZERO); level.addFreshEntity(drop);
        h.assertTrue(drop.fireImmune(), "detonator uses vanilla fire-resistant item semantics");
        h.assertFalse(drop.hurt(level.damageSources().lava(), 1000), "lava damage is rejected");
        h.assertFalse(drop.hurt(level.damageSources().onFire(), 1000), "fire damage is rejected");
        h.runAfterDelay(40, () -> {
            h.assertTrue(drop.isAlive() && drop.getItem().is(ModItems.SPIRIT_BOMB.get()), "dropped detonator survives real lava ticks");
            h.succeed();
        });
    }

    private static void orientation(GameTestHelper h, ModelRitualLayout source, Direction facing) {
        var level = h.getLevel(); var anchor = h.absolutePos(new BlockPos(16, 3, 16));
        var layout = source.facing(facing);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(level, anchor);
        layout.targets(anchor).keySet().forEach(pos -> level.getChunk(pos.getX() >> 4, pos.getZ() >> 4));
        level.setBlock(anchor.below(), Blocks.STONE.defaultBlockState(), FLAGS);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ritual-issues")) {
            @Override public void displayClientMessage(Component message, boolean overlay) {
                com.bitsson.gensokyou.Gensokyou.LOGGER.info("[RITUAL-ISSUES] {}", message.getString());
            }
        };
        player.getAbilities().mayBuild = true;
        player.setPos(anchor.getX() + .5, anchor.getY() + 1, anchor.getZ() + 2);
        player.setYRot(facing.getOpposite().toYRot());
        player.setItemInHand(InteractionHand.MAIN_HAND, source.coreStack());
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(anchor), Direction.UP, anchor.below(), false));
        h.assertTrue(level.getBlockEntity(anchor) instanceof PackedRitualBlockEntity, "real core item places a package");
        var packed = (PackedRitualBlockEntity) level.getBlockEntity(anchor);
        h.assertValueEqual(ModelRitualOrientation.facing(packed.getBlockState()), facing, "player view determines facing");
        h.assertValueEqual(packed.freshStructure(), layout.structure(), "package stores oriented structure");
        var preview = MigrationPreview.decode(packed.getUpdateTag(level.registryAccess()).getCompound("Preview"));
        h.assertValueEqual(ModelRitualLayout.at(preview.get(BlockPos.ZERO)), layout, "preview agrees with orientation");
        RitualMigration.useFresh(player, anchor, packed);
        h.assertTrue(level.getBlockEntity(anchor) instanceof RitualCoreBlockEntity, "fresh expansion commits");
        var core = (RitualCoreBlockEntity) level.getBlockEntity(anchor);
        WujinzangModelGameTests.tick(core, 20);
        verify(h, core, layout);
        boolean vault = source.pattern().equals(com.bitsson.gensokyou.ritual.RitualBehaviors.WUJINZANG);
        var named = new ItemStack(Items.DIAMOND_SWORD);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("转向库存"));
        if (vault) {
            WujinzangModelGameTests.start(h, core, player);
            WujinzangStorage.insert(level, core.activeMatch(), new ItemStack(Items.DIAMOND, 37), core.wujinzangVault());
            WujinzangStorage.insert(level, core.activeMatch(), named, core.wujinzangVault());
            var terminal = new WujinzangTerminalMenu(31, player.getInventory(), anchor);
            terminal.applyNav("钻石", 0, -1, List.of("item.minecraft.diamond"));
            terminal.handleClick(player, CrystalStorageClickPayload.TAKE_STACK, new ItemStack(Items.DIAMOND));
            h.assertValueEqual(terminal.getCarried().getCount(), 37, "Chinese search selects translated item on dedicated server");
            terminal.handleClick(player, CrystalStorageClickPayload.PUT_ALL, ItemStack.EMPTY);
            h.assertTrue(terminal.getCarried().isEmpty(), "searched stack returns to the real bank");
        }
        var occupied = new HashSet<>(layout.targets(anchor).keySet());
        if (vault) WujinzangStorage.segments(level, core.activeMatch(), core.getWujinzangVault()).forEach(s -> occupied.add(s.pos()));
        RitualMigration.persistWorld(level, MigrationContents.snapshot(level, occupied));
        ModelRitualGameTests.reloadBEs(level, occupied);
        core = (RitualCoreBlockEntity) level.getBlockEntity(anchor); WujinzangModelGameTests.tick(core, 20);
        verify(h, core, layout);
        player.setPos(anchor.getX() + .5, anchor.getY() + 1, anchor.getZ() + 2);
        var token = RitualMigration.pack(player, core, phase -> {});
        var next = facing.getClockWise();
        level.setBlock(anchor, ModBlocks.PACKED_RITUAL.get().defaultBlockState().setValue(ModelRitualOrientation.FACING, next), FLAGS);
        packed = (PackedRitualBlockEntity) level.getBlockEntity(anchor); packed.setToken(token);
        var record = MigrationLedger.get(level).record(token.id());
        var upgraded = vault ? RitualCoreUpgrade.targetLayout(token, ModelRitualLayout.byId("gensokyou:wujinzang_vault_t5").id()) : null;
        if (upgraded != null) {
            var config = RitualCoreUpgrade.orientedConfiguration(record, upgraded.id(), next);
            h.assertValueEqual(ModelRitualLayout.fromStructure(config.getCompound("Structure")), upgraded.facing(next),
                    "upgrade keeps the selected target orientation");
        }
        var targets = RitualMigration.expansionPlan(level, anchor, record);
        RitualMigration.expand(player, anchor, record, targets, List.of(), phase -> {});
        core = (RitualCoreBlockEntity) level.getBlockEntity(anchor); WujinzangModelGameTests.tick(core, 20);
        verify(h, core, source.facing(next));
        if (vault) {
            h.assertValueEqual(WujinzangStorage.aggregate(level, core.activeMatch()).stream().mapToLong(WujinzangStorage.Agg::count).sum(), 38L,
                    "rotation and migration preserve total counts");
            h.assertTrue(ItemStack.isSameItemSameComponents(named, WujinzangStorage.extract(level, core.activeMatch(), named, 1)),
                    "component-bearing inventory survives rotated migration");
        }
        h.succeed();
    }

    private static void verify(GameTestHelper h, RitualCoreBlockEntity core, ModelRitualLayout layout) {
        var level = h.getLevel(); var anchor = core.getBlockPos();
        h.assertValueEqual(ModelRitualLayout.at(core.getBlockState()), layout, "anchor resolves the oriented layout");
        h.assertTrue(core.activeMatch() != null, "all oriented cells form");
        h.assertValueEqual(ModelRitualLayout.forMatch(core.activeMatch()), layout, "match carries orientation");
        h.assertValueEqual(core.pedestalPositions(), layout.pedestalPositions(anchor), "logical seat order survives rotation");
        for (var offset : layout.cells().keySet()) {
            var pos = anchor.offset(offset);
            var link = ModelRitualAssembly.link(level, pos);
            h.assertTrue(link != null && link.layout() == layout && link.anchor(pos).equals(anchor), "each rotated cell retains its unique owner");
            h.assertValueEqual(ModelRitualAssembly.collisionShape(level, pos), layout.cells().get(offset).collisionShape(), "world collision agrees");
        }
        if (layout.pattern().equals(com.bitsson.gensokyou.ritual.RitualBehaviors.WUJINZANG))
            for (var segment : WujinzangStorage.segments(level, core.activeMatch(), core.getWujinzangVault())) {
                h.assertTrue(segment.crystal() != null && segment.crystal().ownedBy(level.dimension().location().toString(), anchor), "rotated crystal stays bound");
                h.assertValueEqual(WujinzangCrystalAttachment.offset(level, segment.pos()),
                        WujinzangCrystalAttachment.offset(layout.logicalSlotAt(segment.index())), "crystal rendering follows the same seat");
            }
    }
}
