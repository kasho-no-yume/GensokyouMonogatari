package com.bitsson.gensokyou.ritual.behavior;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/** Cancellable entry points run before the world discards the source BE. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class WujinzangRemovalGuard {
    private WujinzangRemovalGuard() {}

    @SubscribeEvent
    public static void breaking(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level
                && level.getBlockEntity(event.getPos()) instanceof RitualCoreBlockEntity core
                && !WujinzangStorage.preserveLegacy(core, level)) {
            event.setCanceled(true);
            event.getPlayer().displayClientMessage(Component.translatable("msg.gensokyou.wujinzang_preservation_failed"), true);
        }
    }

    @SubscribeEvent
    public static void exploding(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level) event.getAffectedBlocks().removeIf(position ->
                level.getBlockEntity(position) instanceof RitualCoreBlockEntity core
                        && !WujinzangStorage.preserveLegacy(core, level));
    }
}
