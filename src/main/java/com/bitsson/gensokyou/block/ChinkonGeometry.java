package com.bitsson.gensokyou.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Occupied offsets and local picking/collision boxes exported from the monument mesh. */
public final class ChinkonGeometry {
    private static final Map<BlockPos, VoxelShape> SHAPES = read();
    private static final List<BlockPos> CELLS = List.copyOf(SHAPES.keySet());

    public static List<BlockPos> cells() { return CELLS; }
    public static VoxelShape shape(BlockPos offset) { return SHAPES.getOrDefault(offset, Shapes.empty()); }

    private static Map<BlockPos, VoxelShape> read() {
        var result = new LinkedHashMap<BlockPos, VoxelShape>();
        try (var reader = new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                ChinkonGeometry.class.getResourceAsStream("/data/gensokyou/chinkon_geometry.txt")), StandardCharsets.US_ASCII))) {
            for (String row; (row = reader.readLine()) != null;) {
                int[] v = Arrays.stream(row.split(" ")).mapToInt(Integer::parseInt).toArray();
                // Avoid combining hundreds of fine floating-point grids. The model's pick volume
                // is conservatively voxelized to 1/8 block before union and cached once.
                var grid = new net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape(8,8,8);
                for (int i=3; i<v.length; i+=6) {
                    for (int x=v[i]/8; x<(v[i+3]+7)/8; x++)
                        for (int y=v[i+1]/8; y<(v[i+4]+7)/8; y++)
                            for (int z=v[i+2]/8; z<(v[i+5]+7)/8; z++) grid.fill(x,y,z);
                }
                var boxes = new ArrayList<VoxelShape>();
                grid.forAllBoxes((x,y,z,X,Y,Z) -> boxes.add(Shapes.box(x/8d,y/8d,z/8d,X/8d,Y/8d,Z/8d)), true);
                result.put(new BlockPos(v[0],v[1],v[2]), Shapes.or(Shapes.empty(), boxes.toArray(VoxelShape[]::new)));
            }
        } catch (java.io.IOException e) { throw new IllegalStateException("Cannot read chinkon geometry", e); }
        return result;
    }
    private ChinkonGeometry() {}
}
