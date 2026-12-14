package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One ordered, dimension-local batch per observer. Only the first sample carries appearance and home. */
public record DollFlightPayload(ResourceLocation dimension, long sequence, long serverTick, List<Sample> samples) implements CustomPacketPayload {
    public static final int MAX_BATCH = 256;
    public static final Type<DollFlightPayload> TYPE = new Type<>(Gensokyou.id("doll_flights"));
    public static final StreamCodec<FriendlyByteBuf, DollFlightPayload> STREAM_CODEC =
            StreamCodec.ofMember(DollFlightPayload::write, DollFlightPayload::read);
    public record Identity(UUID workshop, UUID doll, long epoch, long seed, Vec3 home) { }
    public enum View { REMOVE, BODY, THREAD, LANDING }
    public record Sample(UUID projection, Identity identity, Vec3 position, int elapsed, float yaw, boolean hovering, View view) {
        public static Sample remove(UUID projection) { return new Sample(projection, null, null, 0, 0, false, View.REMOVE); }
    }
    public DollFlightPayload { samples = List.copyOf(samples); }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public int encodedBytes() {
        int dim = dimension.toString().length();
        int bytes = net.minecraft.network.VarInt.getByteSize(dim) + dim + net.minecraft.network.VarLong.getByteSize(sequence)
                + net.minecraft.network.VarLong.getByteSize(serverTick) + net.minecraft.network.VarInt.getByteSize(samples.size());
        for (var s : samples) {
            bytes += 17;
            if (s.view != View.REMOVE) bytes += 28 + net.minecraft.network.VarInt.getByteSize(s.elapsed);
            if (s.identity != null) bytes += 64 + net.minecraft.network.VarLong.getByteSize(s.identity.epoch);
        }
        return bytes;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(dimension).writeVarLong(sequence).writeVarLong(serverTick).writeVarInt(samples.size());
        for (Sample s : samples) {
            buf.writeUUID(s.projection);
            int flags = s.view.ordinal() | (s.identity != null ? 4 : 0) | (s.hovering ? 8 : 0);
            buf.writeByte(flags);
            if (s.view == View.REMOVE) continue;
            if (s.identity != null) {
                var id = s.identity;
                buf.writeUUID(id.workshop).writeUUID(id.doll).writeVarLong(id.epoch);
                buf.writeLong(id.seed); buf.writeVec3(id.home);
            }
            buf.writeVec3(s.position); buf.writeVarInt(s.elapsed); buf.writeFloat(s.yaw);
        }
    }

    private static DollFlightPayload read(FriendlyByteBuf buf) {
        var dimension = buf.readResourceLocation();
        long sequence = buf.readVarLong();
        long serverTick = buf.readVarLong();
        int count = buf.readVarInt();
        if (count < 1 || count > MAX_BATCH) throw new IllegalArgumentException("flight_count");
        var samples = new ArrayList<Sample>(count);
        for (int i = 0; i < count; i++) {
            var projection = buf.readUUID();
            int flags = buf.readUnsignedByte();
            var view = View.values()[flags & 3];
            if (view == View.REMOVE) { samples.add(Sample.remove(projection)); continue; }
            Identity identity = (flags & 4) == 0 ? null : new Identity(buf.readUUID(), buf.readUUID(),
                    buf.readVarLong(), buf.readLong(), buf.readVec3());
            samples.add(new Sample(projection, identity, buf.readVec3(), buf.readVarInt(), buf.readFloat(), (flags & 8) != 0, view));
        }
        return new DollFlightPayload(dimension, sequence, serverTick, samples);
    }
}
