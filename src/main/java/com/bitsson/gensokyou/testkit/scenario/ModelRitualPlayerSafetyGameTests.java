package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.ritual.migration.MigrationLedger;
import com.bitsson.gensokyou.ritual.migration.RitualMigration;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@GameTestHolder("gensokyou_model_safety")
@PrefixGameTestTemplate(false)
public final class ModelRitualPlayerSafetyGameTests {
    private static final String TEMPLATE = "gensokyou_model_safety:test/model_ritual";
    private static final int FLAGS = 2 | 16 | 32;

    @GameTestGenerator
    public static Collection<TestFunction> safety() {
        var tests = new ArrayList<TestFunction>();
        for (int tier = 1; tier <= 5; tier++) {
            int t = tier;
            tests.add(new TestFunction("modelSafety", "gensokyou_model_safety:safety_pedestal_t" + t,
                    TEMPLATE, 400, 0, true, h -> pedestal(h, t)));
        }
        tests.add(new TestFunction("modelSafety", "gensokyou_model_safety:safety_bystanders",
                TEMPLATE, 400, 0, true, ModelRitualPlayerSafetyGameTests::bystanders));
        tests.add(new TestFunction("modelSafety", "gensokyou_model_safety:safety_rollback_and_retry",
                TEMPLATE, 400, 0, true, ModelRitualPlayerSafetyGameTests::rollbackAndRetry));
        tests.add(new TestFunction("modelSafety", "gensokyou_model_safety:safety_fresh_no_drop_recovery",
                TEMPLATE, 400, 0, true, ModelRitualPlayerSafetyGameTests::freshNoDropRecovery));
        return tests;
    }

    private static PackedRitualBlockEntity fresh(GameTestHelper h, BlockPos anchor, ModelRitualLayout layout) {
        var level = h.getLevel();
        ModelRitualFrameworkGameTests.loadNeighborFixtures(level, anchor);
        layout.targets(anchor).keySet().forEach(pos -> level.getChunk(pos.getX() >> 4, pos.getZ() >> 4));
        level.setBlock(anchor.below(), Blocks.STONE.defaultBlockState(), FLAGS);
        level.setBlock(anchor, ModBlocks.PACKED_RITUAL.get().defaultBlockState(), FLAGS);
        var packed = (PackedRitualBlockEntity) level.getBlockEntity(anchor);
        packed.setFreshLayout(layout);
        return packed;
    }

    private static void standAt(RecordingPlayer player, BlockPos pos) {
        player.setPos(pos.getX() + .5, pos.getY() + .125, pos.getZ() + .5);
    }

    private static void assertSafe(GameTestHelper h, RecordingPlayer player) {
        h.assertValueEqual(player.teleports, 1, "an affected player is teleported exactly once");
        h.assertTrue(h.getLevel().noCollision(player), "the destination has full player clearance");
        h.assertTrue(!h.getLevel().noCollision(player, player.getBoundingBox().move(0, -.01, 0)),
                "the destination has a solid surface immediately below the feet");
        h.assertValueEqual(player.fallDistance, 0F, "old fall distance is cleared");
        h.assertValueEqual(player.getDeltaMovement(), Vec3.ZERO, "old momentum is cleared");
    }

    private static void pedestal(GameTestHelper h, int tier) {
        var anchor = h.absolutePos(new BlockPos(16, 3, 16));
        var layout = ModelRitualLayout.chinkon(tier);
        var packed = fresh(h, anchor, layout);
        var player = new RecordingPlayer(h.getLevel());
        standAt(player, layout.pedestalPositions(anchor).getFirst());
        player.setYRot(37); player.setXRot(-12);
        player.fallDistance = 20; player.setDeltaMovement(1, -2, 1);
        if (tier == 1) {
            var obstacle = layout.pedestalPositions(anchor).get(1);
            h.getLevel().setBlock(obstacle, Blocks.STONE.defaultBlockState(), FLAGS);
            var position = player.position();
            RitualMigration.useFresh(player, anchor, packed);
            h.assertTrue(h.getLevel().getBlockEntity(anchor) == packed, "obstacle confirmation keeps the preview intact");
            h.assertValueEqual(player.teleports, 0, "the first obstacle confirmation does not teleport");
            h.assertValueEqual(player.position(), position, "preview confirmation leaves position unchanged");
        }
        RitualMigration.useFresh(player, anchor, packed);
        h.assertTrue(h.getLevel().getBlockEntity(anchor) instanceof RitualCoreBlockEntity, "fresh expansion commits");
        assertSafe(h, player);
        h.assertValueEqual(player.getYRot(), 37F, "yaw is preserved");
        h.assertValueEqual(player.getXRot(), -12F, "pitch is preserved");
        h.succeed();
    }

