package com.bitsson.gensokyou.ritual.crafting;

import com.bitsson.gensokyou.registry.ModDataComponents;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.registry.ModWorkbenchRecipes;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.ritual.migration.RitualCoreUpgrade;
import net.minecraft.server.level.ServerLevel;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

/** The same ordered recipe, with one item per cell, drives the server, menu, JEI and book. */
public final class RitualWorkbenchRecipe implements Recipe<RecipeInput> {
    public static final int INPUTS = 81;
    public record Cell(int slot, int material, int count) {
        public static final Codec<Cell> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 80).fieldOf("slot").forGetter(Cell::slot),
                Codec.intRange(0, 80).fieldOf("material").forGetter(Cell::material),
                Codec.intRange(1, 1).fieldOf("count").forGetter(Cell::count)).apply(i, Cell::new));
    }

    private final ResourceLocation ritual;
    private final int tier;
    private final int gate;
    private final List<Ingredient> materials;
    private final List<Cell> cells;
    private final ItemStack result;

    public RitualWorkbenchRecipe(ResourceLocation ritual, int tier, int gate,
                                 List<Ingredient> materials, List<Cell> cells, ItemStack result) {
        if (tier < 0 || tier > 5 || gate < tier || gate > 5)
            throw new IllegalArgumentException("Unsupported ritual progression: " + ritual + "/" + tier + "/" + gate);
        if (materials.isEmpty() || materials.size() > INPUTS || cells.isEmpty() || cells.size() > INPUTS)
            throw new IllegalArgumentException("Workbench recipes need 1..81 materials/cells");
        var slots = new HashSet<Integer>();
        var used = new HashSet<Integer>();
        for (Cell cell : cells) {
            if (cell.slot < 0 || cell.slot >= INPUTS || !slots.add(cell.slot)
                    || cell.material < 0 || cell.material >= materials.size() || cell.count != 1)
                throw new IllegalArgumentException("Invalid/duplicate workbench cell: " + cell);
            used.add(cell.material);
        }
        if (used.size() != materials.size() || materials.stream().anyMatch(Ingredient::isEmpty))
            throw new IllegalArgumentException("Empty or unused workbench material");
        var layoutId = result.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get());
        var layout = layoutId == null ? null : ModelRitualLayout.byId(layoutId.toString());
        if (!result.is(ModItems.MODEL_RITUAL_CORE.get()) || result.getCount() != 1 || layout == null
                || !layout.pattern().equals(ritual) || layout.level() != tier
                || !ItemStack.isSameItemSameComponents(result, layout.coreStack()))
            throw new IllegalArgumentException("Output must be the correct fresh ritual/tier core: " + ritual + "/" + tier);
        boolean upgrade = false;
        for (Cell cell : cells) {
            if (!(materials.get(cell.material).getCustomIngredient() instanceof RitualCoreUpgradeIngredient core)) continue;
            var predecessor = ModelRitualLayout.byId(core.layout().toString());
            var expected = ModelRitualLayout.all().stream().filter(l -> l.pattern().equals(ritual) && l.level() < tier)
                    .max(Comparator.comparingInt(ModelRitualLayout::level)).orElse(null);
            if (upgrade || cell.slot != 40 || predecessor == null || predecessor != expected)
                throw new IllegalArgumentException("Upgrade needs one central predecessor of the same ritual");
            upgrade = true;
        }
        this.ritual = ritual;
        this.tier = tier;
        this.gate = gate;
        this.materials = List.copyOf(materials);
        this.cells = cells.stream().sorted(Comparator.comparingInt(Cell::slot)).toList();
        this.result = result.copy();
    }

    public ResourceLocation ritual() { return ritual; }
    public int tier() { return tier; }
    public int gate() { return gate; }
    public List<Ingredient> materials() { return materials; }
    public List<Cell> cells() { return cells; }
    public List<Cell> cells(int material) { return cells.stream().filter(c -> c.material == material).toList(); }
    public ItemStack output() { return result.copy(); }
    public Ingredient ingredient(Cell cell) { return materials.get(cell.material); }
    /** Counted, component-preserving alternatives shared by JEI and the guidebook. */
    public List<ItemStack> displayStacks(Cell cell) {
        return java.util.Arrays.stream(ingredient(cell).getItems()).map(stack -> stack.copyWithCount(cell.count)).toList();
    }

    @Override public boolean matches(RecipeInput input, Level level) {
        if (input.size() < INPUTS) return false;
        for (Cell cell : cells) {
            ItemStack stack = input.getItem(cell.slot);
            if (!ingredient(cell).test(stack) || stack.getCount() < cell.count) return false;
            if (ingredient(cell).getCustomIngredient() instanceof RitualCoreUpgradeIngredient
                    && stack.has(ModDataComponents.RITUAL_MIGRATION.get()) && level instanceof ServerLevel server
                    && !RitualCoreUpgrade.available(server, stack)) return false;
        }
        return true;
    }
    @Override public ItemStack assemble(RecipeInput input, HolderLookup.Provider registries) {
        for (Cell cell : cells) {
            if (!(ingredient(cell).getCustomIngredient() instanceof RitualCoreUpgradeIngredient)) continue;
            ItemStack source = input.getItem(cell.slot);
            if (!ingredient(cell).test(source)) return ItemStack.EMPTY;
            ItemStack upgraded = source.has(ModDataComponents.RITUAL_MIGRATION.get()) ? source.copyWithCount(1) : output();
            upgraded.applyComponents(source.getComponentsPatch());
            upgraded.set(ModDataComponents.MODEL_RITUAL_LAYOUT.get(), result.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get()));
            return upgraded;
        }
        return output();
    }
    @Override public ItemStack getResultItem(HolderLookup.Provider registries) { return output(); }
    @Override public boolean canCraftInDimensions(int width, int height) { return width >= 9 && height >= 9; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean isIncomplete() {
        return materials.stream().anyMatch(Ingredient::hasNoItems)
                || cells.stream().anyMatch(c -> java.util.Arrays.stream(ingredient(c).getItems())
                .noneMatch(stack -> stack.getMaxStackSize() >= c.count));
    }
    @Override public NonNullList<Ingredient> getIngredients() {
        var ingredients = NonNullList.withSize(INPUTS, Ingredient.EMPTY);
        for (Cell cell : cells) ingredients.set(cell.slot, ingredient(cell));
        return ingredients;
    }
    @Override public RecipeSerializer<?> getSerializer() { return ModWorkbenchRecipes.SERIALIZER.get(); }
    @Override public RecipeType<?> getType() { return ModWorkbenchRecipes.TYPE.get(); }

    public static final class Serializer implements RecipeSerializer<RitualWorkbenchRecipe> {
        private static final MapCodec<RitualWorkbenchRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.fieldOf("ritual").forGetter(RitualWorkbenchRecipe::ritual),
                Codec.intRange(0, 5).fieldOf("tier").forGetter(RitualWorkbenchRecipe::tier),
                Codec.intRange(0, 5).fieldOf("gate").forGetter(RitualWorkbenchRecipe::gate),
                Ingredient.CODEC_NONEMPTY.listOf().fieldOf("materials").forGetter(RitualWorkbenchRecipe::materials),
                Cell.CODEC.listOf().fieldOf("cells").forGetter(RitualWorkbenchRecipe::cells),
                ItemStack.STRICT_CODEC.fieldOf("result").forGetter(RitualWorkbenchRecipe::output)
        ).apply(i, RitualWorkbenchRecipe::new));
        private static final StreamCodec<RegistryFriendlyByteBuf, RitualWorkbenchRecipe> STREAM = StreamCodec.of(
                (buf, recipe) -> {
                    buf.writeResourceLocation(recipe.ritual); buf.writeVarInt(recipe.tier); buf.writeVarInt(recipe.gate);
                    buf.writeVarInt(recipe.materials.size());
                    for (Ingredient ingredient : recipe.materials) Ingredient.CONTENTS_STREAM_CODEC.encode(buf, ingredient);
                    buf.writeVarInt(recipe.cells.size());
                    for (Cell cell : recipe.cells) { buf.writeVarInt(cell.slot); buf.writeVarInt(cell.material); buf.writeVarInt(cell.count); }
                    ItemStack.STREAM_CODEC.encode(buf, recipe.result);
                }, buf -> {
                    var ritual = buf.readResourceLocation(); int tier = buf.readVarInt(), gate = buf.readVarInt();
                    int size = bounded(buf.readVarInt());
                    var materials = new ArrayList<Ingredient>(size);
                    for (int n = 0; n < size; n++) materials.add(Ingredient.CONTENTS_STREAM_CODEC.decode(buf));
                    size = bounded(buf.readVarInt());
                    var cells = new ArrayList<Cell>(size);
                    for (int n = 0; n < size; n++) cells.add(new Cell(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
                    return new RitualWorkbenchRecipe(ritual, tier, gate, materials, cells, ItemStack.STREAM_CODEC.decode(buf));
                });
        private static int bounded(int size) {
            if (size < 1 || size > INPUTS) throw new IllegalArgumentException("Invalid workbench recipe size: " + size);
            return size;
        }
        @Override public MapCodec<RitualWorkbenchRecipe> codec() { return CODEC; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, RitualWorkbenchRecipe> streamCodec() { return STREAM; }
    }
}
