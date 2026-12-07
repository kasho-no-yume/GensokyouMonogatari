package com.bitsson.gensokyou.menu;

import com.bitsson.gensokyou.block.entity.RitualCraftingWorkbenchBlockEntity;
import com.bitsson.gensokyou.event.GuideTierProgress;
import com.bitsson.gensokyou.registry.ModMenus;
import com.bitsson.gensokyou.registry.ModWorkbenchRecipes;
import com.bitsson.gensokyou.spirit.ModAttachments;
import com.bitsson.gensokyou.ritual.crafting.RitualWorkbenchRecipe;
import com.bitsson.gensokyou.ritual.crafting.WorkbenchInventory;
import com.bitsson.gensokyou.ritual.crafting.WorkbenchTransactions;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.items.SlotItemHandler;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

public final class RitualCraftingWorkbenchMenu extends AbstractContainerMenu {
    public static final int WIDTH = 454, HEIGHT = 264, GRID_X = 138, GRID_Y = 8;
    public static final int RESULT_X = 374, RESULT_Y = 211;
    public static final int SELECT = -1, CRAFT = -2;
    private final BlockPos pos;
    private final Inventory backpack;
    private final RitualCraftingWorkbenchBlockEntity bench;
    private final WorkbenchInventory inventory;
    private final List<RecipeHolder<RitualWorkbenchRecipe>> recipes;
    private final DataSlot selected = DataSlot.standalone();
    private final DataSlot maxTier = DataSlot.standalone();

    public RitualCraftingWorkbenchMenu(int id, Inventory backpack, RegistryFriendlyByteBuf buf) {
        this(id, backpack, buf.readBlockPos());
    }
    public RitualCraftingWorkbenchMenu(int id, Inventory backpack, BlockPos pos) {
        super(ModMenus.RITUAL_CRAFTING_WORKBENCH.get(), id);
        this.pos = pos.immutable();
        this.backpack = backpack;
        this.bench = !backpack.player.level().isClientSide
                && backpack.player.level().getBlockEntity(pos) instanceof RitualCraftingWorkbenchBlockEntity b ? b : null;
        this.inventory = bench == null ? new WorkbenchInventory() : bench.inventory();
        this.recipes = list(backpack.player);
        selected.set(-1);
        addDataSlot(selected); addDataSlot(maxTier);
        updateProgress();
        for (int n = 0; n < 82; n++) {
            int x = n == 81 ? RESULT_X : GRID_X + n % 9 * 18;
            int y = n == 81 ? RESULT_Y : GRID_Y + n / 9 * 18;
            addSlot(new SlotItemHandler(inventory, n, x, y) {
                @Override public void setChanged() { if (bench != null) bench.setChanged(); }
            });
        }
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++)
                addSlot(new Slot(backpack, 9 + row * 9 + col, GRID_X + col * 18, 182 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(backpack, col, GRID_X + col * 18, 240));
        returnExcessInputs();
    }

    public static List<RecipeHolder<RitualWorkbenchRecipe>> list(Player player) {
        var list = player.level().getRecipeManager().getAllRecipesFor(ModWorkbenchRecipes.TYPE.get()).stream()
                .sorted(Comparator.comparing((RecipeHolder<RitualWorkbenchRecipe> h) -> h.value().ritual().toString())
                        .thenComparingInt(h -> h.value().tier()).thenComparing(h -> h.id().toString())).toList();
        // Duplicate ritual/tier entries are ambiguous; expose none of those entries.
        var seen = new HashSet<String>(); var duplicates = new HashSet<String>();
        for (var h : list) if (!seen.add(h.value().ritual() + "/" + h.value().tier())) duplicates.add(h.value().ritual() + "/" + h.value().tier());
        return list.stream().filter(h -> !duplicates.contains(h.value().ritual() + "/" + h.value().tier())).toList();
    }
    public List<RecipeHolder<RitualWorkbenchRecipe>> recipes() { return recipes; }
    public BlockPos workbenchPos() { return pos; }
    public List<RecipeHolder<RitualWorkbenchRecipe>> visibleRecipes() {
        return recipes.stream().filter(h -> h.value().gate() <= maxTier.get()).toList();
    }
    public RecipeHolder<RitualWorkbenchRecipe> selectedRecipe() {
        int n = selected.get();
        return n >= 0 && n < recipes.size() && recipes.get(n).value().gate() <= maxTier.get() ? recipes.get(n) : null;
    }
    public WorkbenchInventory inventory() { return inventory; }
    public List<ItemStack> inputs() {
        var stacks = new ArrayList<ItemStack>(81);
        for (int slot = 0; slot < 81; slot++) stacks.add(inventory.getStackInSlot(slot));
        return stacks;
    }
    public List<ItemStack> backpack() { return backpack.items; }
    public ItemStack previewOutput() {
        var selected = selectedRecipe();
        if (selected == null) return ItemStack.EMPTY;
        ItemStack assembled = selected.value().assemble(inventory, backpack.player.registryAccess());
        return assembled.isEmpty() ? selected.value().output() : assembled;
    }
    public boolean canCraft() {
        var selected = selectedRecipe();
        return selected != null && inventory.getStackInSlot(81).isEmpty()
                && selected.value().matches(inventory, backpack.player.level());
    }
    private void updateProgress() {
        if (!(backpack.player instanceof ServerPlayer player)) return;
        maxTier.set(GuideTierProgress.worldTier(player));
        if (selectedRecipe() == null) {
            selected.set(-1);
            String remembered = player.getData(ModAttachments.WORKBENCH_RECIPE.get());
            for (int n = 0; n < recipes.size(); n++) {
                var recipe = recipes.get(n);
                if (recipe.value().gate() > maxTier.get()) continue;
                if (selected.get() == -1) selected.set(n);
                if (recipe.id().toString().equals(remembered)) { selected.set(n); break; }
            }
        }
    }
    @Override public void broadcastChanges() { updateProgress(); super.broadcastChanges(); }

