package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.network.ModNetworking;
import com.bitsson.gensokyou.worldgen.GensokyoLayoutDensity;
import com.bitsson.gensokyou.worldgen.bamboo.BambooGrove;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import qouteall.imm_ptl.core.chunk_loading.ImmPtlChunkTracking;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Short-lived, per-observer proof of a drawable destination. Does not hold chunk tickets. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class FoldGate {
    static final int LIFETIME = 20;
    private static final int PERIOD = 5;
    private static final Map<ServerPlayer, Map<UUID, Window>> WINDOWS = new HashMap<>();

    private FoldGate() {}

    record Geography(boolean folded, long layoutSeed) implements CustomPacketPayload {
        static final Type<Geography> TYPE = new Type<>(Gensokyou.id("fold_geography"));
        static final StreamCodec<FriendlyByteBuf, Geography> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Geography::folded, ByteBufCodecs.VAR_LONG, Geography::layoutSeed, Geography::new);
        public Type<Geography> type() { return TYPE; }
    }

    record View(UUID face, int tick, List<Integer> players) implements CustomPacketPayload {
        static final Type<View> TYPE = new Type<>(Gensokyou.id("fold_view"));
        static final StreamCodec<FriendlyByteBuf, View> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, View::face, ByteBufCodecs.VAR_INT, View::tick,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(256)), View::players, View::new);
        public Type<View> type() { return TYPE; }
    }

    record Ready(UUID face, int tick) implements CustomPacketPayload {
        static final Type<Ready> TYPE = new Type<>(Gensokyou.id("fold_ready"));
        static final StreamCodec<FriendlyByteBuf, Ready> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Ready::face, ByteBufCodecs.VAR_INT, Ready::tick, Ready::new);
        public Type<Ready> type() { return TYPE; }
    }

    private static final class Window {
        final List<Integer> players;
        final int since;
        int confirmed = -1;

        Window(List<Integer> players, int since) {
            this.players = players;
            this.since = since;
        }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(Geography.TYPE, Geography.CODEC, (geo, context) ->
                context.enqueueWork(() -> BambooFog.setLayout(geo.folded(), geo.layoutSeed())));
        registrar.playToClient(View.TYPE, View.CODEC, (view, context) ->
                context.enqueueWork(() -> FoldClientGate.receive(view, context.player().tickCount)));
        registrar.playBidirectional(Ready.TYPE, Ready.CODEC, (ready, context) -> context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                Window window = WINDOWS.getOrDefault(player, Map.of()).get(ready.face());
                int now = player.server.getTickCount();
                if (window == null || ready.tick() < window.since || ready.tick() <= window.confirmed
                        || ready.tick() > now || now - ready.tick() > LIFETIME || ready.tick() % PERIOD != 0) return;
                window.confirmed = ready.tick();
                ModNetworking.sendToPlayer(player, ready);
            } else {
                FoldClientGate.confirm(ready);
            }
        }));
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        int now = event.getServer().getTickCount();
        if (now % PERIOD != 0) return;
        var observers = event.getServer().getPlayerList().getPlayers();
        WINDOWS.keySet().retainAll(observers);
        for (ServerPlayer observer : observers) {
            Map<UUID, Window> previous = WINDOWS.getOrDefault(observer, Map.of());
            Map<UUID, Window> next = new HashMap<>();
            for (Portal portal : GlobalPortalStorage.getGlobalPortals(observer.level())) {
                if (!FoldFace.matches(portal)) continue;
                FoldFace face = new FoldFace(portal);
                if (!face.nearby(observer.position()) || !watched(observer, face)) continue;
                List<Integer> players = roster(observer, face.columns(false));
                UUID id = portal.getUUID();
                Window window = previous.get(id);
                if (window == null || !window.players.equals(players)) window = new Window(players, now);
                next.put(id, window);
                ModNetworking.sendToPlayer(observer, new View(id, now, players));
            }
            if (next.isEmpty()) WINDOWS.remove(observer);
            else WINDOWS.put(observer, next);
        }
    }

    private static List<Integer> roster(ServerPlayer observer, List<ChunkPos> destinations) {
        return observer.serverLevel().players().stream()
                .filter(p -> p != observer && !p.isRemoved() && destinations.contains(p.chunkPosition()))
                .map(ServerPlayer::getId).sorted().toList();
    }

    private static boolean watched(ServerPlayer player, ChunkPos pos) {
        return player.serverLevel().getChunkSource().getChunkNow(pos.x, pos.z) != null
                && ImmPtlChunkTracking.isPlayerWatchingChunk(player, player.level().dimension(), pos.x, pos.z);
    }

    private static boolean watched(ServerPlayer observer, FoldFace face) {
        return face.columns(false).stream().allMatch(c -> watched(observer, c))
                && face.columns(true).stream().allMatch(c -> watched(observer, c));
    }

    public static boolean ready(ServerPlayer player, FoldFace face) {
        if (face == null) return false;
        Window window = WINDOWS.getOrDefault(player, Map.of()).get(face.portal().getUUID());
        return window != null && window.confirmed >= window.since && player.server.getTickCount() - window.confirmed <= LIFETIME
                && watched(player, face) && window.players.equals(roster(player, face.columns(false)));
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { WINDOWS.remove(event.getEntity()); }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) { sync(event); }
    @SubscribeEvent public static void change(PlayerEvent.PlayerChangedDimensionEvent event) { sync(event); }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) { sync(event); }

    private static void sync(PlayerEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        WINDOWS.remove(player);
        var level = player.serverLevel();
        boolean folded = BambooGrove.plan(level) != null;
        long seed = folded ? GensokyoLayoutDensity.layoutOf(level.getChunkSource().randomState().sampler().continentalness()).layoutSeed() : 0;
        ModNetworking.sendToPlayer(player, new Geography(folded, seed));
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        WINDOWS.clear();
    }
}
