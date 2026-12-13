package com.bitsson.gensokyou.registry;

import com.bitsson.gensokyou.block.VillagePartBlock;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class VillageBlocks {
    private record Part(int[][] boxes, boolean facing, boolean collision, boolean cube, int light) {}
    private static final Map<String, DeferredBlock<Block>> BLOCKS = new LinkedHashMap<>();
    private VillageBlocks() {}

    static void register() {
        try (var in = VillageBlocks.class.getResourceAsStream("/data/gensokyou/village_landscape/v1/parts.json");
             var reader = new InputStreamReader(Objects.requireNonNull(in), StandardCharsets.UTF_8)) {
            Map<String, Part> parts = new Gson().fromJson(reader, new TypeToken<LinkedHashMap<String,Part>>() {}.getType());
            parts.forEach((name, part) -> {
                var properties = LandmarkBlocks.solid(switch (name) {
                    case "field_path", "path", "trodden", "pebbles", "mud" -> SoundType.GRAVEL;
                    case "well", "rim", "stone", "jizo", "roof", "chimney" -> SoundType.STONE;
                    case "cedar", "bark", "fence", "fence_side", "post", "counter", "seat" -> SoundType.WOOD;
                    default -> SoundType.GRASS;
                });
                if (!part.cube) properties.noOcclusion();
                if (!part.collision) properties.noCollission();
                if (part.light > 0) properties.lightLevel(state -> part.light);
                BLOCKS.put(name, ModBlocks.BLOCKS.registerBlock("village_"+name,
                        p -> part.facing ? new VillagePartBlock(p,part.boxes) : new Block(p), properties));
            });
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    static boolean contains(BlockState state) {
        var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id.getNamespace().equals("gensokyou") && id.getPath().startsWith("village_") && BLOCKS.containsKey(id.getPath().substring(8));
    }

    public static BlockState state(String key, Rotation rotation) {
        var state = BLOCKS.get(key).get().defaultBlockState();
        return state.hasProperty(VillagePartBlock.FACING) ? state.setValue(VillagePartBlock.FACING, rotation.rotate(Direction.SOUTH)) : state;
    }
}
