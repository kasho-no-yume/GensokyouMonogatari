package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.ritual.SpiritPowerAccess;
import com.bitsson.gensokyou.ritual.doll.DollWorkshopState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** C2S: bounded revision-checked workshop edit or dispatch request. */
public record DollWorkshopSubmitPayload(BlockPos pos, int revision, String program,
                                        boolean dispatch) implements CustomPacketPayload {
    public static final Type<DollWorkshopSubmitPayload> TYPE =
            new Type<>(Gensokyou.id("doll_workshop_submit"));
    public static final StreamCodec<FriendlyByteBuf, DollWorkshopSubmitPayload> STREAM_CODEC =
            StreamCodec.ofMember(DollWorkshopSubmitPayload::write, DollWorkshopSubmitPayload::read);

    public DollWorkshopSubmitPayload {
        pos = Objects.requireNonNull(pos, "pos").immutable();
        program = Objects.requireNonNull(program, "program");
        DollWorkshopStatePayload.requireProgramSize(program);
    }

    private void write(FriendlyByteBuf buf) {
        BlockPos.STREAM_CODEC.encode(buf, pos);
        buf.writeVarInt(revision);
        buf.writeByteArray(program.getBytes(StandardCharsets.UTF_8));
        buf.writeBoolean(dispatch);
    }

    private static DollWorkshopSubmitPayload read(FriendlyByteBuf buf) {
        BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
        int revision = buf.readVarInt();
        String program = new String(buf.readByteArray(DollWorkshopStatePayload.MAX_PROGRAM_BYTES),
                StandardCharsets.UTF_8);
        boolean dispatch = buf.readBoolean();
        return new DollWorkshopSubmitPayload(pos, revision, program, dispatch);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(DollWorkshopSubmitPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)
                    || !(player.level() instanceof ServerLevel level)
                    || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                    || !level.mayInteract(player, payload.pos())
                    || player.distanceToSqr(payload.pos().getX() + 0.5,
                            payload.pos().getY() + 0.5, payload.pos().getZ() + 0.5) > 64.0
                    || !level.hasChunkAt(payload.pos())) {
                return;
            }
            BlockState state = level.getBlockState(payload.pos());
            if (com.bitsson.gensokyou.ritual.model.ModelRitualLayout.at(state) == null
                    || !(level.getBlockEntity(payload.pos()) instanceof RitualCoreBlockEntity core)
                    || core.getLevel() != level
                    || !core.isPattern(Gensokyou.id("doll_orchestration_circle"))
                    || !(core.behaviorState() instanceof DollWorkshopState workshop)) {
                return;
            }
            SpiritPowerAccess access = core;
            String result = workshop.submit(player, access, payload.revision(),
                    payload.program(), payload.dispatch());
            player.displayClientMessage(net.minecraft.network.chat.Component.literal(result), true);
            try {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                        new DollWorkshopStatePayload(level.dimension().location(), payload.pos(),
                                workshop.revision(), workshop.draft()));
            } catch (IllegalArgumentException tooLarge) {
                // Keep the submitted result; do not send an oversized refresh snapshot.
            }
        });
    }
}
