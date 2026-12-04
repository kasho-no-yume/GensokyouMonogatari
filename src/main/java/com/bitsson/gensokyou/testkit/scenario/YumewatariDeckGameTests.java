package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.ModelRitualPartBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;

import java.util.*;

/** Exercise real ray hits/BedItem placement and save-load cleanup, not just deck support. */
@GameTestHolder("gensokyou_yumewatari")
@PrefixGameTestTemplate(false)
public final class YumewatariDeckGameTests {
    private static final String TEMPLATE = "gensokyou_yumewatari:test/model_ritual";
    private static final int FLAGS = 2 | 16 | 32;
    private static final TicketType<BlockPos> OWNER_WAIT = TicketType.create("gensokyou_yumewatari_test", BlockPos::compareTo);

    @GameTestGenerator public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (int tier = 0; tier <= 2; tier++) {
            int t = tier;
            tests.add(new TestFunction("yumewatariDeck", "gensokyou_yumewatari:yumewatari_t" + tier + "_beds",
                    TEMPLATE, 200, 0, true, h -> beds(h, t)));
            tests.add(new TestFunction("yumewatariDeck", "gensokyou_yumewatari:yumewatari_t" + tier + "_old_parts",
                    TEMPLATE, 200, 0, true, h -> oldParts(h, t)));
        }
        tests.add(new TestFunction("yumewatariDeck", "gensokyou_yumewatari:yumewatari_unloaded_owner",
                TEMPLATE, 200, 0, true, YumewatariDeckGameTests::unloadedOwner));
        return tests;
    }

    private static ModelRitualLayout build(GameTestHelper h, int tier, BlockPos anchor) {
        var layout = ModelRitualLayout.byId("gensokyou:yumewatari_circle" + (tier == 0 ? "" : "_t" + tier));
        var world = h.getLevel();
        for (var entry : layout.targets(anchor).entrySet()) {
            world.getChunk(entry.getKey().getX() >> 4, entry.getKey().getZ() >> 4);
            world.setBlock(entry.getKey(), entry.getValue(), FLAGS);
        }
        ModelRitualAssembly.bind(world, anchor, layout);
        h.assertTrue(ModelRitualAssembly.match(world, anchor) != null, "real model assembly forms");
        return layout;
    }

    private static void beds(GameTestHelper h, int tier) {
        var world = h.getLevel(); var anchor = h.absolutePos(new BlockPos(16, 3, 16));
        var layout = build(h, tier, anchor);
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "yumewatari-deck"));
        player.getAbilities().mayBuild = true; player.setShiftKeyDown(true);
        int radius = tier + 2, placed = 0;
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            var foot = anchor.offset(x, 1, z);
            if (Math.abs(x) < radius && Math.abs(z) < radius)
                h.assertTrue(world.isEmptyBlock(foot), "entire inner bed layer is air, including picking-only proxies");
            for (var direction : Direction.Plane.HORIZONTAL) {
                var head = foot.relative(direction);
                if (Math.abs(head.getX() - anchor.getX()) > radius || Math.abs(head.getZ() - anchor.getZ()) > radius
                        || layout.cells().containsKey(foot.subtract(anchor)) || layout.cells().containsKey(head.subtract(anchor))) continue;
                h.assertTrue(world.isEmptyBlock(foot) && world.isEmptyBlock(head), "both bed halves start in air");
                var below = foot.below();
                var hit = world.clip(new ClipContext(Vec3.atCenterOf(foot).add(0, .4, 0),
                        Vec3.atCenterOf(below), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
                h.assertValueEqual(hit.getBlockPos(), below, "top click hits deck at coreY, not a surface skin at coreY+1");
                h.assertValueEqual(hit.getDirection(), Direction.UP, "deck presents an upper face");
                h.assertTrue(Math.abs(hit.getLocation().y - (anchor.getY() + 1)) < 1e-7, "deck top is exactly coreY+1");
                player.setPos(foot.getX() + .5, foot.getY() + 3, foot.getZ() + .5);
                player.setYRot(direction.toYRot());
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.RED_BED));
                var result = player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
                h.assertTrue(result.consumesAction(), "real vanilla bed placement succeeds");
                h.assertTrue(world.getBlockState(foot).is(Blocks.RED_BED) && world.getBlockState(head).is(Blocks.RED_BED),
                        "both bed halves occupy coreY+1, never coreY+2");
                h.assertValueEqual(world.getBlockState(foot).getValue(BedBlock.PART), BedPart.FOOT, "bed foot is in clicked column");
                h.assertValueEqual(world.getBlockState(head).getValue(BedBlock.PART), BedPart.HEAD, "bed head follows facing");
                h.assertTrue(world.getBlockState(below).getCollisionShape(world, below).max(Direction.Axis.Y) == 1,
                        "bed feet meet the solid deck without a gap");
                h.assertTrue(!world.getBlockState(foot.above()).is(Blocks.RED_BED)
                        && !world.getBlockState(head.above()).is(Blocks.RED_BED), "no raised bed remains above");
                world.setBlock(foot, Blocks.AIR.defaultBlockState(), FLAGS);
                world.setBlock(head, Blocks.AIR.defaultBlockState(), FLAGS);
                placed++;
            }
        }
        h.assertTrue(placed >= 4 * (2 * tier + 3) * (2 * tier + 2), "all interior orientations were exercised");
        Gensokyou.LOGGER.info("[YUMEWATARI-DECK] T{} PASS: {} real bed placements at coreY+1", tier, placed);
        h.succeed();
    }

    private static void oldParts(GameTestHelper h, int tier) {
        var world = h.getLevel(); var anchor = h.absolutePos(new BlockPos(16, 3, 16));
        var layout = build(h, tier, anchor);
        var core = (RitualCoreBlockEntity) world.getBlockEntity(anchor);
        core.receive(1234);
        for (var pos : layout.pedestalPositions(anchor))
            ((com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity) world.getBlockEntity(pos)).setHeld(new ItemStack(Items.DIAMOND));
        List<BlockPos> obsolete = new ArrayList<>();
        int radius = tier + 2;
        List<BlockPos> oldOffsets = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            oldOffsets.add(new BlockPos(x, 1, z));
        }
        // The T2 approach steps also had y=16 faces outside the sleeping rectangle.
        if (tier == 2) oldOffsets.addAll(List.of(new BlockPos(-6, 1, -1), new BlockPos(-6, 1, 0),
                new BlockPos(-6, 1, 1), new BlockPos(-5, 1, 0), new BlockPos(0, 1, 5),
                new BlockPos(5, 1, 0), new BlockPos(6, 1, -1), new BlockPos(6, 1, 0), new BlockPos(6, 1, 1)));
        for (var offset : oldOffsets) {
            if (layout.cells().containsKey(offset)) continue;
            var pos = anchor.offset(offset);
            world.setBlock(pos, ModBlocks.YUMEWATARI_CIRCLE_PART.get().defaultBlockState(), FLAGS);
            var part = (ModelRitualPartBlockEntity) world.getBlockEntity(pos);
            part.bind(layout, anchor);
            // Round-trip the exact ownership format of a previously saved surface proxy.
            var saved = part.saveWithFullMetadata(world.registryAccess());
            world.removeBlockEntity(pos);
            var reloaded = new ModelRitualPartBlockEntity(pos, world.getBlockState(pos));
            reloaded.loadWithComponents(saved, world.registryAccess());
            world.setBlockEntity(reloaded); reloaded.onLoad();
            obsolete.add(pos);
        }
        var bed = anchor.above();
        var head = bed.south();
        var bedState = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        world.setBlock(bed, bedState.setValue(BedBlock.PART, BedPart.FOOT), FLAGS);
        world.setBlock(head, bedState.setValue(BedBlock.PART, BedPart.HEAD), FLAGS);
        obsolete.remove(bed); obsolete.remove(head);
        var foreign = anchor.offset(1, 1, 0);
        ((ModelRitualPartBlockEntity) world.getBlockEntity(foreign)).bind(layout, anchor.offset(1, 0, 0));
        obsolete.remove(foreign);
        var unbound = anchor.offset(-1, 1, 0);
        world.removeBlockEntity(unbound);
        world.setBlockEntity(new ModelRitualPartBlockEntity(unbound, world.getBlockState(unbound)));
        obsolete.remove(unbound);
        h.runAfterDelay(3, () -> {
            for (var pos : obsolete) h.assertTrue(world.isEmptyBlock(pos) && world.getBlockEntity(pos) == null, "obsolete owned surface proxy is removed on load");
            h.assertTrue(world.getBlockState(bed).is(Blocks.RED_BED) && world.getBlockState(head).is(Blocks.RED_BED), "scheduled repair preserves a replacement bed");
            h.assertTrue(world.getBlockState(foreign).is(ModBlocks.YUMEWATARI_CIRCLE_PART.get()), "another owner is never guessed or deleted");
            h.assertTrue(world.getBlockState(unbound).is(ModBlocks.YUMEWATARI_CIRCLE_PART.get()), "missing ownership fails closed");
            for (var cell : layout.cells().values()) if (cell.offset().getY() == 1) {
                var pos = anchor.offset(cell.offset());
                h.assertTrue(ModelRitualAssembly.link(world, pos) != null, "real rails, columns and trays survive");
            }
            h.assertTrue(world.getBlockEntity(anchor) == core && core.getStored() == 1234, "core identity and stored spirit survive cleanup");
            for (var pos : layout.pedestalPositions(anchor))
                h.assertTrue(((com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity) world.getBlockEntity(pos)).getHeld().is(Items.DIAMOND), "real offerings survive cleanup");
            h.assertTrue(ModelRitualAssembly.match(world, anchor) != null, "repaired assembly remains formed");
            Gensokyou.LOGGER.info("[YUMEWATARI-DECK] T{} PASS: {} saved surface proxies removed; foreign/unbound blocks and bed preserved", tier, obsolete.size());
            h.succeed();
        });
    }

    private static void unloadedOwner(GameTestHelper h) {
        var world = h.getLevel();
        var layout = ModelRitualLayout.byId("gensokyou:yumewatari_circle");
        var anchor = new BlockPos(640000, 80, 640008);
        var pos = anchor.offset(-2, 1, 0);
        var chunk = new ChunkPos(pos);
        // A synchronous getChunk only holds UNKNOWN for one tick. Retain exactly this FULL
        // chunk through the delayed assertion, without promoting its adjacent owner to FULL.
        world.getChunkSource().addRegionTicket(OWNER_WAIT, chunk, 0, pos);
        world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        h.assertFalse(world.hasChunkAt(anchor), "owner chunk starts unloaded");
        world.setBlock(pos, ModBlocks.YUMEWATARI_CIRCLE_PART.get().defaultBlockState(), FLAGS);
        var part = (ModelRitualPartBlockEntity) world.getBlockEntity(pos);
        part.bind(layout, anchor); part.onLoad();
        // The remote test chunk is loaded but not entity-ticking; invoke its due tick.
        world.getBlockState(pos).tick(world, pos, world.random);
        h.runAfterDelay(3, () -> {
            try {
                h.assertFalse(world.hasChunkAt(anchor), "repair never force-loads an owner");
                h.assertTrue(world.getBlockEntity(pos) == part, "cleanup waits for its exact owner");
                world.getChunk(anchor.getX() >> 4, anchor.getZ() >> 4);
                world.setBlock(anchor, layout.anchorState(), FLAGS);
                world.getBlockState(pos).tick(world, pos, world.random);
                h.assertTrue(world.isEmptyBlock(pos), "retry cleans the surface once the owner is loaded");
                h.assertTrue(world.getBlockEntity(anchor) instanceof RitualCoreBlockEntity, "retry preserves the owner");
                Gensokyou.LOGGER.info("[YUMEWATARI-DECK] unloaded owner PASS: deferred without force-loading, removed after owner load");
                h.succeed();
            } finally { world.getChunkSource().removeRegionTicket(OWNER_WAIT, chunk, 0, pos); }
        });
    }
}
