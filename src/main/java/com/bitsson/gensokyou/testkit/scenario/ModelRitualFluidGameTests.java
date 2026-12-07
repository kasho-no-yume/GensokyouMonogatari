package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.ModelRitualCoreBlock;
import com.bitsson.gensokyou.block.ModelRitualPartBlock;
import com.bitsson.gensokyou.block.ModelRitualPedestalBlock;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.ritual.migration.MigrationContents;
import com.bitsson.gensokyou.ritual.migration.RitualMigration;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Exercises real fluid spread against model roles and a submerged, inventory-bearing assembly. */
@GameTestHolder("gensokyou_models")
public final class ModelRitualFluidGameTests {
    private static final int FLAGS = 2 | 16 | 32;

    @GameTestGenerator
    public static Collection<TestFunction> fluids() {
        return List.of(
                test("water_above", h -> roles(h, Fluids.WATER, Direction.UP)),
                test("water_side", h -> roles(h, Fluids.WATER, Direction.WEST)),
                test("lava_above", h -> roles(h, Fluids.LAVA, Direction.UP)),
                test("lava_side", h -> roles(h, Fluids.LAVA, Direction.WEST)),
                test("submerged_core", h -> submerged(h, "gensokyou:watatsumi_sanctuary")),
                test("submerged_offerings_reload", h -> submerged(h, "gensokyou:chinkon_monument")));
    }

    private static TestFunction test(String name, Consumer<GameTestHelper> body) {
        return new TestFunction("modelFluids", "gensokyou_models:fluid_" + name,
                "gensokyou_models:test/model_ritual", 120, 0, true, body);
    }