    private static void bystanders(GameTestHelper h) {
        var level = h.getLevel(); var anchor = h.absolutePos(new BlockPos(16, 3, 16));
        var layout = ModelRitualLayout.chinkon(1); var packed = fresh(h, anchor, layout);
        var builder = new RecordingPlayer(level);
        builder.setPos(anchor.getX() + 6, anchor.getY() + 1, anchor.getZ());
        var trapped = new RecordingPlayer(level);
        standAt(trapped, layout.pedestalPositions(anchor).getFirst());
        var spectator = new RecordingPlayer(level);
        spectator.setGameMode(GameType.SPECTATOR);
        standAt(spectator, layout.pedestalPositions(anchor).get(1));
        var outside = new RecordingPlayer(level);
        outside.setPos(anchor.getX() + 8, anchor.getY() + 1, anchor.getZ());
        var outsidePosition = outside.position(); var builderPosition = builder.position();
        var registered = List.of(trapped, spectator, outside);
        try {
            registered.forEach(level::addNewPlayer);
            RitualMigration.useFresh(builder, anchor, packed);
            h.assertTrue(level.getBlockEntity(anchor) instanceof RitualCoreBlockEntity, "a safe builder can expand around another player");
            assertSafe(h, trapped);
            h.assertValueEqual(spectator.teleports, 0, "spectators need no evacuation");
            h.assertValueEqual(outside.teleports, 0, "players outside the footprint stay put");
            h.assertValueEqual(outside.position(), outsidePosition, "outside position is unchanged");
            h.assertValueEqual(builder.teleports, 0, "a safe builder stays put");
            h.assertValueEqual(builder.position(), builderPosition, "safe builder position is unchanged");
        } finally {
            registered.forEach(RecordingPlayer::discard);
        }
        h.succeed();
    }

