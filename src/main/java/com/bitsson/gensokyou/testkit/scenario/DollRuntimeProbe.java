package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.item.DollInventory;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.doll.*;
import com.bitsson.gensokyou.testkit.DollVariableRoute;
import com.bitsson.gensokyou.network.DollWorkshopSubmitPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static com.bitsson.gensokyou.testkit.scenario.DollTerminalGameTests.*;

/** Dev-only dedicated server. The save and resume checks run in separate JVMs against the same world. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class DollRuntimeProbe {
    private static final String PHASE = System.getProperty("gensokyou.dollProbe", "");
    private static final BlockPos HOME = new BlockPos(8199, 220, 8199);
    private static final ChunkPos TARGET = new ChunkPos(HOME.east(256));
    private static ServerLevel level;
    private static UUID workshop;
    private static CompoundTag before;
    private static int ticks, reloaded;
    private static boolean restoredTicket;
    private static Path checkpoint;

    private DollRuntimeProbe() {}

    @SubscribeEvent public static void onServerStarted(ServerStartedEvent event) throws Exception {
        if (PHASE.isEmpty()) return;
        level = event.getServer().overworld();
        checkpoint = event.getServer().getWorldPath(LevelResource.ROOT).resolve("doll-checkpoint.dat");
        if (PHASE.equals("stress")) return;
        level.getServer().tickRateManager().setTickRate(PHASE.equals("resume") ? 20 : 60);
        if (PHASE.endsWith("resume")) {
            before = NbtIo.readCompressed(checkpoint, NbtAccounter.unlimitedHeap());
            workshop = before.getCompound("Library").getUUID("Id");
            check(snapshot().equals(before), "Disk restart changed the saved execution, elapsed time, balance or inventory");
            check(!ticket() && !level.hasChunkAt(HOME), "Restored unverified ticket or workshop chunk");
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void tick(ServerTickEvent.Post event) throws Exception {
        if (level == null) return;
        try {
            check(++ticks < 60000, "Dedicated probe timed out");
            String result = switch (PHASE) {
                case "save" -> save();
                case "resume" -> resume();
                case "sensor-save", "sensor-resume", "condition-save", "condition-resume" -> sensors();
                case "subroutine-save", "subroutine-resume" -> subroutine();
                case "stress" -> DollArrivalProbe.tick(level);
                default -> throw new IllegalArgumentException(PHASE);
            };
            if (result == null) return;
            Files.writeString(Path.of(PHASE + ".txt"), result + "\nPASS " + PHASE + " ticks=" + ticks + "\n");
            Gensokyou.LOGGER.info("[DOLL-PROBE] PASS {} {}", PHASE, result);
        } catch (Throwable failure) {
            Gensokyou.LOGGER.error("[DOLL-PROBE] {} failed at tick {}", PHASE, ticks, failure);
        }
        level = null;
        event.getServer().halt(false);
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    static ItemStack filledDoll() {
        var doll = ModItems.DOLL.get().catalogueSample();
        var inventory = DollInventory.EMPTY;
        for (int i = 0; i < DollInventory.SLOT_COUNT; i++) {
            var contents = new ItemStack(Items.EMERALD, i + 1);
            contents.set(DataComponents.CUSTOM_NAME, Component.literal("slot-" + i));
            inventory = inventory.with(i, contents);
        }
        inventory.save(doll);
        return doll;
    }

    private static CompoundTag snapshot() {
        return DollJobLedger.get(level).save(new CompoundTag(), level.registryAccess()).getCompound("Workshops").getCompound(workshop.toString());
    }

    private static boolean ticket() {
        var data = level.getDataStorage().get(ForcedChunksSavedData.factory(), ForcedChunksSavedData.FILE_ID);
        return data != null && data.getEntityForcedChunks().getTickingChunks().values().stream().anyMatch(set -> set.contains(TARGET.toLong()));
    }

    private static String sensors() throws Exception {
        check(ticks < 600, "Sensor round did not complete");
        var center = HOME.above(14);
        boolean conditional = PHASE.startsWith("condition-");
        if (PHASE.endsWith("-save")) {
            if (ticks == 1) {
                check(!Files.exists(checkpoint), "Use a fresh sensor probe world");
                level.setChunkForced(HOME.getX() >> 4, HOME.getZ() >> 4, true);
                var core = build(level, HOME, 3, Direction.NORTH);
                var player = actor(level, HOME);
                try {
                    ((RitualPedestalBlockEntity) level.getBlockEntity(core.pedestalPositions().getFirst())).setHeld(filledDoll());
                    core.receive(conditional ? 9 : 10);
                    level.setBlock(center.west(2), net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 2);
                    check(DollTerminalSessions.open(player, core), "No lease");
                    workshop = ((DollWorkshopState) core.behaviorState()).library().id();
                    var route = conditional ? com.bitsson.gensokyou.testkit.DollConditionalRoute.choose(center)
                            : com.bitsson.gensokyou.testkit.DollSensorRoute.nearby(center, 8);
                    start(core, player, route.toString());
                } finally { cleanup(player); }
            }
            before = snapshot();
            var job = before.getList("Jobs", Tag.TAG_COMPOUND).getCompound(0);
            check(!job.getString("Status").equals("FAILED"), job.getString("Reason"));
            if (job.getInt("Step") != 3) return null;
            check(job.getInt("Reserved") == 2 && job.getLong("Spent") == (conditional ? 7 : 8) && !job.getBoolean("Paid"), "Expected saved readings before departure");
            check(job.getList("Readings", Tag.TAG_STRING).size() == (conditional ? 2 : 3), "Missing sensor records");
            if (conditional) check(job.getString("Node").equals("found") && DollSource.parse(job.getString("Runtime"))
                    .getAsJsonArray("decisions").get(0).getAsJsonObject().get("exit").getAsString().equals("yes"), "Expected yes exit");
            level.removeBlock(center.west(2), false);
            level.setChunkForced(HOME.getX() >> 4, HOME.getZ() >> 4, false);
            NbtIo.writeCompressed(before, checkpoint);
            return conditional ? "choice=yes next=found, removed nearest chest, 2 readings, spent=7 reserved=2"
                    : "3 offline readings, removed nearest chest, spent=8 reserved=2";
        }
        var job = snapshot().getList("Jobs", Tag.TAG_COMPOUND).getCompound(0);
        var original = before.getList("Jobs", Tag.TAG_COMPOUND).getCompound(0);
        check(job.get("Readings").equals(original.get("Readings")), "Restart changed sensor readings");
        if (ticks == 1) {
            var target = DollWorldTarget.read(DollSource.parse(job.getString("Runtime")).getAsJsonObject("locked"));
            check(target.pos().equals(center.west(2)), "Did not reuse removed chest position");
        }
        if (!job.getString("Status").equals("COMPLETED")) return null;
        check(job.getLong("Spent") == (conditional ? 9 : 10) && job.getInt("Reserved") == 0, "Duplicate sensor charge");
        if (conditional) {
            check(DollSource.parse(job.getString("Runtime")).get("decisions").equals(
                    DollSource.parse(original.getString("Runtime")).get("decisions")), "Decision changed on resume");
            return "choice=yes, arrived at removed chest, 2 readings, spent=9 reserved=0";
        }
        return "reused original target, 3 readings retained, returned to departure cell, spent=10 reserved=0";
    }

    private static String subroutine() throws Exception {
        check(ticks < 1200, "Subroutine probe did not complete");
        var center = HOME.above(14);
        var targets = new BlockPos[]{center.west(2), center.east(2), center.west(2)};
        if (PHASE.endsWith("-save")) {
            if (ticks == 1) {
                check(!Files.exists(checkpoint), "Use a fresh subroutine probe world");
                level.setChunkForced(HOME.getX() >> 4, HOME.getZ() >> 4, true);
                var core = build(level, HOME, 3, Direction.NORTH);
                var player = actor(level, HOME);
                try {
                    ((RitualPedestalBlockEntity) level.getBlockEntity(core.pedestalPositions().getFirst())).setHeld(filledDoll());
                    core.receive(7);
                    check(DollTerminalSessions.open(player, core), "No lease");
                    workshop = ((DollWorkshopState) core.behaviorState()).library().id();
                    start(core, player, com.bitsson.gensokyou.testkit.DollSubroutineRoute.loopPatrol(targets).toString());
                } finally { cleanup(player); }
            }
            before = snapshot();
            var job = before.getList("Jobs", Tag.TAG_COMPOUND).getCompound(0);
            check(!job.getString("Status").equals("FAILED"), job.getString("Reason"));
            var runtime = DollSource.parse(job.getString("Runtime"));
            var frame = runtime.getAsJsonObject("frame");
            if (frame == null || frame.get("iter").getAsInt() != 2 || !job.getString("Node").equals("visit")
                    || !job.getBoolean("Paid")) return null;
            check(runtime.has("locked") && DollWorldTarget.read(runtime.getAsJsonObject("locked")).pos().equals(targets[1]),
                    "Second item paused on the wrong target");
            var stack = runtime.getAsJsonArray("stack");
            check(stack.size() == 1 && stack.get(0).getAsJsonObject().get("def").getAsString().equals(""),
                    "Missing root return position");
            check(job.getLong("Spent") >= 4 && job.getInt("Reserved") > 0, "Unexpected mid-traversal charge");
            level.setChunkForced(HOME.getX() >> 4, HOME.getZ() >> 4, false);
            NbtIo.writeCompressed(before, checkpoint);
            return "frame=patrol item=2/3 node=visit target=" + targets[1].toShortString() + " spent=" + job.getLong("Spent")
                    + " reserved=" + job.getInt("Reserved") + " stack=1";
        }
        var job = snapshot().getList("Jobs", Tag.TAG_COMPOUND).getCompound(0);
        var original = before.getList("Jobs", Tag.TAG_COMPOUND).getCompound(0);
        if (!job.getString("Status").equals("COMPLETED")) return null;
        check(job.getLong("Spent") == 7 && job.getInt("Reserved") == 0, "Duplicate traversal charge: " + job.getLong("Spent"));
        var runtime = DollSource.parse(job.getString("Runtime"));
        var logs = runtime.getAsJsonArray("callLog");
        check(logs.size() == 1 && logs.get(0).getAsJsonObject().get("iterations").getAsInt() == 3
                && logs.get(0).getAsJsonObject().get("reason").getAsString().equals("completed"), "Missing call result log");
        check(DollSource.parse(original.getString("Runtime")).getAsJsonObject("frame").get("iter").getAsInt() == 2,
                "Checkpoint was not taken in item 2");
        return "resumed item 2 to target " + targets[1].toShortString() + ", finished item 3 " + targets[2].toShortString()
                + ", spent=7 reserved=0 call=completed/3";
    }

    private static String save() throws Exception {
        if (ticks == 1) {
            check(!Files.exists(checkpoint), "Use a fresh -PdollProbeWorld for the save phase");
            var core = build(level, HOME, 3, Direction.NORTH);
            var player = actor(level, HOME);
            try {
                for (int i = 0; i < 2; i++) ((RitualPedestalBlockEntity) level.getBlockEntity(core.pedestalPositions().get(i))).setHeld(filledDoll());
                core.receive(2);
                check(DollTerminalSessions.open(player, core), "No workshop lease");
                workshop = ((DollWorkshopState) core.behaviorState()).library().id();
                start(core, player, to(level, HOME.east(256), false));
                var library = ((DollWorkshopState) core.behaviorState()).library();
                var task = library.create(UUID.randomUUID(), library.revision(), DollVariableRoute.graph(1, true).toString(), d -> true).taskId();
                var target = new DollWorldTarget(level.dimension().location(), HOME.north(384), null);
                var packet = command(player, "start_inputs", task, 0, DollVariableRoute.inputs(target.json()), UUID.randomUUID());
                DollTerminalSessions.command(player, new DollWorkshopSubmitPayload(packet.session(), workshop, packet.request(),
                        packet.operation(), task, 0, packet.data(), 1));
                check(DollTerminalSessions.summary(core).getAsJsonArray("tasks").get(1).getAsJsonObject().get("target")
                        .getAsString().equals(target.coordinates()), "Shift did not use override");
            } finally { cleanup(player); }
        }
        check(ticks < 1800, "No owned ticking ticket");
        if (!ticket()) return null;
        before = snapshot();
        check(before.getLong("Balance") == 0 && DollTickets.heldCount(workshop) == 1, "Expected two charges and one live ticket");
        check(!level.hasChunkAt(HOME), "Workshop remained loaded");
        NbtIo.writeCompressed(before, checkpoint);
        return "unloaded workshop=" + workshop + " v3 target=" + TARGET + " held=1 v4 shift=" + HOME.north(384) + " balance=0";
    }

    private static String resume() {
        check(ticks < 2600, "Remote jobs failed to return");
        if (ticks % 50 == 1 && !restoredTicket || ticket() && ticks % 50 == 0) {
            var holder = level.getChunkSource().chunkMap.getVisibleChunkIfPresent(TARGET.toLong());
            Gensokyou.LOGGER.info("[DOLL-PROBE] tick={} held={} controller={} entities={} holder={} future={}", ticks,
                    DollTickets.heldCount(workshop), ticket(), level.areEntitiesLoaded(TARGET.toLong()),
                    holder == null ? null : holder.getTicketLevel(), holder == null ? null : holder.getEntityTickingChunkFuture().getNow(null));
        }
        restoredTicket |= ticket() && DollTickets.heldCount(workshop) == 1;
        if (reloaded == 0) {
            check(!level.hasChunkAt(HOME), "Return loaded the workshop");
            if (ticks % 10 != 0) return null;
            var current = snapshot();
            var jobs = current.getList("Jobs", Tag.TAG_COMPOUND);
            var dolls = current.getList("Dolls", Tag.TAG_COMPOUND);
            if (restoredTicket && jobs.stream().allMatch(e -> ((CompoundTag)e).getLong("Rounds") == 1))
                level.getServer().tickRateManager().setTickRate(80);
            check(jobs.size() == 2 && dolls.size() == 2 && current.getLong("Balance") == 0, "Restart changed assignments or charge");
            for (int i = 0; i < 2; i++) {
                var job = jobs.getCompound(i);
                check(job.getLong("Spent") == 1 && job.getUUID("Id").equals(before.getList("Jobs", 10).getCompound(i).getUUID("Id")), "Replayed execution");
                if (!job.getString("Status").equals(job.contains("Inputs") ? "WAITING_POWER" : "COMPLETED")
                        || !dolls.getCompound(i).getString("Location").equals("HOME_PENDING")) return null;
            }
            check(restoredTicket && !ticket() && DollTickets.heldCount(workshop) + DollTickets.queuedCount(workshop) == 0, "Ticket not restored and released");
            reloaded = ticks;
            var home = new ChunkPos(HOME);
            level.setChunkForced(home.x, home.z, true);
            return null;
        }
        var holder = level.getChunkSource().chunkMap.getVisibleChunkIfPresent(new ChunkPos(HOME).toLong());
        var ready = holder == null ? null : holder.getEntityTickingChunkFuture().getNow(null);
        if (ready == null || !ready.isSuccess()) return null;
        var core = (RitualCoreBlockEntity) level.getBlockEntity(HOME);
        if (core == null || core.activeMatch() == null || ((DollWorkshopState) core.behaviorState()).runtime() == null
                || snapshot().getList("Dolls", Tag.TAG_COMPOUND).stream().anyMatch(d -> !((CompoundTag)d).getString("Custody").equals("STAND"))) return null;
        check(core.getStored() == 0, "Restored core did not bind to the settled balance");
        var shift = DollTerminalSessions.summary(core).getAsJsonArray("tasks").get(1).getAsJsonObject();
        check(shift.get("rounds").getAsLong() == 1 && shift.get("target").getAsString().equals("8199, 220, 7815"), "Next round lost override");
        var player = actor(level, HOME);
        try {
            check(DollTerminalSessions.open(player, core), "No fresh workshop lease");
            DollTerminalSessions.command(player, command(player, "stop", UUID.fromString(shift.get("id").getAsString()),
                    shift.get("rev").getAsLong(), "1", UUID.randomUUID()));
        } finally { cleanup(player); }
        for (var value : before.getList("Dolls", Tag.TAG_COMPOUND)) {
            var d = (CompoundTag) value;
            var p = (RitualPedestalBlockEntity) level.getBlockEntity(BlockPos.of(d.getLong("Stand")));
            var original = ItemStack.parse(level.registryAccess(), d.getCompound("Stack")).orElseThrow();
            check(ItemStack.matches(original, p.takeHeld()) && p.takeHeld().isEmpty(), "Eleven-slot check-in missing or duplicated");
        }
        var home = new ChunkPos(HOME);
        level.setChunkForced(home.x, home.z, false);
        return "exact restart, v3 ticket restored, v4 shift round 1 finished offline, next target=" + shift.get("target")
                + ", home pending=" + reloaded + ", checked in 2 x 11 slots, spent=2 balance=0";
    }
}
