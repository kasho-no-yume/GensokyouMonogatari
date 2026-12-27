package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;

@EventBusSubscriber(modid = Gensokyou.MODID)
public final class FoldPackets {
    private FoldPackets() {}

    // Preserve save order (and therefore ids) without sending the expanded edge map or the world seed.
    record Layout(int size, boolean staggered, long geography, List<BambooPlan.Swap> swaps) implements CustomPacketPayload {
        static final Type<Layout> TYPE = new Type<>(Gensokyou.id("bamboo_layout"));
        static final StreamCodec<FriendlyByteBuf, Layout> CODEC = StreamCodec.of((buf, packet) -> {
            buf.writeByte(packet.size).writeBoolean(packet.staggered).writeLong(packet.geography);
            buf.writeCollection(packet.swaps, (b, s) -> {
                b.writeBoolean(s.axis() == BambooPlan.Axis.X);
                b.writeInt(s.a().x()).writeInt(s.a().z()).writeInt(s.b().x()).writeInt(s.b().z()).writeByte(s.length());
            });
        }, b -> new Layout(b.readUnsignedByte(), b.readBoolean(), b.readLong(), b.readList(buf ->
                new BambooPlan.Swap(buf.readBoolean() ? BambooPlan.Axis.X : BambooPlan.Axis.Z,
                        new Cell(buf.readInt(), buf.readInt()), new Cell(buf.readInt(), buf.readInt()), buf.readUnsignedByte()))));
        @Override public Type<Layout> type() { return TYPE; }
    }

    record Window(int id, List<Integer> players) {
        static final StreamCodec<FriendlyByteBuf, Window> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Window::id,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(1024)), Window::players, Window::new);
    }

    record View(int tick, List<Window> windows) implements CustomPacketPayload {
        static final Type<View> TYPE = new Type<>(Gensokyou.id("bamboo_view"));
        static final StreamCodec<FriendlyByteBuf, View> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, View::tick,
                Window.CODEC.apply(ByteBufCodecs.list(1024)), View::windows, View::new);
        @Override public Type<View> type() { return TYPE; }
    }

    record Ready(int tick, List<Integer> ids) implements CustomPacketPayload {
        static final Type<Ready> TYPE = new Type<>(Gensokyou.id("bamboo_ready"));
        static final StreamCodec<FriendlyByteBuf, Ready> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Ready::tick,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(1024)), Ready::ids, Ready::new);
        @Override public Type<Ready> type() { return TYPE; }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(Layout.TYPE, Layout.CODEC, (p, ctx) -> ctx.enqueueWork(() -> FoldClient.layout(ctx.player().level(), p)));
        registrar.playToClient(View.TYPE, View.CODEC, (p, ctx) -> ctx.enqueueWork(() -> FoldClient.view(p)));
        registrar.playBidirectional(Ready.TYPE, Ready.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) FoldWatch.confirm(player, p);
            else FoldClient.confirm(p);
        }));
    }
}
