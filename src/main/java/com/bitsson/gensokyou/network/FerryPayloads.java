package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.ritual.RitualBehaviors;
import com.bitsson.gensokyou.ritual.behavior.SukimaFerryBehavior;
import com.bitsson.gensokyou.ritual.ferry.FerryTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

public final class FerryPayloads {
    private FerryPayloads() {}

    public record Row(ResourceLocation dimension, BlockPos pos, int tier, String name, long price) {}

    public record Open(int visit, BlockPos source, long balance, List<Row> rows) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(Gensokyou.id("ferry_open"));
        public static final StreamCodec<FriendlyByteBuf, Open> CODEC = StreamCodec.ofMember(Open::write, Open::read);
        private void write(FriendlyByteBuf buf) {
            buf.writeInt(visit);
            buf.writeBlockPos(source);
            buf.writeVarLong(balance);
            buf.writeCollection(rows, (out, row) -> {
                out.writeResourceLocation(row.dimension());
                out.writeBlockPos(row.pos());
                out.writeByte(row.tier());
                out.writeUtf(row.name(), SukimaFerryBehavior.MAX_NAME);
                out.writeVarLong(row.price());
            });
        }
        private static Open read(FriendlyByteBuf buf) {
            return new Open(buf.readInt(), buf.readBlockPos(), buf.readVarLong(), buf.readList(in -> new Row(in.readResourceLocation(),
                    in.readBlockPos(), in.readByte(), in.readUtf(SukimaFerryBehavior.MAX_NAME), in.readVarLong())));
        }
        @Override public Type<Open> type() { return TYPE; }
    }

    /** Only the balance changes while the list is open. A negative balance ends this visit. */
    public record Balance(int visit, long value) implements CustomPacketPayload {
        public static final Type<Balance> TYPE = new Type<>(Gensokyou.id("ferry_balance"));
        public static final StreamCodec<FriendlyByteBuf, Balance> CODEC = StreamCodec.composite(
                ByteBufCodecs.INT, Balance::visit, ByteBufCodecs.VAR_LONG, Balance::value, Balance::new);
        @Override public Type<Balance> type() { return TYPE; }
    }

    /** 0 selects the free origin; positive indices refer only to this visit's server snapshot. */
    public record Choice(int visit, int index) implements CustomPacketPayload {
        public static final Type<Choice> TYPE = new Type<>(Gensokyou.id("ferry_choice"));
        public static final StreamCodec<FriendlyByteBuf, Choice> CODEC = StreamCodec.composite(
                ByteBufCodecs.INT, Choice::visit, ByteBufCodecs.VAR_INT, Choice::index, Choice::new);
        @Override public Type<Choice> type() { return TYPE; }
        public static void handle(Choice msg, IPayloadContext ctx) {
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer player) FerryTravel.choose(player, msg.visit, msg.index);
            });
        }
    }

    public record Rename(int container, String name) implements CustomPacketPayload {
        public static final Type<Rename> TYPE = new Type<>(Gensokyou.id("ferry_rename"));
        public static final StreamCodec<FriendlyByteBuf, Rename> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Rename::container, ByteBufCodecs.stringUtf8(SukimaFerryBehavior.MAX_NAME),
                Rename::name, Rename::new);
        @Override public Type<Rename> type() { return TYPE; }
        public static void handle(Rename msg, IPayloadContext ctx) {
            ctx.enqueueWork(() -> {
                if (!(ctx.player() instanceof ServerPlayer player) || player.isSpectator() || !player.mayBuild()
                        || !(player.containerMenu instanceof RitualCoreMenu menu) || menu.containerId != msg.container
                        || !menu.stillValid(player) || !player.serverLevel().mayInteract(player, menu.pos())
                        || !(player.level().getBlockEntity(menu.pos()) instanceof RitualCoreBlockEntity core)
                        || !core.isPattern(RitualBehaviors.SUKIMA_FERRY)) return;
                SukimaFerryBehavior.rename(player.serverLevel(), core, msg.name);
                ModNetworking.sendRitualInfoToViewers(player.serverLevel(), menu.pos());
            });
        }
    }
}
