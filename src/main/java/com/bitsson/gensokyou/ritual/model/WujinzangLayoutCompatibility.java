package com.bitsson.gensokyou.ritual.model;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Keep published vault identities while separating visual envelopes from required air. */
final class WujinzangLayoutCompatibility {
    private static final Map<ResourceLocation, String> FINGERPRINTS = Map.of(
            ResourceLocation.parse("gensokyou:wujinzang_vault"), "9a51ad9dbe46d28ae2330447ee4afa4a059e4f52b2653cd1268398829f041abf",
            ResourceLocation.parse("gensokyou:wujinzang_vault_t1"), "f5ecc1018c50bc36df846d8f8cf72b8e2dfdb1b2818aefc8c6c48cdd4f5f43ed",
            ResourceLocation.parse("gensokyou:wujinzang_vault_t2"), "9c4880efe281080c49e2e1ac9eb23c953363779f405cf2ce97a048e7d0547a2e",
            ResourceLocation.parse("gensokyou:wujinzang_vault_t3"), "21d5714f2ac5a2821f7b361013da0cef5cf64bee5df215758243e95f1fd5cfb6",
            ResourceLocation.parse("gensokyou:wujinzang_vault_t4"), "8699640e731be1b43ef6510c5d0a6e69dc7156fe1263e4b16b016ad7361babf4",
            ResourceLocation.parse("gensokyou:wujinzang_vault_t5"), "e1a84597b395c02db5d3cde8837cd14a9c51051f649b2c9c2fd5f16770441584");

    static void correctClearance(ResourceLocation id, int version, String fingerprint,
                                 List<ModelRitualLayout.Slot> slots, Set<BlockPos> clearance) {
        if (version != 1 || !fingerprint.equals(FINGERPRINTS.get(id))) return;
        // Floors, stairs, railings and pedestals already occupy their physical cells.
        // The remaining historical AIR targets are visual AABBs, except for each
        // real crystal host and its headroom. Decorations may overlap terrain.
        Set<BlockPos> crystalSpace = new HashSet<>();
        for (var slot : slots) {
            crystalSpace.add(slot.cell().above());
            crystalSpace.add(slot.cell().above(2));
        }
        clearance.retainAll(crystalSpace);
    }

    private WujinzangLayoutCompatibility() {}
}
