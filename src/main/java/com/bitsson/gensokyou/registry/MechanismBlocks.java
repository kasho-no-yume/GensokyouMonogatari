package com.bitsson.gensokyou.registry;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Structure-only controls and readouts. Tint carries the clue, the relief identifies its function. */
public final class MechanismBlocks {
    private static final Map<ResourceLocation, DeferredBlock<? extends Block>> BLOCKS = new LinkedHashMap<>();

    public static final DeferredBlock<Block> EIENTEI_SEAL = light("eientei_seal");
    private static final Map<String, DeferredBlock<Block>> EIENTEI_KEYS = keys("eientei_",
            "compass", "medicine", "stars", "bowl", "branch", "dragon", "swallow");
    public static final DeferredBlock<Block> SCARLET_SEAL = light("scarlet_seal");
    private static final Map<String, DeferredBlock<Block>> SCARLET_KEYS = keys("scarlet_",
            "pendulum", "elements", "gear", "mist", "mirror");

    public static final DeferredBlock<Block> WHEEL = light("inverse_rain_wheel");
    public static final DeferredBlock<Block> BRIDGE = light("inverse_rain_bridge");
    public static final DeferredBlock<Block> LENS = light("inverse_rain_lens");
    public static final DeferredBlock<Block> ARCHIVE = light("inverse_rain_archive");
    public static final DeferredBlock<Block> FLOWER = light("inverse_rain_flower");
    public static final DeferredBlock<Block> RETURN = light("inverse_rain_return");
    public static final DeferredBlock<Block> FLOAT = light("inverse_rain_float");
    public static final DeferredBlock<Block> MARK = light("inverse_rain_mark");
    public static final DeferredBlock<Block> TRACK = solid("inverse_rain_track");
    public static final DeferredBlock<Block> SIGNAL = light("inverse_rain_signal");
    public static final DeferredBlock<Block> ECHO = light("inverse_rain_echo");
    public static final DeferredBlock<Block> VEIN = solid("inverse_rain_vein");
    public static final DeferredBlock<Block> GILL = light("inverse_rain_gill");
    public static final DeferredBlock<Block> CAP = solid("inverse_rain_cap");
    public static final DeferredBlock<StairBlock> STEPS = add(ModBlocks.BLOCKS.registerBlock("inverse_rain_steps",
            p -> new StairBlock(CAP.get().defaultBlockState(), p), LandmarkBlocks.solid(SoundType.STONE)));

    private MechanismBlocks() {}

    static void register() {
        light("eientei_clue");
        light("eientei_ears");
        light("eientei_robe");
        light("scarlet_clue");
        solid("scarlet_cog");
        light("scarlet_beam");
        light("scarlet_gap");
        light("forest_watermark");
        light("forest_emitter");
        light("forest_guard_seal");
        light("inverse_rain_rest");
        light("inverse_rain_sentry");
    }

    private static <B extends Block> DeferredBlock<B> add(DeferredBlock<B> block) {
        BLOCKS.put(block.getId(), block);
        return block;
    }

    private static DeferredBlock<Block> light(String name) {
        return add(ModBlocks.BLOCKS.registerBlock(name, Block::new,
                LandmarkBlocks.solid(SoundType.GLASS).lightLevel(state -> 15)));
    }

    private static DeferredBlock<Block> solid(String name) {
        return add(ModBlocks.BLOCKS.registerBlock(name, Block::new, LandmarkBlocks.solid(SoundType.STONE)));
    }

    private static Map<String, DeferredBlock<Block>> keys(String prefix, String... puzzles) {
        var result = new HashMap<String, DeferredBlock<Block>>();
        for (String puzzle : puzzles) result.put(puzzle, light(prefix + puzzle));
        return Map.copyOf(result);
    }

    public static Block eienteiKey(String puzzle) { return EIENTEI_KEYS.get(puzzle).get(); }
    public static Block scarletKey(String puzzle) { return SCARLET_KEYS.get(puzzle).get(); }

    public static boolean contains(BlockState state) {
        return BLOCKS.containsKey(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    public static Block[] all() {
        return BLOCKS.values().stream().map(DeferredBlock::get).toArray(Block[]::new);
    }
}
