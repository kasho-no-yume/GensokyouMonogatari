package com.bitsson.gensokyou.ritual.behavior;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.ritual.SpiritPowerAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

@EventBusSubscriber(modid = Gensokyou.MODID)
public final class WujinzangTickets {
    public static final TicketController CONTROLLER = new TicketController(Gensokyou.id("wujinzang"), (level, helper) -> {
        helper.getBlockTickets().forEach((owner, tickets) -> {
            if (!(level.getBlockEntity(owner) instanceof com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity core)
                    || !(core.existingBehaviorState(com.bitsson.gensokyou.ritual.RitualBehaviors.WUJINZANG)
                    instanceof com.bitsson.gensokyou.ritual.WujinzangState state) || state.rawVault() == null) {
                helper.removeAllTickets(owner);
                return;
            }
            Set<Long> expected = VaultPositions.chunks(state.rawVault().getLongArray("Seg"), owner.asLong());
            for (long chunk : tickets.ticking()) if (!expected.contains(chunk)) helper.removeTicket(owner, chunk, true);
            for (long chunk : tickets.nonTicking()) helper.removeTicket(owner, chunk, false);
        });
    });
    private static final Map<SpiritPowerAccess, Set<Long>> HELD = new IdentityHashMap<>();

    private WujinzangTickets() {}

    @SubscribeEvent
    public static void register(RegisterTicketControllersEvent event) {
        event.register(CONTROLLER);
    }

    public static void update(SpiritPowerAccess core, ServerLevel level, Set<Long> next) {
        Set<Long> old = HELD.getOrDefault(core, Set.of());
        for (long chunk : next) {
            // Reassert on first load: tickets can have been restored from disk.
            if (!old.contains(chunk)) force(core, level, chunk, true);
        }
        for (long chunk : old) if (!next.contains(chunk)) force(core, level, chunk, false);
        if (next.isEmpty()) HELD.remove(core);
        else HELD.put(core, Set.copyOf(next));
    }

    private static void force(SpiritPowerAccess core, ServerLevel level, long chunk, boolean add) {
        CONTROLLER.forceChunk(level, core.getBlockPos(), ChunkPos.getX(chunk), ChunkPos.getZ(chunk), add, true);
    }

    public static void release(SpiritPowerAccess core, ServerLevel level, long[] savedPositions) {
        Set<Long> old = HELD.remove(core);
        // Historical runtime state may be absent after reload; only this controller/owner is touched.
        for (long chunk : old == null ? VaultPositions.chunks(savedPositions, core.getBlockPos().asLong()) : old) {
            force(core, level, chunk, false);
        }
    }
}