    private static void roles(GameTestHelper h, FlowingFluid fluid, Direction sourceDirection) {
        var world = h.getLevel();
        var target = h.absolutePos(new BlockPos(4, 4, 4));
        var source = target.relative(sourceDirection);
        // A stone chamber forces the source toward the tested face, including horizontal flow.
        for (var pos : BlockPos.betweenClosed(target.offset(-2, -1, -2), target.offset(2, 2, 2)))
            world.setBlock(pos, Blocks.STONE.defaultBlockState(), FLAGS);
        int blocks = 0, states = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof ModelRitualCoreBlock || block instanceof ModelRitualPartBlock
                    || block instanceof ModelRitualPedestalBlock)) continue;
            blocks++;
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                world.setBlock(target, Blocks.AIR.defaultBlockState(), FLAGS);
                world.setBlock(source, Blocks.AIR.defaultBlockState(), FLAGS);
                world.setBlock(target, state, FLAGS);
                var entity = world.getBlockEntity(target);
                world.setBlock(source, fluid.getSource(false).createLegacyBlock(), FLAGS);
                fluid.tick(world, source, world.getFluidState(source));
                h.assertValueEqual(world.getBlockState(target), state, "fluid preserves " + state);
                h.assertTrue(entity != null && !entity.isRemoved() && world.getBlockEntity(target) == entity,
                        "fluid preserves the same core, proxy or offering BE: " + state);
                states++;
            }
        }
        world.setBlock(source, Blocks.AIR.defaultBlockState(), FLAGS);
        world.setBlock(target, Blocks.AIR.defaultBlockState(), FLAGS);
        world.setBlock(source, fluid.getSource(false).createLegacyBlock(), FLAGS);
        fluid.tick(world, source, world.getFluidState(source));
        h.assertTrue(world.getFluidState(target).getType().isSame(fluid), "the same chamber admits real fluid into air");
        world.setBlock(source, Blocks.AIR.defaultBlockState(), FLAGS);
        world.setBlock(target, Blocks.AIR.defaultBlockState(), FLAGS);
        h.assertTrue(blocks > 0, "the registered model roles were exercised");
        Gensokyou.LOGGER.info("[MODEL-FLUID] {} from {} preserved {} blocks / {} states", fluid, sourceDirection, blocks, states);
        h.succeed();
    }

    private static void submerged(GameTestHelper h, String id) {
        var world = h.getLevel();
        var anchor = h.absolutePos(new BlockPos(16, 4, 16));
        var layout = ModelRitualLayout.byId(id);
        for (var entry : layout.targets(anchor).entrySet()) {
            world.getChunk(entry.getKey().getX() >> 4, entry.getKey().getZ() >> 4);
            world.setBlock(entry.getKey(), entry.getValue(), FLAGS);
        }
        ModelRitualAssembly.bind(world, anchor, layout);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(anchor);
        RitualCoreBlockEntity.serverTick(world, anchor, core.getBlockState(), core);
        core.setEnabled(false);
        h.assertTrue(core.activeMatch() != null, "the assembly forms before submersion");
        Map<BlockPos, BlockState> original = new LinkedHashMap<>();
        layout.cells().keySet().forEach(offset -> original.put(anchor.offset(offset), world.getBlockState(anchor.offset(offset))));
        var offerings = new ArrayList<ItemStack>();
        for (var pos : layout.pedestalPositions(anchor)) {
            var stack = new ItemStack(Items.PAPER);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("submerged-slot-" + offerings.size()));
            offerings.add(stack);
            ((RitualPedestalBlockEntity) world.getBlockEntity(pos)).setHeld(stack.copy());
        }
        int radius = layout.radiusXZ() + 1;
        int height = (int) Math.ceil(layout.bounds().maxY) + 1;
        var sources = new ArrayList<BlockPos>();
        for (var pos : BlockPos.betweenClosed(anchor.offset(-radius, 0, -radius), anchor.offset(radius, height, radius))) {
            if (original.containsKey(pos)) continue;
            world.setBlock(pos, Blocks.WATER.defaultBlockState(), FLAGS);
            sources.add(pos.immutable());
        }
        // Includes the original failure: a source directly above the Watatsumi T0 anchor.
        for (var pos : sources) Fluids.WATER.tick(world, pos, world.getFluidState(pos));
        h.assertTrue(world.getBlockEntity(anchor) == core && !core.isRemoved(), "submersion preserves the renderer owner");
        h.runAfterDelay(20, () -> {
            assertAssembly(h, anchor, layout, original, offerings);
            RitualMigration.persistWorld(world, MigrationContents.snapshot(world, original.keySet()));
            ModelRitualGameTests.reloadBEs(world, original.keySet());
            h.assertTrue(core.isRemoved(), "reload replaces the original BE instance");
            var reloaded = (RitualCoreBlockEntity) world.getBlockEntity(anchor);
            RitualCoreBlockEntity.serverTick(world, anchor, reloaded.getBlockState(), reloaded);
            assertAssembly(h, anchor, layout, original, offerings);
            Gensokyou.LOGGER.info("[MODEL-FLUID] {} preserved {} cells / {} offerings through submersion and disk reload",
                    id, original.size(), offerings.size());
            h.succeed();
        });
    }

    private static void assertAssembly(GameTestHelper h, BlockPos anchor, ModelRitualLayout layout,
                                       Map<BlockPos, BlockState> original, List<ItemStack> offerings) {
        var world = h.getLevel();
        original.forEach((pos, state) -> h.assertValueEqual(world.getBlockState(pos), state, "submerged cell survives: " + pos));
        var match = ModelRitualAssembly.match(world, anchor);
        h.assertTrue(match != null && ModelRitualLayout.forMatch(match) == layout, "submerged model retains its exact structure");
        var core = (RitualCoreBlockEntity) world.getBlockEntity(anchor);
        h.assertTrue(!core.isRemoved() && core.activeMatch() != null, "submerged core remains active as a model host");
        var positions = layout.pedestalPositions(anchor);
        for (int i = 0; i < positions.size(); i++) {
            var pedestal = (RitualPedestalBlockEntity) world.getBlockEntity(positions.get(i));
            h.assertTrue(ItemStack.matches(pedestal.getHeld(), offerings.get(i)), "offering and components survive at slot " + i);
        }
    }
}
