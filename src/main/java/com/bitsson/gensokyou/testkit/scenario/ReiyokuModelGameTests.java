package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.ritual.behavior.ReiyokuBehavior;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.ModAttachments;
import com.bitsson.gensokyou.spirit.SpiritPowerData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Exercises the original enabled, player-in-bath charging behavior on every model tier. */
@GameTestHolder("gensokyou_model_only")
@PrefixGameTestTemplate(false)
public final class ReiyokuModelGameTests {
    private static final String TEMPLATE = "gensokyou_model_only:test/model_ritual";
    private static final int FLAGS = 2 | 16 | 32;
    private static final BlockPos LOCAL_ANCHOR = new BlockPos(16, 3, 16);

    @net.neoforged.neoforge.gametest.GameTestGenerator
    public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 1; tier <= 5; tier++) {
            int currentTier = tier;
            tests.add(new TestFunction("reiyokuModel", "gensokyou_model_only:reiyoku_t" + tier + "_charging",
                    TEMPLATE, 400, 0, true,
                    helper -> ModelRitualFrameworkGameTests.withoutLegacy(() -> charging(helper, currentTier))));
        }
        return tests;
    }

    private static void charging(GameTestHelper helper, int tier) {
        ServerLevel level = helper.getLevel();
        BlockPos anchor = helper.absolutePos(LOCAL_ANCHOR);
        ModelRitualLayout layout = ModelRitualLayout.byId(
                "gensokyou:reiyoku_circle" + (tier == 1 ? "" : "_t" + tier));
        for (var entry : layout.targets(anchor).entrySet()) {
            level.getChunk(entry.getKey().getX() >> 4, entry.getKey().getZ() >> 4);
            level.setBlock(entry.getKey(), entry.getValue(), FLAGS);
        }
        ModelRitualAssembly.bind(level, anchor, layout);
        tick((RitualCoreBlockEntity) level.getBlockEntity(anchor), 20);

        var core = (RitualCoreBlockEntity) level.getBlockEntity(anchor);
        helper.assertTrue(core.activeMatch() != null && core.activeMatch().isModel(),
                "the authored bath model forms without the legacy ritual template");
        helper.assertValueEqual(core.activeMatch().level(), tier, "model anchor keeps its business tier");
        helper.assertTrue(core.pedestalPositions().isEmpty(), "the player-in-bath ritual has no offering seats");
        helper.assertValueEqual(core.getCapacity(), ReiyokuBehavior.capacity(tier),
                "the shared core uses the original Reiyoku cache capacity");

        ServerPlayer eligible = player(helper, anchor, tier, 0.5, 0.5);
        ServerPlayer tooAdvanced = tier < 5 ? player(helper, anchor, tier + 1, 2.5, 0.5) : null;
        ServerPlayer outside = player(helper, anchor, tier, 4.5, 0.5);
        core.receive(core.getCapacity());
        helper.assertTrue(core.start(eligible), "the original ritual start path enables Reiyoku");
        helper.assertTrue(core.isEnabled(), "charging remains controlled by the original enabled toggle");

        float eligibleBefore = ModAttachments.get(eligible).current();
        float advancedBefore = tooAdvanced == null ? 0F : ModAttachments.get(tooAdvanced).current();
        float outsideBefore = ModAttachments.get(outside).current();
        long storedBefore = core.getStored();
        tick(core, 20);

        helper.assertTrue(ModAttachments.get(eligible).current() > eligibleBefore,
                "an eligible player standing in the r<=3 bath receives spirit");
        helper.assertValueEqual(ModAttachments.get(outside).current(), outsideBefore,
                "a same-tier player outside the bath is not charged");
        if (tooAdvanced != null) {
            helper.assertValueEqual(ModAttachments.get(tooAdvanced).current(), advancedBefore,
                    "a player above the ritual tier is not charged");
        }
        helper.assertTrue(core.getStored() < storedBefore, "bath charging spends the original core cache");

        core.stop();
        float stoppedCurrent = ModAttachments.get(eligible).current();
        long stoppedStored = core.getStored();
        tick(core, 20);
        helper.assertValueEqual(ModAttachments.get(eligible).current(), stoppedCurrent,
                "stopping immediately gates the original player charging behavior");
        helper.assertValueEqual(core.getStored(), stoppedStored, "a stopped bath no longer spends cache");
        helper.succeed();
    }

    private static ServerPlayer player(GameTestHelper helper, BlockPos anchor, int tier, double dx, double dz) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        float maximum = (float) ReiyokuBehavior.standardMaxSpirit(tier);
        ModAttachments.setQuiet(player, new SpiritPowerData(0F, maximum, tier, 0F,
                0F, List.of(), 0F, true));
        player.setPos(anchor.getX() + dx, anchor.getY() + 0.01, anchor.getZ() + dz);
        return player;
    }

    private static void tick(RitualCoreBlockEntity core, int ticks) {
        for (int i = 0; i < ticks; i++) {
            RitualCoreBlockEntity.serverTick(core.getLevel(), core.getBlockPos(), core.getBlockState(), core);
        }
    }

    private ReiyokuModelGameTests() {}
}
