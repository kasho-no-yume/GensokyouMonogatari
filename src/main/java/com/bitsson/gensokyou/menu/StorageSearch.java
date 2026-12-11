package com.bitsson.gensokyou.menu;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import java.util.Locale;
import java.util.Set;

/** Client translations only select visible entries; all inventory access stays on the server. */
public final class StorageSearch {
    /** Per-menu bounded staging; no page or inventory changes until the final batch arrives. */
    public static final class Batches {
        private String query;
        private final java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();

        public java.util.List<String> accept(com.bitsson.gensokyou.network.CrystalStorageNavPayload payload) {
            int batch = payload.searchBatch();
            if (batch == com.bitsson.gensokyou.network.CrystalStorageNavPayload.REPLACE) {
                query = null; keys.clear(); return payload.translationKeys();
            }
            if (batch == com.bitsson.gensokyou.network.CrystalStorageNavPayload.BEGIN) {
                query = payload.query(); keys.clear();
            } else if ((batch != com.bitsson.gensokyou.network.CrystalStorageNavPayload.APPEND
                    && batch != com.bitsson.gensokyou.network.CrystalStorageNavPayload.FINISH)
                    || !payload.query().equals(query)) return null;
            keys.addAll(payload.translationKeys());
            if (keys.size() > 8192) { query = null; keys.clear(); return null; }
            if (batch != com.bitsson.gensokyou.network.CrystalStorageNavPayload.FINISH) return null;
            var result = java.util.List.copyOf(keys); query = null; keys.clear(); return result;
        }
    }

    public static boolean matches(ItemStack stack, String query, Set<String> translationKeys) {
        return query.isEmpty() || stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains(query)
                || matches(stack.getHoverName(), translationKeys);
    }

    private static boolean matches(Component name, Set<String> keys) {
        if (name.getContents() instanceof TranslatableContents translated) {
            if (keys.contains(translated.getKey())) return true;
            for (Object argument : translated.getArgs())
                if (argument instanceof Component component && matches(component, keys)) return true;
        }
        return name.getSiblings().stream().anyMatch(sibling -> matches(sibling, keys));
    }

    private StorageSearch() {}
}
