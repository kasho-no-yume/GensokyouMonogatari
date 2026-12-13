package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.entity.AliceDollEntity;
import com.bitsson.gensokyou.item.DollItem;
import com.bitsson.gensokyou.registry.ModEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Server-authoritative, non-colliding Alice doll projections used while a pedestal doll is away. */
@EventBusSubscriber(modid = "gensokyou")
public final class DollFlights {
    private static final String TAG_MARKER = AliceDollEntity.FLIGHT_PROJECTION_TAG;
    private static final String TAG_ID = "gensokyou:doll_flight_id:";
    private static final String TAG_STAND = "gensokyou:doll_flight_stand:";
    private static final String TAG_CORE = "gensokyou:doll_flight_core:";
    private static final double SPEED_PER_TICK = 0.32D;
    private static final double ARRIVAL_EPSILON = 0.18D;
    private static final long SWEEP_INTERVAL = 20L;
    private static final long LEASE_GRACE_TICKS = 40L;

    /** Calls are made from the server tick thread; weak keys avoid retaining unloaded dimensions. */
    private static final Map<ServerLevel, Map<UUID, Lease>> LEASES = new WeakHashMap<>();
    private static final Map<ServerLevel, Long> LAST_SWEEP = new WeakHashMap<>();
    private static final Map<ServerLevel, java.util.Set<UUID>> ACTIVE = new WeakHashMap<>();

