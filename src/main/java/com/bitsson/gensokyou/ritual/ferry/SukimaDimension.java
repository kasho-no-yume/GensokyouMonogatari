package com.bitsson.gensokyou.ritual.ferry;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.balance.BalanceNumbers;
import com.bitsson.gensokyou.block.entity.SukimaBlockEntity;
import com.bitsson.gensokyou.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.WeakHashMap;

@EventBusSubscriber(modid = Gensokyou.MODID)
public final class SukimaDimension {
    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION, Gensokyou.id("sukima"));
    public static final BlockPos EXIT = new BlockPos(0, 64, 0);
    private static final Map<ServerPlayer, GlobalPos> INBOUND = new WeakHashMap<>();

    private SukimaDimension() {}

    public static boolean protectedArea(ServerLevel level, BlockPos pos) {
        return level.dimension().equals(KEY) && Math.abs(pos.getX()) <= 3 && Math.abs(pos.getZ()) <= 3
                && pos.getY() >= EXIT.getY() - 1 && pos.getY() < EXIT.getY() + 4;
    }

    @SubscribeEvent public static void started(ServerStartedEvent event) {
        ServerLevel level = event.getServer().getLevel(KEY);
        if (level != null) ensureExit(level);
    }

    // A derived level inherits the overworld weather flags. Only clear this world's local intensity.
    @SubscribeEvent public static void weather(LevelTickEvent.Post event) {
        Level level = event.getLevel();
        if (level.dimension().equals(KEY)) {
            level.setRainLevel(0);
            level.setThunderLevel(0);
        }
    }

    private static boolean ensureExit(ServerLevel level) {
        if (level.getBlockState(EXIT).is(ModBlocks.SUKIMA.get())) return true;
        if (!level.getBlockState(EXIT).canBeReplaced() || !level.setBlockAndUpdate(EXIT, ModBlocks.SUKIMA.get().defaultBlockState())) return false;
        if (!(level.getBlockEntity(EXIT) instanceof SukimaBlockEntity eye)) return false;
        eye.requestOpenSilently(1.5F, BalanceNumbers.SUKIMA_PORTAL_OPEN_TICKS);
        return true;
    }

    @Nullable static FerryLanding.Spot arrival(ServerPlayer player) {
        ServerLevel level = player.serverLevel().getServer().getLevel(KEY);
        if (level == null || !ensureExit(level)) return null;
        var spot = FerryLanding.on(player, level, EXIT.south(3).below(), Direction.NORTH.toYRot());
        return spot != null ? spot : FerryLanding.nearby(player, level, EXIT);
    }

    // Capture the actual departure before the move, commit only after an uncancelled crossing.
    @SubscribeEvent public static void entering(EntityTravelToDimensionEvent event) {
        if (event.getDimension().equals(KEY) && event.getEntity() instanceof ServerPlayer player
                && !player.level().dimension().equals(KEY)) {
            INBOUND.put(player, GlobalPos.of(player.level().dimension(), player.blockPosition().immutable()));
        }
    }

    @SubscribeEvent public static void crossed(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        GlobalPos origin = INBOUND.remove(player);
        if (event.getTo().equals(KEY) && origin != null && event.getFrom().equals(origin.dimension())) {
            FerryData.get(player.serverLevel()).remember(player.getUUID(), origin);
        } else if (event.getFrom().equals(KEY) && !event.getTo().equals(KEY)) {
            FerryData.get(player.serverLevel()).forget(player.getUUID());
        }
    }

    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().dimension().equals(KEY)) {
            FerryData.get(player.serverLevel()).forget(player.getUUID());
        }
    }

    public static void returnHome(ServerPlayer player) {
        var server = player.serverLevel().getServer();
        GlobalPos origin = FerryData.get(player.serverLevel()).origin(player.getUUID());
        ServerLevel home = origin == null ? null : server.getLevel(origin.dimension());
        FerryLanding.Spot spot = home == null ? null : FerryLanding.nearby(player, home, origin.pos());
        if (spot == null) {
            ServerLevel overworld = server.overworld();
            spot = FerryLanding.nearby(player, overworld, overworld.getSharedSpawnPos());
        }
        if (spot == null || !spot.place(player)) {
            player.displayClientMessage(Component.translatable("gui.gensokyou.ferry.unavailable"), true);
            player.setPortalCooldown();
        }
    }
}
