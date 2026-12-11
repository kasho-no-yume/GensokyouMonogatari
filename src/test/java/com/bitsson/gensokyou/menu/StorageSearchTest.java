package com.bitsson.gensokyou.menu;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class StorageSearchTest {
    @BeforeAll static void bootstrap() { com.bitsson.gensokyou.support.MinecraftTestBootstrap.ensureStarted(); }

    @Test void chineseTranslationsAndNamedStacksWorkWithEnglishServerLanguage() {
        var diamond = new ItemStack(Items.DIAMOND);
        assertFalse(diamond.getHoverName().getString().contains("钻石"));
        assertTrue(StorageSearch.matches(diamond, "钻石", Set.of("item.minecraft.diamond")));
        assertFalse(StorageSearch.matches(new ItemStack(Items.IRON_INGOT), "钻石", Set.of("item.minecraft.diamond")));
        assertTrue(StorageSearch.matches(diamond, "diamond", Set.of()));
        diamond.set(DataComponents.CUSTOM_NAME, Component.literal("我的宝石"));
        assertTrue(StorageSearch.matches(diamond, "宝石", Set.of()));
        assertFalse(StorageSearch.matches(diamond, "钻石", Set.of("item.minecraft.diamond")));
        diamond.set(DataComponents.CUSTOM_NAME, Component.translatable("test.named", Component.translatable("item.minecraft.diamond")));
        assertTrue(StorageSearch.matches(diamond, "钻石", Set.of("item.minecraft.diamond")));
        assertTrue(StorageSearch.matches(diamond, "", Set.of()));
    }

    @Test void stagedSearchOnlyPublishesCompleteMatchingQueryAndFitsWireCodec() {
        var staged = new StorageSearch.Batches();
        var first = new com.bitsson.gensokyou.network.CrystalStorageNavPayload(1, "钻石", 0, -1,
                java.util.List.of("item.minecraft.diamond"), com.bitsson.gensokyou.network.CrystalStorageNavPayload.BEGIN);
        assertNull(staged.accept(first));
        var buffer = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            com.bitsson.gensokyou.network.CrystalStorageNavPayload.STREAM_CODEC.encode(buffer, first);
            assertEquals(first, com.bitsson.gensokyou.network.CrystalStorageNavPayload.STREAM_CODEC.decode(buffer));
        } finally { buffer.release(); }
        assertNull(staged.accept(new com.bitsson.gensokyou.network.CrystalStorageNavPayload(1, "别的搜索", 0, -1,
                java.util.List.of(), com.bitsson.gensokyou.network.CrystalStorageNavPayload.FINISH)));
        assertEquals(java.util.List.of("item.minecraft.diamond", "block.minecraft.diamond_block"),
                staged.accept(new com.bitsson.gensokyou.network.CrystalStorageNavPayload(1, "钻石", 0, -1,
                        java.util.List.of("block.minecraft.diamond_block"), com.bitsson.gensokyou.network.CrystalStorageNavPayload.FINISH)));
        assertNull(staged.accept(first));
        assertEquals(java.util.List.of(), staged.accept(new com.bitsson.gensokyou.network.CrystalStorageNavPayload(1, "", 0, -1)));
    }
}
