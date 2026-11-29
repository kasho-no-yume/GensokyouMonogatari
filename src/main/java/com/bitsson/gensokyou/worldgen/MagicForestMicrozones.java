package com.bitsson.gensokyou.worldgen;

/** Seeded, continuous ecological patches; the space between patches remains ordinary woodland. */
public final class MagicForestMicrozones {
    public static final int CELL_SIZE = 160;

    public enum Kind { WOODLAND, GLADE, MUSHROOM_HOLLOW, THICKET }

    public record Patch(int cellX, int cellZ, int x, int z, int radiusX, int radiusZ,
                        Kind kind, boolean researchTrace) {
        public double radiusAt(int x, int z) {
            double dx = (double) (x - this.x) / radiusX;
            double dz = (double) (z - this.z) / radiusZ;
            return Math.sqrt(dx * dx + dz * dz);
        }
    }

    public record Sample(Patch patch, double strength) {
        public Kind kind() {
            return strength > 0 ? patch.kind() : Kind.WOODLAND;
        }

        public int depression() {
            return kind() == Kind.MUSHROOM_HOLLOW ? (int) Math.round(3 * strength) : 0;
        }

        public double vegetationChance(String layer) {
            double reduction = switch (kind()) {
                case WOODLAND -> 0;
                case GLADE -> layer.equals("ground") ? 0.8 : 1.0;
                case MUSHROOM_HOLLOW -> switch (layer) {
                    case "canopy" -> 0.65;
                    case "understory" -> 0.8;
                    default -> 0;
                };
                // High crowns join above a mostly clear understory; accents collect on old trunks.
                case THICKET -> layer.equals("canopy") ? 0 : 0.85;
            };
            return 1 - reduction * strength;
        }
    }

    private MagicForestMicrozones() {}

    public static Patch patch(long seed, int cellX, int cellZ) {
        long hash = hash(seed, cellX, cellZ);
        int x = cellX * CELL_SIZE + CELL_SIZE / 2 + (int) Math.floorMod(hash, 21L) - 10;
        int z = cellZ * CELL_SIZE + CELL_SIZE / 2 + (int) Math.floorMod(hash >>> 8, 21L) - 10;
        int rx = 46 + (int) Math.floorMod(hash >>> 16, 13L);
        int rz = 40 + (int) Math.floorMod(hash >>> 24, 13L);
        Kind kind = Kind.values()[1 + (int) Math.floorMod(hash >>> 32, 3L)];
        return new Patch(cellX, cellZ, x, z, rx, rz, kind, (hash & 3) == 0);
    }

    public static Sample sample(long seed, int x, int z) {
        Patch patch = patch(seed, Math.floorDiv(x, CELL_SIZE), Math.floorDiv(z, CELL_SIZE));
        double radius = patch.radiusAt(x, z);
        double edge = Math.clamp((radius - 0.55) / 0.45, 0, 1);
        return new Sample(patch, 1 - edge * edge * (3 - 2 * edge));
    }

    static long hash(long seed, int x, int z) {
        long value = seed ^ 0x4D41474943464F52L ^ x * 341873128712L ^ z * 132897987541L;
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }
}
