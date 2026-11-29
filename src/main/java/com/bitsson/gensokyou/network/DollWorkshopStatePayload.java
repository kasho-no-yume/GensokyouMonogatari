package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** S2C: authoritative draft snapshot used to open the doll workshop editor. */
public record DollWorkshopStatePayload(ResourceLocation dimension, BlockPos pos,
                                       int revision, String draft) implements CustomPacketPayload {
    public static final int MAX_PACKET_BYTES = 8192;
    /** Reserve ample framing room for dimension, position, revision and byte-array length. */
    public static final int MAX_PROGRAM_BYTES = MAX_PACKET_BYTES - 64;
    public static final Type<DollWorkshopStatePayload> TYPE =
            new Type<>(Gensokyou.id("doll_workshop_state"));
    public static final StreamCodec<FriendlyByteBuf, DollWorkshopStatePayload> STREAM_CODEC =
            StreamCodec.ofMember(DollWorkshopStatePayload::write, DollWorkshopStatePayload::read);

    public DollWorkshopStatePayload {
        Objects.requireNonNull(dimension, "dimension");
        pos = Objects.requireNonNull(pos, "pos").immutable();
        draft = Objects.requireNonNull(draft, "draft");
        requireProgramSize(draft, dimension, revision);
    }

    static void requireProgramSize(String program) {
        if (program.getBytes(StandardCharsets.UTF_8).length > MAX_PROGRAM_BYTES) {
            throw new IllegalArgumentException("Doll workshop program exceeds 8192 UTF-8 bytes");
        }
    }

    private static void requireProgramSize(String program, ResourceLocation dimension, int revision) {
        byte[] dimensionBytes = dimension.toString().getBytes(StandardCharsets.UTF_8);
        byte[] programBytes = program.getBytes(StandardCharsets.UTF_8);
        int encodedLength = varIntBytes(dimensionBytes.length) + dimensionBytes.length
                + 8 + varIntBytes(revision) + varIntBytes(programBytes.length) + programBytes.length;
        if (encodedLength > MAX_PACKET_BYTES) {
            throw new IllegalArgumentException("Doll workshop state packet exceeds 8192 bytes");
        }
    }

    private static int varIntBytes(int value) {
        int bytes = 1;
        while ((value & 0xFFFFFF80) != 0) {
            bytes++;
            value >>>= 7;
        }
        return bytes;
    }

    private void write(FriendlyByteBuf buf) {
        ResourceLocation.STREAM_CODEC.encode(buf, dimension);
        BlockPos.STREAM_CODEC.encode(buf, pos);
        buf.writeVarInt(revision);
        buf.writeByteArray(draft.getBytes(StandardCharsets.UTF_8));
    }

    private static DollWorkshopStatePayload read(FriendlyByteBuf buf) {
        ResourceLocation dimension = ResourceLocation.STREAM_CODEC.decode(buf);
        BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
        int revision = buf.readVarInt();
        String draft = new String(buf.readByteArray(MAX_PROGRAM_BYTES), StandardCharsets.UTF_8);
        return new DollWorkshopStatePayload(dimension, pos, revision, draft);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
