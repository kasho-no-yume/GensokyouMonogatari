package com.bitsson.gensokyou.event;

import com.bitsson.gensokyou.item.DollInventory;
import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DollInventoryReturnPlanTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.ensureStarted();
    }

    @Test
    void transfersBackpackAndBothHandsAndClearsOnlyMovedContents() {
        DollInventory doll = DollInventory.EMPTY;
        for (int slot = 0; slot < DollInventory.BACKPACK_SIZE; slot++) {
            doll = doll.with(slot, new ItemStack(Items.STONE));
        }
        doll = doll.with(0, new ItemStack(Items.STONE, 12))
                .with(8, new ItemStack(Items.TORCH, 3))
                .with(DollInventory.MAIN_HAND_SLOT, new ItemStack(Items.IRON_SWORD))
                .with(DollInventory.OFF_HAND_SLOT, new ItemStack(Items.SHIELD));

        DollInventoryReturnPlan result = DollInventoryReturnPlan.create(doll, emptyPlayerInventory());

        assertEquals(24, result.movedCount());
        for (int slot = 0; slot < DollInventory.SLOT_COUNT; slot++) {
            assertTrue(result.dollInventory().get(slot).isEmpty());
        }
        assertTrue(result.dollInventory().get(DollInventory.MAIN_HAND_SLOT).isEmpty());
        assertTrue(result.dollInventory().get(DollInventory.OFF_HAND_SLOT).isEmpty());
        assertEquals(19, count(result.playerInventory(), Items.STONE));
        assertEquals(3, count(result.playerInventory(), Items.TORCH));
        assertEquals(1, count(result.playerInventory(), Items.IRON_SWORD));
        assertEquals(1, count(result.playerInventory(), Items.SHIELD));
    }

    @Test
    void fillsAvailableCapacityAndLeavesOverflowOnTheDoll() {
        ArrayList<ItemStack> player = fullInventory();
        player.set(0, new ItemStack(Items.DIAMOND, 63));
        DollInventory doll = DollInventory.EMPTY.with(0, new ItemStack(Items.DIAMOND, 3));

        DollInventoryReturnPlan result = DollInventoryReturnPlan.create(doll, player);

        assertEquals(1, result.movedCount());
        assertEquals(64, result.playerInventory().get(0).getCount());
        assertEquals(2, result.dollInventory().get(0).getCount());
        assertEquals(66, result.dollInventory().get(0).getCount()
                + count(result.playerInventory(), Items.DIAMOND));
    }

    @Test
    void incompatibleComponentsDoNotMergeAndFullInventoryKeepsAllContents() {
        ArrayList<ItemStack> player = fullInventory();
        ItemStack namedDiamond = new ItemStack(Items.DIAMOND, 63);
        namedDiamond.set(DataComponents.CUSTOM_NAME, Component.literal("reserved"));
        player.set(0, namedDiamond);
        DollInventory doll = DollInventory.EMPTY.with(0, new ItemStack(Items.DIAMOND));

        DollInventoryReturnPlan result = DollInventoryReturnPlan.create(doll, player);

        assertEquals(0, result.movedCount());
        assertEquals(1, result.dollInventory().get(0).getCount());
        assertEquals(63, result.playerInventory().get(0).getCount());
    }

    private static ArrayList<ItemStack> emptyPlayerInventory() {
        return new ArrayList<>(Collections.nCopies(36, ItemStack.EMPTY));
    }

    private static ArrayList<ItemStack> fullInventory() {
        ArrayList<ItemStack> result = emptyPlayerInventory();
        for (int i = 0; i < result.size(); i++) result.set(i, new ItemStack(Items.STONE, 64));
        return result;
    }

    private static int count(java.util.List<ItemStack> inventory, net.minecraft.world.item.Item item) {
        return inventory.stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }
}
