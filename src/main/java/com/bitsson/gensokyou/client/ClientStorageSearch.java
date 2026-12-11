package com.bitsson.gensokyou.client;

import net.minecraft.locale.Language;
import net.neoforged.neoforge.network.PacketDistributor;
import com.bitsson.gensokyou.network.CrystalStorageNavPayload;
import java.util.List;
import java.util.Locale;

/** Resolve search text against the actual client language and resource packs, without syncing inventories. */
public final class ClientStorageSearch {
    private static Language language;
    private static String query = "";
    private static List<String> matches = List.of();

    public static List<String> translationKeys(String text) {
        var current = Language.getInstance();
        String normalized = text.toLowerCase(Locale.ROOT);
        if (current != language || !normalized.equals(query)) {
            language = current;
            query = normalized;
            matches = normalized.isEmpty() ? List.of() : current.getLanguageData().entrySet().stream()
                    .filter(e -> e.getKey().length() <= 256 && e.getValue().toLowerCase(Locale.ROOT).contains(normalized))
                    .map(java.util.Map.Entry::getKey).sorted().limit(8192).toList();
        }
        return matches;
    }

    /** Fit the C2S custom-payload limit even for broad one-character searches. */
    public static void send(int containerId, String query, int scrollDelta, int sortMode) {
        var keys = translationKeys(query);
        var batch = new java.util.ArrayList<String>();
        int bytes = 0;
        boolean first = true;
        for (String key : keys) {
            int size = key.getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 3;
            if (bytes + size > 24_000) {
                PacketDistributor.sendToServer(new CrystalStorageNavPayload(containerId, query, 0, -1,
                        batch, first ? CrystalStorageNavPayload.BEGIN : CrystalStorageNavPayload.APPEND));
                first = false; batch = new java.util.ArrayList<>(); bytes = 0;
            }
            batch.add(key); bytes += size;
        }
        PacketDistributor.sendToServer(new CrystalStorageNavPayload(containerId, query, scrollDelta, sortMode,
                batch, first ? CrystalStorageNavPayload.REPLACE : CrystalStorageNavPayload.FINISH));
    }

    private ClientStorageSearch() {}
}
