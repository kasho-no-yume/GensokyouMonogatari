package com.bitsson.gensokyou.ritual.command;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.ritual.RitualBehaviors;
import com.bitsson.gensokyou.ritual.SpiritPowerAccess;
import com.bitsson.gensokyou.ritual.doll.DollWorkshopState;
import com.mojang.brigadier.arguments.LongArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Player-facing, explicit recovery path for uncertain doll-workshop actions. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class DollRecoveryCommands {

    private DollRecoveryCommands() {
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("gs_doll_recover")
                .then(Commands.argument("core", BlockPosArgument.blockPos())
                        .then(Commands.argument("taskId", LongArgumentType.longArg(1L))
                                .then(Commands.literal("retry")
                                        .executes(context -> recover(context.getSource(),
                                                BlockPosArgument.getBlockPos(context, "core"),
                                                LongArgumentType.getLong(context, "taskId"), true))
                                )
                                .then(Commands.literal("skip")
                                        .executes(context -> recover(context.getSource(),
                                                BlockPosArgument.getBlockPos(context, "core"),
                                                LongArgumentType.getLong(context, "taskId"), false))))));
    }

    private static int recover(CommandSourceStack source, BlockPos corePos, long taskId,
                               boolean retryCurrentAction) {
        final ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Exception exception) {
            source.sendFailure(Component.literal("此命令只能由玩家在核心附近执行。"));
            return 0;
        }
        if (!(player.level() instanceof ServerLevel level)
                || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                || !level.mayInteract(player, corePos)
                || player.distanceToSqr(corePos.getX() + 0.5, corePos.getY() + 0.5,
                        corePos.getZ() + 0.5) > 64.0
                || !level.hasChunkAt(corePos)
                || com.bitsson.gensokyou.ritual.model.ModelRitualLayout.at(level.getBlockState(corePos)) == null
                || !(level.getBlockEntity(corePos) instanceof RitualCoreBlockEntity core)
                || core.getLevel() != level
                || !core.isPattern(RitualBehaviors.DOLL_ORCHESTRATION)
                || !(core.behaviorState() instanceof DollWorkshopState workshop)) {
            source.sendFailure(Component.literal("无法访问该位置的人形操演阵核心。"));
            return 0;
        }

        DollWorkshopState.TaskView task = workshop.tasks().stream()
                .filter(candidate -> candidate.id() == taskId)
                .findFirst().orElse(null);
        if (task == null) {
            source.sendFailure(Component.literal("找不到该核心上的任务 #" + taskId + "。"));
            return 0;
        }
        if (!source.hasPermission(2)
                && (task.dispatcher() == null || !task.dispatcher().equals(player.getUUID()))) {
            source.sendFailure(Component.literal("普通玩家只能恢复自己派发的任务。"));
            return 0;
        }
        if (task.status() != DollWorkshopState.TaskStatus.PAUSED_RECOVERY) {
            source.sendFailure(Component.literal("该任务当前没有待确认的动作，未作更改。"));
            return 0;
        }

        String result = workshop.resolveRecovery(player, (SpiritPowerAccess) core,
                taskId, retryCurrentAction);
        String action = retryCurrentAction ? "retry 重试" : "skip 跳过";
        source.sendSuccess(() -> Component.literal(action + "仅处理任务 #" + taskId
                + " 当前未确认的动作，不改变其他任务。结果：" + result), false);
        return 1;
    }
}
