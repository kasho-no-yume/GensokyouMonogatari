package com.bitsson.gensokyou.registry;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.ritual.crafting.RitualWorkbenchRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModWorkbenchRecipes {
    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Gensokyou.MODID);
    public static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, Gensokyou.MODID);
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<RitualWorkbenchRecipe>> SERIALIZER =
            SERIALIZERS.register("ritual_workbench", RitualWorkbenchRecipe.Serializer::new);
    public static final DeferredHolder<RecipeType<?>, RecipeType<RitualWorkbenchRecipe>> TYPE =
            TYPES.register("ritual_workbench", () -> new RecipeType<>() {
                @Override public String toString() { return "gensokyou:ritual_workbench"; }
            });
    private ModWorkbenchRecipes() {}
}
