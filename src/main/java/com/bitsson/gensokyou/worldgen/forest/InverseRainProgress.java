package com.bitsson.gensokyou.worldgen.forest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static com.bitsson.gensokyou.worldgen.forest.ForestSiteManifest.Version.INVERSE_RAIN;

/** One server-thread ledger per dimension, layout and floor origin. No chunk owns this state. */
public final class InverseRainProgress extends SavedData {
    private static final int BOTH = 0b11;
    public enum Phase { DORMANT, BLUE, GOLD, CONFLUENCE, BLOOM }

    public record Water(int a, int b, int c) {
        public static final Water INITIAL = new Water(2, 1, 0);
        public static final Water TARGET = new Water(1, 0, 2);

        public Water {
            if (a < 0 || a > 2 || b < 0 || b > 2 || c < 0 || c > 2 || a + b + c != 3)
                throw new IllegalArgumentException("Invalid inverse rain water levels");
        }

        public int level(int gate) {
            return switch (gate) {
                case 0 -> a;
                case 1 -> b;
                case 2 -> c;
                default -> throw new IllegalArgumentException("Unknown gate " + gate);
            };
        }

        Water turn(int gate) {
            return switch (gate) {
                case 0 -> a > 0 && b < 2 ? new Water(a - 1, b + 1, c) : this;
                case 1 -> b > 0 && c < 2 ? new Water(a, b - 1, c + 1) : this;
                case 2 -> c > 0 && a < 2 ? new Water(a + 1, b, c - 1) : this;
                default -> throw new IllegalArgumentException("Unknown gate " + gate);
            };
        }
    }

    /** Blue is exactly the locked water configuration. Gold stays open after leaving Peaceful. */
    public record Shared(Water water, int calibrated, int cleared, boolean gold, boolean bloom) {
        public Shared {
            Objects.requireNonNull(water);
            if (((calibrated | cleared) & ~BOTH) != 0 || gold && calibrated != BOTH
                    || !gold && calibrated == BOTH && cleared == BOTH || bloom && (!gold || !water.equals(Water.TARGET)))
                throw new IllegalArgumentException("Invalid inverse rain milestones");
        }

        public boolean blue() { return water.equals(Water.TARGET); }
        public boolean joined() { return blue() && gold; }
        public Phase phase() {
            if (bloom) return Phase.BLOOM;
            if (joined()) return Phase.CONFLUENCE;
            return blue() ? Phase.BLUE : gold ? Phase.GOLD : Phase.DORMANT;
        }
    }

    public record Personal(boolean crossed, boolean recordClaimed, boolean mainClaimed) {
        public static final Personal NONE = new Personal(false, false, false);

        public void validate(Shared shared) {
            if (crossed && !shared.joined() || recordClaimed && !shared.gold() || mainClaimed && (!crossed || !shared.bloom()))
                throw new IllegalArgumentException("Invalid inverse rain player milestones");
        }
    }

    private final BlockPos origin;
    private final Map<UUID, Personal> players = new HashMap<>();
    private final UUID[] guards = new UUID[2];
    private Water water = Water.INITIAL;
    private int calibrated, cleared;
    private boolean gold, bloom;
    private long revision;

    InverseRainProgress(BlockPos origin) { this.origin = origin.immutable(); }

    static InverseRainProgress open(ServerLevel level, ForestSitePlan.Placement placement) {
        if (placement.site().version() != INVERSE_RAIN) throw new IllegalArgumentException("Expected inverse rain tree");
        var origin = placement.origin();
        var factory = new Factory<>(() -> new InverseRainProgress(origin), (tag, registries) -> load(origin, tag), null);
        return level.getDataStorage().computeIfAbsent(factory, "gensokyou_" + INVERSE_RAIN.key + "_" + origin.asLong());
    }

    public Shared shared() { return new Shared(water, calibrated, cleared, gold, bloom); }
    public Personal personal(UUID player) { return players.getOrDefault(Objects.requireNonNull(player), Personal.NONE); }
    public UUID guard(int slot) { return guards[slot]; }
    long revision() { return revision; }

    private boolean changed() {
        revision++;
        setDirty();
        return true;
    }

    boolean turn(int gate) { return setWater(water.turn(gate)); }
    boolean resetWater() { return setWater(Water.INITIAL); }

    private boolean setWater(Water next) {
        if (water.equals(Water.TARGET) || water.equals(next)) return false;
        water = next;
        return changed();
    }

    boolean calibrate(int point, boolean peaceful) {
        if (point < 0 || point >= 2 || (calibrated & (1 << point)) != 0) return false;
        calibrated |= 1 << point;
        gold = calibrated == BOTH && (peaceful || cleared == BOTH);
        return changed();
    }

