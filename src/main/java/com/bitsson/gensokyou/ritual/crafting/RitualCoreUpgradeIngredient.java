package com.bitsson.gensokyou.ritual.crafting;

import com.bitsson.gensokyou.registry.ModWorkbenchRecipes;
import com.bitsson.gensokyou.ritual.migration.RitualCoreUpgrade;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.mojang.serialization.MapCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;
import net.neoforged.neoforge.common.crafting.IngredientType;

import java.util.stream.Stream;

/** Match the predecessor's identity while retaining its existing item and world-ledger state. */
public record RitualCoreUpgradeIngredient(ResourceLocation layout) implements ICustomIngredient {
    public static final MapCodec<RitualCoreUpgradeIngredient> CODEC = ResourceLocation.CODEC.fieldOf("layout")
            .xmap(RitualCoreUpgradeIngredient::new, RitualCoreUpgradeIngredient::layout);

    @Override public boolean test(ItemStack stack) {
        var expected = ModelRitualLayout.byId(layout.toString());
        return expected != null && RitualCoreUpgrade.carriedLayout(stack) == expected;
    }
    @Override public Stream<ItemStack> getItems() {
        var expected = ModelRitualLayout.byId(layout.toString());
        return expected == null ? Stream.empty() : Stream.of(expected.coreStack());
    }
    @Override public boolean isSimple() { return false; }
    @Override public IngredientType<?> getType() { return ModWorkbenchRecipes.CORE_UPGRADE.get(); }
}