    private static void rollbackAndRetry(GameTestHelper h) {
        var level = h.getLevel(); var anchor = h.absolutePos(new BlockPos(16, 3, 16));
        var layout = ModelRitualLayout.chinkon(1); var packed = fresh(h, anchor, layout);
        var player = new RecordingPlayer(level);
        standAt(player, layout.pedestalPositions(anchor).getFirst());
        var original = player.position();
        int roofY = layout.targets(anchor).keySet().stream().mapToInt(BlockPos::getY).max().orElseThrow() + 1;
        var roof = new ArrayList<BlockPos>();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            var pos = new BlockPos(anchor.getX() + x, roofY, anchor.getZ() + z);
            roof.add(pos); level.setBlock(pos, Blocks.STONE.defaultBlockState(), FLAGS);
        }
        RitualMigration.useFresh(player, anchor, packed);
        h.assertTrue(level.getBlockEntity(anchor) instanceof PackedRitualBlockEntity, "blocked headroom rolls expansion back");
        h.assertValueEqual(player.teleports, 0, "a rejected expansion never moves the player");
        h.assertValueEqual(player.position(), original, "a rejected expansion preserves position");
        h.assertTrue(player.lastMessage.contains("unsafe_player_position"), "blocked headroom explains why expansion was rejected");
        var restoredPackage = (PackedRitualBlockEntity) level.getBlockEntity(anchor);
        h.assertTrue(restoredPackage.token() == null && restoredPackage.freshId().equals(packed.freshId()),
                "failed fresh expansion restores the original stateless core and confirmation identity");
        h.assertTrue(MigrationLedger.get(level).records().stream().filter(r -> r.data().getLong("Source") == anchor.asLong())
                .allMatch(r -> r.stage() == MigrationLedger.Stage.CANCELLED), "failed fresh journals are cancelled");
        roof.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS));
        boolean[] interrupted = {false};
        RitualMigration.useFresh(player, anchor, restoredPackage, phase -> {
                h.assertValueEqual(player.teleports, 0, "players are not moved before transaction completion");
                if (phase.equals("target_written")) { interrupted[0] = true; throw new IllegalStateException("injected safety rollback"); }
        });
        h.assertTrue(interrupted[0], "failure occurs after the relocation plan is prepared");
        h.assertValueEqual(player.position(), original, "a rolled-back transaction leaves the player in place");
        var retry = (PackedRitualBlockEntity) level.getBlockEntity(anchor);
        h.assertTrue(retry.token() == null && retry.freshId().equals(packed.freshId()), "write failure preserves the original new core");
        RitualMigration.useFresh(player, anchor, retry);
        h.assertTrue(level.getBlockEntity(anchor) instanceof RitualCoreBlockEntity, "fresh expansion commits after clearing the ceiling");
        assertSafe(h, player);
        h.succeed();
    }

    private static void freshNoDropRecovery(GameTestHelper h) {
        var level = h.getLevel(); var anchor = h.absolutePos(new BlockPos(16, 3, 16));
        var packed = fresh(h, anchor, ModelRitualLayout.chinkon(1));
        var player = new RecordingPlayer(level); standAt(player, anchor.above(3));
        List<String> checkpoints = new ArrayList<>();
        try {
            RitualMigration.useFresh(player, anchor, packed, stage -> {
                checkpoints.add(stage);
                if (stage.equals("target_committed")) throw new Crash();
            });
        } catch (Crash expected) {}
        h.assertTrue(checkpoints.containsAll(List.of("target_reserved", "target_written", "target_persisted", "target_committed")),
                "the no-drop transaction crosses durable target boundaries");
        h.assertTrue(checkpoints.stream().noneMatch(stage -> stage.startsWith("unpack_")), "empty publication is skipped");
        h.assertTrue(level.getBlockEntity(anchor) instanceof RitualCoreBlockEntity, "durably restored target remains in place across interruption");
        var ledger = reload(level);
        var record = ledger.records().stream().filter(value -> value.data().getLong("Source") == anchor.asLong()).findFirst().orElseThrow();
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.FROZEN, "reload freezes the interrupted completion boundary");
        h.assertValueEqual(record.data().getString("InterruptedStage"), MigrationLedger.Stage.RESTORED.name(), "reload retains the proven target stage");
        h.assertTrue(RitualMigration.reconcile(level.getServer(), record), "empty outbox recovery uses block-only persistence");
        h.assertValueEqual(record.stage(), MigrationLedger.Stage.COMPLETED, "recovery commits without an empty publish stage");
        h.assertTrue(record.data().getBoolean("Compact"), "recovered completion persists a compact receipt");
        h.assertFalse(RitualMigration.reconcile(level.getServer(), record), "completed fresh identity cannot be replayed");
        h.assertTrue(level.getBlockEntity(anchor) instanceof RitualCoreBlockEntity, "repeated recovery keeps the single target core");
        h.succeed();
    }

    private static MigrationLedger reload(ServerLevel level) {
        try {
            var path = level.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(MigrationLedger.FILE_ID + ".dat");
            var saved = NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap());
            var ledger = MigrationLedger.load(saved.getCompound("data"), level.registryAccess());
            level.getServer().overworld().getDataStorage().set(MigrationLedger.FILE_ID, ledger);
            return ledger;
        } catch (java.io.IOException failure) { throw new IllegalStateException(failure); }
    }

    private static final class Crash extends Error {}

    /** FakePlayer's network handler ignores teleports; record the call and emulate its position update. */
    private static final class RecordingPlayer extends FakePlayer {
        int teleports;
        String lastMessage = "";

        RecordingPlayer(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "ritual-safety"));
            getAbilities().mayBuild = true;
        }

        @Override public void displayClientMessage(net.minecraft.network.chat.Component message, boolean actionBar) {
            lastMessage = message.toString();
        }

        @Override public void teleportTo(ServerLevel level, double x, double y, double z, float yaw, float pitch) {
            teleports++;
            super.teleportTo(level, x, y, z, yaw, pitch);
            setPos(x, y, z); setYRot(yaw); setXRot(pitch);
        }
    }
}
