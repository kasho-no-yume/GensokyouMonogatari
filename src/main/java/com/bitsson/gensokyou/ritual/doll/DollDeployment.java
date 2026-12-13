package com.bitsson.gensokyou.ritual.doll;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Source stack is sealed for the entire trip. The journal keeps its exact component encoding. */
final class DollDeployment {
    enum Location { SEATED, FLYING, SIMULATED, HOVERING, RETURNING, HOME_PENDING }
    enum Custody { STAND, CHECKOUT, REMOTE, CHECKIN, RECOVERY }

    final UUID id, workshop, projection;
    final BlockPos stand;
    final Vec3 home;
    final long seed, epoch, sourceVersion;
    UUID assignment;
    Location location = Location.SEATED;
    Custody custody = Custody.STAND;
    CompoundTag inventory;
    DollJourney trip;

    DollDeployment(UUID id, UUID workshop, long epoch, long seed, BlockPos stand, Vec3 home, long sourceVersion) {
        this.id = id;
        this.workshop = workshop;
        this.epoch = epoch;
        this.seed = seed;
        this.stand = stand.immutable();
        this.home = home;
        this.sourceVersion = sourceVersion;
        this.projection = UUID.nameUUIDFromBytes((workshop + "/" + epoch + "/" + id).getBytes(StandardCharsets.UTF_8));
    }

    boolean locked() { return custody != Custody.STAND || assignment != null || location != Location.SEATED; }
    Vec3 position() { return trip == null ? home : trip.position(); }

    void depart(Vec3 target) {
        trip = DollJourney.start(position(), target, DollJourney.INITIAL);
        location = Location.FLYING;
    }

    void recall() {
        assignment = null;
        trip = DollJourney.start(position(), home, DollJourney.INITIAL);
        location = Location.RETURNING;
    }

    CompoundTag save() {
        CompoundTag n = new CompoundTag();
        n.putUUID("Doll", id);
        n.putUUID("Workshop", workshop);
        n.putLong("Epoch", epoch);
        n.putLong("Seed", seed);
        n.putLong("Stand", stand.asLong());
        n.putLong("SourceVersion", sourceVersion);
        DollJourney.putPosition(n, "Home", home);
        if (assignment != null) n.putUUID("Assignment", assignment);
        n.putString("Location", location.name());
        n.putString("Custody", custody.name());
        if (inventory != null) n.put("Stack", inventory.copy());
        if (trip != null) n.put("Trip", trip.save());
        return n;
    }

    static DollDeployment load(CompoundTag n) {
        DollDeployment d = new DollDeployment(n.getUUID("Doll"), n.getUUID("Workshop"), n.getLong("Epoch"),
                n.getLong("Seed"), BlockPos.of(n.getLong("Stand")), DollJourney.readPosition(n, "Home"), n.getLong("SourceVersion"));
        d.location = Location.valueOf(n.getString("Location"));
        d.custody = Custody.valueOf(n.getString("Custody"));
        if (n.hasUUID("Assignment")) d.assignment = n.getUUID("Assignment");
        if (n.contains("Trip")) d.trip = DollJourney.load(n.getCompound("Trip"));
        if (n.contains("Stack")) d.inventory = n.getCompound("Stack").copy();
        if (d.locked() != (d.inventory != null) || d.epoch <= 0 || d.sourceVersion < 0
                || d.custody == Custody.STAND && d.locked()
                || d.location != Location.SEATED && d.trip == null) throw new IllegalArgumentException("Invalid custody");
        return d;
    }
}