    /** Requests contain only a recipe ID and action; all definitions come from the server snapshot. */
    public boolean act(ServerPlayer player, ResourceLocation recipeId, int action) {
        if (player != backpack.player || player.containerMenu != this || !stillValid(player)) return false;
        var requested = recipes.stream().filter(h -> h.id().equals(recipeId)).findFirst().orElse(null);
        if (requested == null || requested.value().gate() > GuideTierProgress.worldTier(player)
                || player.level().getRecipeManager().byKey(recipeId).orElse(null) != requested) return false;
        if (action == SELECT) {
            player.setData(ModAttachments.WORKBENCH_RECIPE.get(), requested.id().toString());
            selected.set(recipes.indexOf(requested)); broadcastChanges(); return true;
        }
        if (selectedRecipe() != requested) return false;
        var recipe = requested.value();
        if (action == CRAFT) {
            if (!canCraft()) return false;
            ItemStack output = recipe.assemble(inventory, player.registryAccess());
            if (output.isEmpty()) return false;
            for (var cell : recipe.cells()) {
                ItemStack remainder = inventory.getStackInSlot(cell.slot()).copy(); remainder.shrink(cell.count());
                inventory.setStackInSlot(cell.slot(), remainder);
            }
            inventory.setStackInSlot(81, output);
        } else {
            var plan = WorkbenchTransactions.plan(recipe, action, inputs(), backpack.items);
            if (plan == null) return false;
            for (var cell : recipe.cells(action)) inventory.setStackInSlot(cell.slot(), plan.inputs().get(cell.slot()));
            for (int n = 0; n < 36; n++) backpack.setItem(n, plan.backpack().get(n));
            for (ItemStack stack : plan.overflow()) Containers.dropItemStack(player.level(),
                    pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, stack);
        }
        bench.setChanged(); backpack.setChanged(); broadcastChanges(); return true;
    }
    @Override public boolean stillValid(Player player) {
        return player.isAlive() && player.level().getBlockEntity(pos) instanceof RitualCraftingWorkbenchBlockEntity current
                && (bench == null || current == bench)
                && player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) <= 64;
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (player != backpack.player || index < 0 || index >= slots.size() || !stillValid(player)) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), original = stack.copy();
        updateProgress();
        if (index < 82 ? !moveItemStackTo(stack, 82, slots.size(), true) : !moveToRecipe(stack))
            return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }

    private boolean moveToRecipe(ItemStack stack) {
        var current = selectedRecipe();
        if (current == null || backpack.player.level().getRecipeManager().byKey(current.id()).orElse(null) != current)
            return false;
        boolean moved = false;
        for (var cell : current.value().cells()) {
            Slot target = slots.get(cell.slot());
            if (target.hasItem() || !target.mayPlace(stack) || !current.value().ingredient(cell).test(stack)) continue;
            target.setByPlayer(stack.split(1));
            moved = true;
            if (stack.isEmpty()) break;
        }
        return moved;
    }

    /** Preserve old saves: retain one item in each input and return the excess before the menu is synced. */
    private void returnExcessInputs() {
        if (bench == null) return;
        for (int n = 0; n < 81; n++) {
            ItemStack stack = inventory.getStackInSlot(n);
            if (stack.getCount() <= 1) continue;
            ItemStack excess = stack.copyWithCount(stack.getCount() - 1);
            inventory.setStackInSlot(n, stack.copyWithCount(1));
            moveItemStackTo(excess, 82, slots.size(), false);
            if (!excess.isEmpty()) Containers.dropItemStack(backpack.player.level(),
                    pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, excess);
        }
    }
}