    boolean resolvePeaceful() {
        if (gold || calibrated != BOTH) return false;
        gold = true;
        return changed();
    }

    boolean reserveGuard(int slot, UUID id) {
        if (gold || slot < 0 || slot >= guards.length || guards[slot] != null || (cleared & (1 << slot)) != 0
                || id == null || id.equals(guards[1 - slot])) return false;
        guards[slot] = id;
        return changed();
    }

    /** An absent or retired entity frees its reservation, never the combat objective. */
    boolean releaseGuard(int slot, UUID id) {
        if (slot < 0 || slot >= guards.length || id == null || !id.equals(guards[slot])) return false;
        guards[slot] = null;
        return changed();
    }

    boolean defeatGuard(int slot, UUID id) {
        if (gold || slot < 0 || slot >= guards.length || id == null || !id.equals(guards[slot])) return false;
        guards[slot] = null;
        cleared |= 1 << slot;
        if (cleared == BOTH && calibrated == BOTH) gold = true;
        return changed();
    }

    /** Called only after the server has verified the continuous crossing. */
    boolean completeTrial(UUID player) {
        var p = personal(player);
        if (p.crossed || !shared().joined()) return false;
        players.put(player, new Personal(true, p.recordClaimed, false));
        return changed();
    }

    boolean finishFinale(UUID player) {
        if (bloom || !personal(player).crossed) return false;
        bloom = true;
        return changed();
    }

    boolean claimRecord(UUID player, BooleanSupplier deliver) {
        var p = personal(player);
        if (!gold || p.recordClaimed) return false;
        players.put(player, new Personal(p.crossed, true, p.mainClaimed));
        // A drop can be vetoed by an entity-join handler. Reserve before calling it and allow a retry on failure.
        boolean given = false;
        try {
            given = deliver.getAsBoolean();
            return given && changed();
        } finally {
            if (!given) {
                if (p.equals(Personal.NONE)) players.remove(player);
                else players.put(player, p);
            }
        }
    }

    boolean claimMain(UUID player) {
        var p = personal(player);
        if (!bloom || !p.crossed || p.mainClaimed) return false;
        players.put(player, new Personal(true, p.recordClaimed, true));
        return changed();
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putString("Layout", INVERSE_RAIN.key);
        tag.putLong("Origin", origin.asLong());
        tag.putIntArray("Water", new int[]{water.a, water.b, water.c});
        tag.putInt("Calibrated", calibrated);
        tag.putInt("Cleared", cleared);
        tag.putBoolean("Gold", gold);
        tag.putBoolean("Bloom", bloom);
        for (int i = 0; i < guards.length; i++) if (guards[i] != null) tag.putUUID("Guard" + i, guards[i]);
        var list = new ListTag();
        players.forEach((id, p) -> {
            var entry = new CompoundTag();
            entry.putUUID("Player", id);
            entry.putBoolean("Crossed", p.crossed);
            entry.putBoolean("Record", p.recordClaimed);
            entry.putBoolean("Main", p.mainClaimed);
            list.add(entry);
        });
        tag.put("Players", list);
        return tag;
    }

    static InverseRainProgress load(BlockPos origin, CompoundTag tag) {
        var levels = tag.getIntArray("Water");
        if (!INVERSE_RAIN.key.equals(tag.getString("Layout")) || !tag.contains("Origin", Tag.TAG_LONG)
                || tag.getLong("Origin") != origin.asLong() || levels.length != 3)
            throw new IllegalArgumentException("Wrong inverse rain ledger");
        var data = new InverseRainProgress(origin);
        data.water = new Water(levels[0], levels[1], levels[2]);
        data.calibrated = tag.getInt("Calibrated");
        data.cleared = tag.getInt("Cleared");
        data.gold = tag.getBoolean("Gold");
        data.bloom = tag.getBoolean("Bloom");
        var shared = data.shared();
        for (int i = 0; i < data.guards.length; i++) if (tag.hasUUID("Guard" + i)) {
            var guard = tag.getUUID("Guard" + i);
            if ((data.cleared & (1 << i)) != 0 || guard.equals(data.guards[1 - i]))
                throw new IllegalArgumentException("Invalid inverse rain guard reservation");
            data.guards[i] = guard;
        }
        var list = tag.getList("Players", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var entry = list.getCompound(i);
            var p = new Personal(entry.getBoolean("Crossed"), entry.getBoolean("Record"), entry.getBoolean("Main"));
            p.validate(shared);
            if (data.players.put(entry.getUUID("Player"), p) != null) throw new IllegalArgumentException("Duplicate explorer");
        }
        return data;
    }
}
