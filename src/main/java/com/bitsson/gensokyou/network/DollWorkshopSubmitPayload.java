package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.bitsson.gensokyou.ritual.doll.DollTerminalSessions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** C2S versioned commands, heartbeat/close and on-demand detail requests. */
public record DollWorkshopSubmitPayload(UUID session, UUID workshop, UUID request, String operation,
                                         UUID task, long expected, String data, int definitionVersion) implements CustomPacketPayload {
    public DollWorkshopSubmitPayload(UUID session, UUID workshop, UUID request, String operation,
                                     UUID task, long expected, String data) {
        this(session, workshop, request, operation, task, expected, data, 0);
    }
    public static final UUID NONE = new UUID(0, 0);
    public static final Type<DollWorkshopSubmitPayload> TYPE = new Type<>(Gensokyou.id("doll_workshop_submit"));
    public static final StreamCodec<FriendlyByteBuf, DollWorkshopSubmitPayload> STREAM_CODEC =
            StreamCodec.ofMember(DollWorkshopSubmitPayload::write, DollWorkshopSubmitPayload::read);
    public DollWorkshopSubmitPayload {
        DollWorkshopStatePayload.requireProgramSize(data);
        if (operation.length() > 24) throw new IllegalArgumentException("operation");
    }
    private void write(FriendlyByteBuf buf) {
        buf.writeUUID(session); buf.writeUUID(workshop); buf.writeUUID(request); buf.writeUtf(operation, 24);
        buf.writeUUID(task); buf.writeVarLong(expected); buf.writeByteArray(data.getBytes(StandardCharsets.UTF_8));
        if (definitionVersion != 0) buf.writeVarInt(definitionVersion);
    }
    private static DollWorkshopSubmitPayload read(FriendlyByteBuf buf) {
        if (buf.readableBytes() > DollTaskGraph.MAX_DOCUMENT_BYTES + 1024) throw new IllegalArgumentException("packet_size");
        return new DollWorkshopSubmitPayload(buf.readUUID(), buf.readUUID(), buf.readUUID(), buf.readUtf(24),
                buf.readUUID(), buf.readVarLong(), new String(buf.readByteArray(DollWorkshopStatePayload.MAX_PROGRAM_BYTES), StandardCharsets.UTF_8),
                buf.isReadable() ? buf.readVarInt() : 0);
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static void handle(DollWorkshopSubmitPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) DollTerminalSessions.command(player, payload);
        });
    }
}
