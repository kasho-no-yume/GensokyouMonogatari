package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/** S2C envelopes: only OPEN enters a screen; updates, receipts and details update that instance. */
public record DollWorkshopStatePayload(ResourceLocation dimension, BlockPos pos, UUID workshop, UUID session,
                                        long sequence, String kind, UUID request, String code, String json,
                                        ItemStack doll) implements CustomPacketPayload {
    public static final int MAX_PACKET_BYTES = 65536;
    public static final int MAX_JSON_BYTES = 49152;
    public static final int MAX_PROGRAM_BYTES = DollTaskGraph.MAX_DOCUMENT_BYTES;
    public static final Type<DollWorkshopStatePayload> TYPE = new Type<>(Gensokyou.id("doll_workshop_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DollWorkshopStatePayload> STREAM_CODEC =
            StreamCodec.ofMember(DollWorkshopStatePayload::write, DollWorkshopStatePayload::read);

    public DollWorkshopStatePayload {
        pos = pos.immutable(); doll = doll.copy();
        if (!List.of("open", "update", "ack", "draft", "task", "record", "doll", "invalid").contains(kind)
                || DollTaskGraph.bytes(json) > MAX_JSON_BYTES || dimension.toString().length() > 128
                || code.length() > 160) throw new IllegalArgumentException("packet_size");
    }
    @Override public ItemStack doll() { return doll.copy(); }
    static void requireProgramSize(String source) {
        if (DollTaskGraph.bytes(source) > MAX_PROGRAM_BYTES) throw new IllegalArgumentException("graph_size");
    }
    private void write(RegistryFriendlyByteBuf buf) {
        int start = buf.writerIndex();
        ResourceLocation.STREAM_CODEC.encode(buf, dimension); buf.writeBlockPos(pos);
        buf.writeUUID(workshop); buf.writeUUID(session); buf.writeVarLong(sequence); buf.writeUtf(kind, 16);
        buf.writeUUID(request); buf.writeUtf(code, 160); buf.writeByteArray(json.getBytes(StandardCharsets.UTF_8));
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, doll);
        if (buf.writerIndex() - start > MAX_PACKET_BYTES) throw new IllegalArgumentException("detail_size");
    }
    private static DollWorkshopStatePayload read(RegistryFriendlyByteBuf buf) {
        if (buf.readableBytes() > MAX_PACKET_BYTES) throw new IllegalArgumentException("packet_size");
        return new DollWorkshopStatePayload(ResourceLocation.STREAM_CODEC.decode(buf), buf.readBlockPos(),
                buf.readUUID(), buf.readUUID(), buf.readVarLong(), buf.readUtf(16), buf.readUUID(), buf.readUtf(160),
                new String(buf.readByteArray(MAX_JSON_BYTES), StandardCharsets.UTF_8), ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
