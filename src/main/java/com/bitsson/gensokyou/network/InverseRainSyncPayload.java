package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.worldgen.forest.ForestSiteManifest;
import com.bitsson.gensokyou.worldgen.forest.InverseRainGates;
import com.bitsson.gensokyou.worldgen.forest.InverseRainProgress.Personal;
import com.bitsson.gensokyou.worldgen.forest.InverseRainProgress.Shared;
import com.bitsson.gensokyou.worldgen.forest.InverseRainProgress.Water;
import com.bitsson.gensokyou.worldgen.forest.InverseRainStation;
import com.bitsson.gensokyou.worldgen.forest.InverseRainSweep;
import com.bitsson.gensokyou.worldgen.forest.InverseRainWell.Trial;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import java.util.Optional;

/** A complete v2 view for one viewer. An empty view retires the origin on last unwatch. */
public record InverseRainSyncPayload(BlockPos origin, Optional<View> view) implements CustomPacketPayload {
    public record View(Shared shared, Personal personal, long epoch, long seed, InverseRainGates gates,
                       InverseRainStation station, long sweepEpoch, Trial trial) {
        public View {
            personal.validate(shared);
            Objects.requireNonNull(gates);
            Objects.requireNonNull(station);
            if (sweepEpoch < InverseRainSweep.OFF || shared.gold() && sweepEpoch != InverseRainSweep.OFF)
                throw new IllegalArgumentException("Invalid survey clock");
            if (trial.active() && (!shared.joined() || personal.crossed()))
                throw new IllegalArgumentException("Unexpected rainwell trial");
        }
    }

    public InverseRainSyncPayload {
        origin = origin.immutable();
        Objects.requireNonNull(view);
    }

    public static final Type<InverseRainSyncPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
            "gensokyou", ForestSiteManifest.Version.INVERSE_RAIN.key));
    public static final StreamCodec<FriendlyByteBuf, InverseRainSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override public InverseRainSyncPayload decode(FriendlyByteBuf buf) {
            var origin = buf.readBlockPos();
            if (!buf.readBoolean()) return new InverseRainSyncPayload(origin, Optional.empty());
            var water = new Water(buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readUnsignedByte());
            int site = buf.readUnsignedByte(), player = buf.readUnsignedByte();
            if (site > 63 || player > 31) throw new IllegalArgumentException("Unknown inverse rain flags");
            var shared = new Shared(water, site & 3, (site >> 2) & 3, (site & 16) != 0, (site & 32) != 0);
            var personal = new Personal((player & 1) != 0, (player & 2) != 0, (player & 4) != 0);
            var gates = new InverseRainGates(buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte());
            var station = new InverseRainStation(local(buf), local(buf), local(buf));
            return new InverseRainSyncPayload(origin, Optional.of(new View(shared, personal, buf.readLong(), buf.readLong(), gates,
                    station, buf.readLong(), new Trial(buf.readLong(), player >> 3))));
        }

        private BlockPos local(FriendlyByteBuf buf) {
            return new BlockPos(buf.readByte(), buf.readByte(), buf.readByte());
        }

        private void local(FriendlyByteBuf buf, BlockPos pos) {
            buf.writeByte(pos.getX()).writeByte(pos.getY()).writeByte(pos.getZ());
        }

        @Override public void encode(FriendlyByteBuf buf, InverseRainSyncPayload payload) {
            buf.writeBlockPos(payload.origin);
            buf.writeBoolean(payload.view.isPresent());
            payload.view.ifPresent(view -> {
                var shared = view.shared;
                var water = shared.water();
                buf.writeByte(water.a()).writeByte(water.b()).writeByte(water.c());
                // Two two-bit slot masks and two latches. Site-local coordinates fit in signed bytes.
                buf.writeByte(shared.calibrated() | shared.cleared() << 2 | (shared.gold() ? 16 : 0) | (shared.bloom() ? 32 : 0));
                var p = view.personal;
                buf.writeByte((p.crossed() ? 1 : 0) | (p.recordClaimed() ? 2 : 0) | (p.mainClaimed() ? 4 : 0)
                        | view.trial.passed() << 3);
                var g = view.gates;
                buf.writeByte(g.x()).writeByte(g.y()).writeByte(g.south()).writeByte(g.middle()).writeByte(g.north());
                local(buf, view.station.bridge());
                local(buf, view.station.lens());
                local(buf, view.station.archive());
                buf.writeLong(view.epoch).writeLong(view.seed).writeLong(view.sweepEpoch).writeLong(view.trial.epoch());
            });
        }
    };

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
