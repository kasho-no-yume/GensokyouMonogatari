package com.bitsson.gensokyou.worldgen.forest.dungeon;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Isolated registries so parallel landmark/telescope work does not share registry edits. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class TreeDungeonBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Gensokyou.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(BuiltInRegistries.BLOCK_ENTITY_TYPE, Gensokyou.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, Gensokyou.MODID);

    public static final DeferredBlock<TreeCacheBlock> MAIN_REWARD = BLOCKS.registerBlock("forest_main_reward", p -> new TreeCacheBlock(p, true), properties());
    public static final DeferredBlock<TreeWaterDialBlock> WATER_DIAL = BLOCKS.registerBlock("forest_water_dial", TreeWaterDialBlock::new, properties());
    public static final DeferredBlock<TreeCacheBlock> SIDE_REWARD = BLOCKS.registerBlock("forest_side_reward", p -> new TreeCacheBlock(p, false), properties());
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TreeCacheBlockEntity>> CACHE_ENTITY = BLOCK_ENTITIES.register("forest_tree_cache",
            () -> new BlockEntityType<>(TreeCacheBlockEntity::new, java.util.Set.of(MAIN_REWARD.get(), SIDE_REWARD.get()), null));
    public static final DeferredHolder<EntityType<?>, EntityType<TreeGuardEntity>> GUARD = ENTITIES.register("forest_tree_guard",
            () -> EntityType.Builder.of(TreeGuardEntity::new, MobCategory.MONSTER).sized(.6F, 1.2F)
                    .clientTrackingRange(10).build("gensokyou:forest_tree_guard"));

    private TreeDungeonBlocks() {}

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        BLOCK_ENTITIES.register(bus);
        ENTITIES.register(bus);
    }

    @SubscribeEvent
    public static void attributes(EntityAttributeCreationEvent event) {
        event.put(GUARD.get(), TreeGuardEntity.createAttributes().build());
    }

    private static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.of().strength(-1, 3_600_000).sound(SoundType.STONE)
                .pushReaction(PushReaction.BLOCK).noLootTable();
    }
}
