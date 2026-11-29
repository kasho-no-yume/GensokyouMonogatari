package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ChinkonMonumentAssembly;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.item.codex.BossResidualData;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.RitualPedestals;
import com.bitsson.gensokyou.ritual.behavior.ChinkonHanshouBehavior;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Opt-in screenshots and real-menu execution for all five tiers in the isolated preview save. */
@EventBusSubscriber(modid = "gensokyou", value = Dist.CLIENT)
public final class ChinkonMonumentPreview {
    private static int age, tier = 1;
    private static long lastFrame;
    private static final java.util.List<Long> frames = new java.util.ArrayList<>();
    private static BlockPos anchor() { return new BlockPos((tier - 1) * 32, 150, 0); }
    @SubscribeEvent public static void frames(RenderLevelStageEvent event) {
        if (!Boolean.getBoolean("gensokyou.chinkonMonumentPreview") || event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        long now = System.nanoTime();
        if (age >= 50 && age < 100 && lastFrame != 0) frames.add(now - lastFrame);
        lastFrame = now;
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("gensokyou.chinkonMonumentPreview") || tier > 5) return;
        var minecraft = Minecraft.getInstance(); var server = minecraft.getSingleplayerServer();
        if (minecraft.level == null || minecraft.player == null || server == null || minecraft.getOverlay() != null) return;
        var uuid = minecraft.player.getUUID();
        if (age++ == 0) {
            int currentTier = tier; BlockPos at = anchor(); frames.clear(); lastFrame = 0;
            minecraft.options.hideGui = false;
            server.execute(() -> {
                try {
                    var player = server.getPlayerList().getPlayer(uuid); if (player == null) throw new IllegalStateException("No preview player");
                    var world = player.serverLevel(); var layout = ModelRitualLayout.chinkon(currentTier);
                    player.closeContainer(); player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                    player.getAbilities().flying = true; player.onUpdateAbilities(); player.setNoGravity(true);
                    world.setDayTime(1000); world.setWeatherParameters(0, 6000, false, false);
                    for (var offset : layout.cells().keySet()) {
                        BlockPos pos = at.offset(offset); world.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                        if (ChinkonMonumentAssembly.isPart(world.getBlockState(pos)) || world.getBlockEntity(pos) instanceof PackedRitualBlockEntity) {
                            world.removeBlockEntity(pos); world.setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
                        }
                    }
                    world.setBlockAndUpdate(at.below(), Blocks.SMOOTH_STONE.defaultBlockState());
                    // Close view of the actual collapsed core underneath its full-size projection.
                    player.teleportTo(world, at.getX() + 1.8, at.getY() + .2, at.getZ() + 2.5, 144, 23);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.chinkonModelCores().get(currentTier - 1).get()));
                    player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                } catch (RuntimeException failure) { Gensokyou.LOGGER.error("MODEL-CLIENT setup failed", failure); }
            });
        } else if (age == 25) {
            capture(minecraft, "t" + tier + "-preview.png");
            BlockPos at = anchor(); int currentTier = tier;
            server.execute(() -> {
                try {
                    var player = server.getPlayerList().getPlayer(uuid); var world = player.serverLevel();
                    player.teleportTo(world, at.getX() + .5, at.getY() + 1, at.getZ() + 3, 180, 10);
                    player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                    var core = (RitualCoreBlockEntity) world.getBlockEntity(at);
                    for (BlockPos pos : RitualPedestals.positions(core.activeMatch())) {
                        ItemStack codex = new ItemStack(ModItems.BOSS_RESIDUAL_CODEX.get());
                        codex.set(ModDataComponents.BOSS_RESIDUAL_DATA.get(), new BossResidualData(Gensokyou.id("yamame"), 1));
                        ((RitualPedestalBlockEntity) world.getBlockEntity(pos)).setHeld(codex);
                    }
                    core.receive(ChinkonHanshouBehavior.spiritCost(1));
                    double height = ModelRitualLayout.chinkon(currentTier).bounds().getYsize();
                    player.teleportTo(world, at.getX() + height * .65, at.getY() + height * .45,
                            at.getZ() + height * 1.4, 155, 0);
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                } catch (RuntimeException failure) { Gensokyou.LOGGER.error("MODEL-CLIENT unfold failed", failure); }
            });
        } else if (age == 50) {
            minecraft.options.hideGui = true;
        } else if (age > 50 && age < 100) {
            // Keep the evidence camera stable when the OS resizes or focuses the preview window.
            minecraft.player.setYRot(155); minecraft.player.setXRot(0);
        } else if (age == 100) {
            capture(minecraft, "t" + tier + "-monument.png");
            if (!frames.isEmpty()) {
                var sorted = frames.stream().sorted().toList();
                Gensokyou.LOGGER.info("[MODEL-CLIENT] T{} frame sample: n={} medianMs={} p95Ms={}", tier, sorted.size(), sorted.get(sorted.size() / 2) / 1e6, sorted.get((int) ((sorted.size() - 1) * .95)) / 1e6);
            }
            BlockPos at = anchor();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                player.teleportTo(player.serverLevel(), at.getX() + .5, at.getY() + 1, at.getZ() + 4, 180, 10);
                player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(at), Direction.SOUTH, at, false));
            });
            minecraft.options.hideGui = false;
        } else if (age == 125) {
            if (!(minecraft.screen instanceof com.bitsson.gensokyou.client.screen.RitualCoreScreen)) {
                Gensokyou.LOGGER.error("MODEL-CLIENT T{} did not open the original GUI", tier); minecraft.stop(); return;
            }
            capture(minecraft, "t" + tier + "-gui.png");
            BlockPos at = anchor(); int currentTier = tier;
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                boolean success = player.containerMenu.clickMenuButton(player, com.bitsson.gensokyou.menu.RitualCoreMenu.BUTTON_ACTION_BASE);
                var core = (RitualCoreBlockEntity) player.serverLevel().getBlockEntity(at);
                long books = core.pedestalPositions().stream().filter(pos -> !((RitualPedestalBlockEntity) player.serverLevel().getBlockEntity(pos)).getHeld().isEmpty()).count();
                if (!success || core.getStored() != 0 || books != 3) Gensokyou.LOGGER.error("MODEL-CLIENT T{} actual GUI rite failed: success={}, cache={}, books={}", currentTier, success, core.getStored(), books);
                else Gensokyou.LOGGER.info("[MODEL-CLIENT] T{} original GUI execution PASS: cache=0 books=3", currentTier);
            });
        } else if (age == 145) {
            capture(minecraft, "t" + tier + "-executed-gui.png");
            BlockPos at = anchor(); int currentTier = tier;
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid); var world = player.serverLevel();
                player.containerMenu.clickMenuButton(player, com.bitsson.gensokyou.ritual.migration.RitualMigration.BUTTON_MIGRATE);
                if (!world.getBlockState(at).isAir()) Gensokyou.LOGGER.error("MODEL-CLIENT T{} GUI migration failed", currentTier);
                else Gensokyou.LOGGER.info("[MODEL-CLIENT] T{} original GUI migration PASS", currentTier);
            });
        } else if (age == 150) {
            BlockPos at = anchor(); int currentTier = tier;
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid); var world = player.serverLevel();
                var record = com.bitsson.gensokyou.ritual.migration.MigrationLedger.get(world).records().stream()
                        .filter(r -> r.stage() == com.bitsson.gensokyou.ritual.migration.MigrationLedger.Stage.SEALED
                                && r.data().getLong("Source") == at.asLong()).reduce((a, b) -> b).orElseThrow();
                player.setItemInHand(InteractionHand.MAIN_HAND, com.bitsson.gensokyou.ritual.migration.RitualMigration.voucher(record.token()));
                player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atBottomCenterOf(at), Direction.UP, at.below(), false));
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.gameMode.useItemOn(player, world, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                if (record.stage() != com.bitsson.gensokyou.ritual.migration.MigrationLedger.Stage.COMPLETED)
                    Gensokyou.LOGGER.error("MODEL-CLIENT T{} migrated package replay failed", currentTier);
                else Gensokyou.LOGGER.info("[MODEL-CLIENT] T{} migrated package replay PASS", currentTier);
            });
        } else if (age == 165) {
            capture(minecraft, "t" + tier + "-restored.png");
            if (tier++ == 5) { Gensokyou.LOGGER.info("[MODEL-CLIENT] Five-tier visual and original-GUI run complete"); minecraft.stop(); }
            else age = 0;
        }
    }
    private static void capture(Minecraft minecraft, String name) {
        Screenshot.grab(minecraft.gameDirectory, "model-ritual-" + name, minecraft.getMainRenderTarget(), result -> {});
    }
}
