package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DollTransferTest {
    @BeforeAll static void bootstrap() { MinecraftTestBootstrap.ensureStarted(); }

    @Test void lastDiamondCannotBeClaimedTwice() {
        var chest = new SimpleContainer(new ItemStack(Items.DIAMOND));
        var first = new SimpleContainer(9);
        var second = new SimpleContainer(9);
        assertTrue(DollTransfer.move(chest, 1, first, 9, s -> s.is(Items.DIAMOND), 1));
        assertFalse(DollTransfer.move(chest, 1, second, 9, s -> s.is(Items.DIAMOND), 1));
        assertTrue(second.isEmpty());
        assertEquals(1, first.countItem(Items.DIAMOND));
    }

    @Test void differentComponentsAndHandsAreNotOverflowSpace() {
        var tagged = new ItemStack(Items.DIAMOND, 2);
        tagged.set(DataComponents.CUSTOM_NAME, Component.literal("reserved"));
        var chest = new SimpleContainer(tagged);
        var doll = new SimpleContainer(11);
        for (int i = 0; i < 8; i++) doll.setItem(i, new ItemStack(Items.STONE, 64));
        doll.setItem(8, new ItemStack(Items.DIAMOND, 63));
        assertFalse(DollTransfer.move(chest, 1, doll, 9, s -> true, 2));
        assertEquals(2, chest.getItem(0).getCount());
        assertEquals(63, doll.getItem(8).getCount());
        assertTrue(doll.getItem(9).isEmpty());
    }
}
