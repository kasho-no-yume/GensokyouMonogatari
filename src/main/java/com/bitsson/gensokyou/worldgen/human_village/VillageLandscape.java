package com.bitsson.gensokyou.worldgen.human_village;

import net.minecraft.world.level.block.Rotation;

import java.util.List;
import java.util.Set;

/** Independent of the building protocol. A missing landscape belongs to an earlier world. */
public record VillageLandscape(int version, List<District> districts, List<Piece> pieces, Set<Integer> emptyYards) {
    public static final VillageLandscape NONE = new VillageLandscape(0, List.of(), List.of(), Set.of());
    public static final int VERSION = 1;

    public VillageLandscape {
        if (version < 0 || version > VERSION) throw new IllegalArgumentException("Unknown village landscape " + version);
        districts = List.copyOf(districts);
        pieces = List.copyOf(pieces);
        emptyYards = Set.copyOf(emptyYards);
    }

    public enum Theme { MARKET, TOWN, GARDEN, ARTISAN, WATER, FARM, FOREST, VACANT }
    public record District(VillageDistrict lane, Theme theme) {}

    /** Origin is the ground block at the local pivot. The key includes the model variant. */
    public record Piece(String key, int x, int y, int z, Rotation rotation, int district, int owner) {
        public int worldX(int dx, int dz) { return x + offsetX(rotation, dx, dz); }
        public int worldZ(int dx, int dz) { return z + offsetZ(rotation, dx, dz); }
        public static int offsetX(Rotation r, int dx, int dz) {
            return switch (r) {
                case NONE -> dx;
                case CLOCKWISE_90 -> -dz;
                case CLOCKWISE_180 -> -dx;
                case COUNTERCLOCKWISE_90 -> dz;
            };
        }
        public static int offsetZ(Rotation r, int dx, int dz) {
            return switch (r) {
                case NONE -> dz;
                case CLOCKWISE_90 -> dx;
                case CLOCKWISE_180 -> -dz;
                case COUNTERCLOCKWISE_90 -> -dx;
            };
        }
    }
}
