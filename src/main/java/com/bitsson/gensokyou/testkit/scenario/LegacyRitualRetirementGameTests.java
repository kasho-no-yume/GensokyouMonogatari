package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.block.ModelRitualCoreBlock;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.migration.MigrationStructure;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.EntityBlock;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("gensokyou_models")
@PrefixGameTestTemplate(false)
public final class LegacyRitualRetirementGameTests {
    @GameTest(template = "test/model_ritual", timeoutTicks = 100)
    public static void decorativeCoreAndRetiredWands(GameTestHelper h) {
        var level = h.getLevel(); var at = h.absolutePos(new BlockPos(3, 3, 3));
        var block = ModBlocks.RITUAL_CORE.get();
        h.assertFalse(block instanceof EntityBlock, "decorative core creates no BE or ticker");
        for (int tier = 0; tier <= 5; tier++) {
            var state = block.defaultBlockState().setValue(com.bitsson.gensokyou.block.RitualCoreBlock.TIER, tier);
            level.setBlock(at, state, 3);
            h.assertTrue(level.getBlockEntity(at) == null, "all decorative tiers have no BE");
            h.assertTrue(MigrationStructure.matchLoaded(level, at).isEmpty(), "decorative tiers cannot match or pack");
        }
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        for (var item : new Item[]{ModItems.RITUAL_BUILDER.get(), ModItems.RITUAL_WAND.get()}) {
            h.assertTrue(item.getClass() == Item.class, "retired tools are ordinary inert items");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
            h.assertFalse(item.use(level, player, InteractionHand.MAIN_HAND).getResult().consumesAction(), "use has no action");
        }
        h.assertTrue(level.getRecipeManager().byKey(com.bitsson.gensokyou.Gensokyou.id("ritual_builder")).isEmpty(), "builder recipe retired");
        for (String id : new String[]{"ritual_core", "ritual_stone", "ritual_pedestal"})
            h.assertTrue(level.getRecipeManager().byKey(com.bitsson.gensokyou.Gensokyou.id(id)).isPresent(), "retained recipe " + id);
        for (var layout : ModelRitualLayout.all()) {
            h.assertTrue(layout.anchorState().getBlock() instanceof ModelRitualCoreBlock, "model retains running anchor");
            h.assertTrue(ModBlockEntities.RITUAL_CORE.get().isValid(layout.anchorState()), "model retains actual BE registration");
        }
        ModelRitualFrameworkGameTests.assertLegacyAbsent(h);
        h.succeed();
    }
    private LegacyRitualRetirementGameTests() {}
}
