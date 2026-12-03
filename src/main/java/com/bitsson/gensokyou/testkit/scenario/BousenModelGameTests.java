package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.ritual.BousenLanterns;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.behavior.BousenBehavior;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Real candle placement and Bousen rescan behavior for each model tier. */
@GameTestHolder("gensokyou_bousen")
@PrefixGameTestTemplate(false)
public final class BousenModelGameTests {
    private static final String TEMPLATE = "gensokyou_models:test/model_ritual";
    private static final BlockPos ANCHOR = new BlockPos(16, 3, 16);
    private static final int FLAGS = 2 | 16 | 32;

    @GameTestGenerator
    public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 1; tier <= 3; tier++) {
            int currentTier = tier;
            tests.add(new TestFunction("bousenModel", "gensokyou_bousen:bousen_t" + tier + "_optional_candles",
                    TEMPLATE, 300, 0, true, helper -> optionalCandles(helper, currentTier)));
        }
        return tests;
    }

    private static void optionalCandles(GameTestHelper helper, int tier) {
        ServerLevel level = helper.getLevel();
        BlockPos anchor = helper.absolutePos(ANCHOR);
        ModelRitualLayout layout = ModelRitualLayout.byId(
                "gensokyou:bousen_circle" + (tier == 1 ? "" : "_t" + tier));
        for (var entry : layout.targets(anchor).entrySet()) {
            level.getChunk(entry.getKey().getX() >> 4, entry.getKey().getZ() >> 4);
            level.setBlock(entry.getKey(), entry.getValue(), FLAGS);
        }
        ModelRitualAssembly.bind(level, anchor, layout);
        helper.assertTrue(ModelRitualAssembly.match(level, anchor) != null,
                "all candle seats may be empty without breaking model formation");

        var core = (RitualCoreBlockEntity) level.getBlockEntity(anchor);
        tick(core);
        RitualMatch match = core.activeMatch();
        helper.assertTrue(match != null && match.isModel(), "the original core accepts the model layout");
        helper.assertValueEqual(BousenLanterns.positions(match).size(), layout.slots().size(),
                "each authored seat has one potential candle position");

        BlockPos support = layout.pedestalPositions(anchor).getFirst();
        BlockPos candle = support.above();
        helper.assertTrue(level.isEmptyBlock(candle), "the model leaves real candle cells open");
        helper.assertTrue(ModelRitualAssembly.link(level, support) != null,
                "the visible seat proxy retains its model ownership");
        helper.assertValueEqual(ModelRitualAssembly.offeringSlot(level, support), 0,
                "the real support proxy resolves to the first authored candle seat");
        helper.assertTrue(Blocks.CANDLE.defaultBlockState().canSurvive(level, candle),
                "the seat's actual collision top supports a vanilla candle");
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "bousen-model-candle"));
        player.getAbilities().mayBuild = true;
        player.setPos(candle.getX() + .5, candle.getY() + 2, candle.getZ() + .5);
        var hit = level.clip(new ClipContext(
                new Vec3(candle.getX() + .5, candle.getY() + 2, candle.getZ() + .5),
                new Vec3(candle.getX() + .5, support.getY(), candle.getZ() + .5),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        helper.assertValueEqual(hit.getBlockPos(), support, "a real top-surface ray hits the candle seat");
        helper.assertValueEqual(hit.getDirection(), Direction.UP, "the seat supplies an upward placement face");

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CANDLE, 2));
        var result = player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(result.consumesAction(), "vanilla candle placement is allowed through the model pedestal");
        helper.assertTrue(level.getBlockState(candle).is(Blocks.CANDLE),
                "the candle is a real world block above the seat; found " + level.getBlockState(candle));
        helper.assertValueEqual(player.getMainHandItem().getCount(), 1, "vanilla placement consumes one candle item");
        helper.assertTrue(((RitualPedestalBlockEntity) level.getBlockEntity(support)).getHeld().isEmpty(),
                "the candle was not swallowed into the offering inventory");

        level.setBlock(candle, Blocks.CANDLE.defaultBlockState()
                .setValue(CandleBlock.CANDLES, 2).setValue(CandleBlock.LIT, true), FLAGS);
        helper.assertTrue(ModelRitualAssembly.match(level, anchor) != null,
                "placing a candle does not become a structural dependency");
        BousenBehavior behavior = new BousenBehavior();
        behavior.serverPassiveTick(level, anchor, match, core);
        helper.assertValueEqual(core.bousenLanternTotal(), layout.slots().size(),
                "empty seats remain in the original tier's fixed extinguished-seat denominator");
        helper.assertValueEqual(core.bousenLitCount(), 1,
                "a stacked two-candle block still counts as one lit seat");
        helper.assertValueEqual(core.bousenLitMask(), 1L, "the first authored seat owns the first mask bit");
        helper.assertValueEqual(BousenBehavior.currentRate(tier, 1, layout.slots().size()), 0L,
                "fewer than half-lit seats stop production under the existing rule");
        helper.succeed();
    }

    private static void tick(RitualCoreBlockEntity core) {
        for (int i = 0; i < 20; i++) {
            RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
        }
    }

    private BousenModelGameTests() {}
}