    @SubscribeEvent public static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        ACTIVE.clear(); LEASES.clear(); LAST_SWEEP.clear();
    }

    static void present(ServerLevel level, DollDeployment d, boolean visible) {
        Vec3 point = d.position();
        var active = ACTIVE.computeIfAbsent(level, ignored -> new java.util.HashSet<>());
        var chunk = new ChunkPos(BlockPos.containing(point));
        if (!visible || !DollTickets.ready(level, chunk.toLong())
                || level.getChunkSource().chunkMap.getPlayers(chunk, false).stream().noneMatch(p -> p.distanceToSqr(point) < 96 * 96)) {
            if (active.remove(d.projection)) {
                Entity entity = level.getEntity(d.projection);
                if (entity != null && isProjection(entity, d.projection)) entity.discard();
            }
            return;
        }
        Entity entity = level.getEntity(d.projection);
        AliceDollEntity projection;
        if (entity == null) {
            projection = createProjection(level, BlockPos.containing(d.home), d.stand, d.seed, d.projection);
            if (projection == null) return;
            projection.setPos(point);
            projection.setThreadAnchor(d.home, d.epoch);
            active.add(d.projection);
            if (!level.addFreshEntity(projection)) { active.remove(d.projection); return; }
        } else if (entity instanceof AliceDollEntity found && isProjection(entity, d.projection)) {
            projection = found;
            active.add(d.projection);
        } else return;
        projection.noPhysics = true;
        projection.setDeltaMovement(Vec3.ZERO);
        projection.setPos(point);
        Vec3 direction = d.trip.destination().subtract(d.trip.origin());
        float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
        projection.setYRot(yaw);
        projection.setYBodyRot(yaw);
        projection.setYHeadRot(yaw);
        projection.setPresentation(d.location == DollDeployment.Location.HOVERING || d.trip.elapsedTicks() == 0
                ? AliceDollEntity.Presentation.HOVERING : AliceDollEntity.Presentation.FLYING);
    }

    private DollFlights() {
    }

    @SubscribeEvent
    public static void cleanupOrphanedFlights(ServerTickEvent.Post event) {
        Iterator<Map.Entry<ServerLevel, Map<UUID, Lease>>> levels = LEASES.entrySet().iterator();
        while (levels.hasNext()) {
            Map.Entry<ServerLevel, Map<UUID, Lease>> entry = levels.next();
            ServerLevel level = entry.getKey();
            Map<UUID, Lease> leases = entry.getValue();
            if (leases.isEmpty()) {
                LAST_SWEEP.remove(level);
                levels.remove();
                continue;
            }
            sweepOrphans(level, level.getGameTime(), leases);
            if (leases.isEmpty()) {
                LAST_SWEEP.remove(level);
                levels.remove();
            }
        }
    }

    /** A projection's own tick uses this targeted check to retire unleased loaded orphans. */
    public static boolean hasActiveLease(ServerLevel level, UUID projectionId) {
        if (ACTIVE.getOrDefault(level, java.util.Set.of()).contains(projectionId)) return true;
        Map<UUID, Lease> leases = LEASES.get(level);
        if (leases == null) {
            return false;
        }
        Lease lease = leases.get(projectionId);
        return lease != null && level.getGameTime() - lease.lastSeen() <= LEASE_GRACE_TICKS;
    }

    /**
     * Find or create the unique visible doll for this core/stand/doll/seed tuple, advance it one
     * straight-line step, and return whether it reached the target. No collision or pathfinding is used.
     */
    public static boolean approach(ServerLevel level, BlockPos core, BlockPos stand, UUID doll,
                                   long seed, BlockPos target) {
        if (level.hasChunkAt(stand) && level.getBlockEntity(stand) instanceof RitualPedestalBlockEntity source
                && (source.dollSeal() != null || DollJobLedger.workshop(source) != null)) return false;
        BlockPos stableCore = core.immutable();
        BlockPos stableStand = stand.immutable();
        if (!level.hasChunkAt(stableStand)
                || !(level.getBlockEntity(stableStand) instanceof RitualPedestalBlockEntity pedestal)
                || !(pedestal.getHeld().getItem() instanceof DollItem)
                || !DollItem.uuid(pedestal.getHeld()).equals(doll)
                || DollItem.appearanceSeed(pedestal.getHeld()) != seed) {
            release(level, stableStand);
            return false;
        }

        UUID projectionId = projectionId(level, stableCore, stableStand, doll, seed);
        long gameTime = level.getGameTime();
        Map<UUID, Lease> leases = LEASES.computeIfAbsent(level, ignored -> new HashMap<>());
        retireConflictingFlights(level, stableStand, projectionId, leases);
        leases.put(projectionId, new Lease(stableCore, stableStand, doll, seed, gameTime));
        pedestal.setDollWorking(true);
        sweepOrphans(level, gameTime, leases);

        Entity existing = level.getEntity(projectionId);
        AliceDollEntity projection;
        if (existing instanceof AliceDollEntity dollEntity && isProjection(dollEntity, projectionId)) {
            projection = dollEntity;
        } else if (existing != null) {
            // A deterministic UUID collision must never delete or take over an unrelated entity.
            leases.remove(projectionId);
            if (pedestal.dollSeal() == null) pedestal.setDollWorking(false);
            return false;
        } else {
            projection = createProjection(level, stableCore, stableStand, seed, projectionId);
            if (projection == null || !level.addFreshEntity(projection)) {
                leases.remove(projectionId);
                pedestal.setDollWorking(false);
                return false;
            }
        }
        AliceDollEntity.Appearance expectedAppearance =
                AliceDollEntity.Appearance.randomFor(new UUID(0L, seed));
        if (!projection.appearance().equals(expectedAppearance)) {
            projection.setAppearance(expectedAppearance);
        }

        projection.setNoAi(true);
        projection.setNoGravity(true);
        projection.setInvulnerable(true);
        projection.setSilent(true);
        projection.noPhysics = true;
        projection.setFlightAnimating(true);

        // Entity position is its feet: place them on the target block's top face, not halfway in it.
        Vec3 destination = new Vec3(target.getX() + 0.5D, target.getY() + 1.0D, target.getZ() + 0.5D);
        Vec3 current = projection.position();
        Vec3 delta = destination.subtract(current);
        double distance = delta.length();
        boolean arrived = distance <= ARRIVAL_EPSILON || distance <= SPEED_PER_TICK;
        Vec3 next = arrived ? destination : current.add(delta.scale(SPEED_PER_TICK / distance));
        projection.setPos(next.x, next.y, next.z);
        if (distance > 1.0E-6D) {
            float yaw = (float) (Math.toDegrees(Math.atan2(-delta.x, delta.z)));
            float pitch = (float) (-Math.toDegrees(Math.atan2(delta.y,
                    Math.sqrt(delta.x * delta.x + delta.z * delta.z))));
            projection.setYRot(yaw);
            projection.setYHeadRot(yaw);
            projection.setXRot(pitch);
        }
        projection.setFlightAnimating(!arrived);
        return arrived;
    }

    /** Recall every loaded projection for this stand and unlock its pedestal. */
    public static void release(ServerLevel level, BlockPos stand) {
        BlockPos stableStand = stand.immutable();
        Map<UUID, Lease> leases = LEASES.get(level);
        if (leases != null) {
            Iterator<Map.Entry<UUID, Lease>> iterator = leases.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<UUID, Lease> entry = iterator.next();
                if (entry.getValue().stand().equals(stableStand)) {
                    Entity entity = level.getEntity(entry.getKey());
                    if (entity != null && isProjection(entity, entry.getKey())) {
                        entity.discard();
                    }
                    iterator.remove();
                }
            }
            if (leases.isEmpty()) {
                LEASES.remove(level);
                LAST_SWEEP.remove(level);
            }
        }
        if (level.hasChunkAt(stableStand)
                && level.getBlockEntity(stableStand) instanceof RitualPedestalBlockEntity pedestal) {
            if (pedestal.dollSeal() == null) pedestal.setDollWorking(false);
        }
    }

    private static AliceDollEntity createProjection(ServerLevel level, BlockPos core, BlockPos stand,
                                                     long seed, UUID projectionId) {
        AliceDollEntity entity = ModEntityTypes.ALICE_DOLL.get().create(level);
        if (entity == null) {
            return null;
        }
        entity.setUUID(projectionId);
        entity.setAppearance(AliceDollEntity.Appearance.randomFor(new UUID(0L, seed)));
        entity.addTag(TAG_MARKER);
        entity.addTag(TAG_ID + projectionId);
        entity.addTag(TAG_STAND + stand.asLong());
        entity.addTag(TAG_CORE + core.asLong());
        entity.setNoAi(true);
        entity.setNoGravity(true);
        entity.setInvulnerable(true);
        entity.setSilent(true);
        entity.noPhysics = true;
        entity.setFlightAnimating(false);
        entity.setPos(stand.getX() + 0.5D, stand.getY() + 1.05D, stand.getZ() + 0.5D);
        return entity;
    }

    private static UUID projectionId(ServerLevel level, BlockPos core, BlockPos stand, UUID doll, long seed) {
        String identity = level.dimension().location() + "|" + core.asLong() + "|" + stand.asLong()
                + "|" + doll + "|" + seed;
        return UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    }

    private static void retireConflictingFlights(ServerLevel level, BlockPos stand, UUID keep,
                                                  Map<UUID, Lease> leases) {
        Iterator<Map.Entry<UUID, Lease>> iterator = leases.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Lease> entry = iterator.next();
            if (!entry.getKey().equals(keep) && entry.getValue().stand().equals(stand)) {
                Entity entity = level.getEntity(entry.getKey());
                if (entity != null && isProjection(entity, entry.getKey())) {
                    entity.discard();
                }
                iterator.remove();
            }
        }
    }

    private static void sweepOrphans(ServerLevel level, long gameTime, Map<UUID, Lease> leases) {
        long lastSweep = LAST_SWEEP.getOrDefault(level, Long.MIN_VALUE);
        if (lastSweep != Long.MIN_VALUE && gameTime - lastSweep < SWEEP_INTERVAL) {
            return;
        }
        LAST_SWEEP.put(level, gameTime);
        Iterator<Map.Entry<UUID, Lease>> iterator = leases.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Lease> entry = iterator.next();
            if (gameTime - entry.getValue().lastSeen() > LEASE_GRACE_TICKS) {
                Entity stale = level.getEntity(entry.getKey());
                if (stale != null && isProjection(stale, entry.getKey())) {
                    stale.discard();
                }
                unlockStand(level, entry.getValue().stand());
                iterator.remove();
            }
        }
    }

    private static boolean isProjection(Entity entity) {
        return entity instanceof AliceDollEntity && entity.getTags().contains(TAG_MARKER);
    }

    private static boolean isProjection(Entity entity, UUID expectedId) {
        return isProjection(entity) && entity.getUUID().equals(expectedId)
                && entity.getTags().contains(TAG_ID + expectedId);
    }

    private static void unlockStand(ServerLevel level, BlockPos stand) {
        if (level.hasChunkAt(stand)
                && level.getBlockEntity(stand) instanceof RitualPedestalBlockEntity pedestal) {
            if (pedestal.dollSeal() == null) pedestal.setDollWorking(false);
        }
    }

    private record Lease(BlockPos core, BlockPos stand, UUID doll, long seed, long lastSeen) {
    }
}
