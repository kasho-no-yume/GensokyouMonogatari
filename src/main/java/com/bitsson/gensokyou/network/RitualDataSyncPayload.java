package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.ritual.RitualLootLoader;
import com.bitsson.gensokyou.ritual.RitualRecipeLoader;
import com.bitsson.gensokyou.ritual.RitualSmeltRuleLoader;
import com.bitsson.gensokyou.ritual.brew.RitualBrewRuleLoader;
import com.bitsson.gensokyou.ritual.WatatsumiSpecialLootLoader;
import com.bitsson.gensokyou.ritual.TsukumogamiFuelLoader;
import com.google.gson.JsonObject;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * S2C 全量仪式数据快照（guide-book 方案 B）。
 * 登录与 datapack 重载时下发配方、冶炼、炼药、战利品、特产与燃料数据。
 * 模型布局由客户端和服务端各自加载静态资源；业务快照以 GZIP 压缩传输。
 *
 * <p>业务数据走这条路：{@code AddReloadListenerEvent} 只在逻辑服务端触发，
 * 专用客户端不加载这些 reload listener，直接读 loader 在联机上恒为空。
 */
public record RitualDataSyncPayload(byte[] data) implements CustomPacketPayload {

    public static final Type<RitualDataSyncPayload> TYPE =
            new Type<>(Gensokyou.id("ritual_data_sync"));

    public static final StreamCodec<FriendlyByteBuf, RitualDataSyncPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.byteArray(1_048_576), RitualDataSyncPayload::data,
                    RitualDataSyncPayload::new);

    /** 服务端组装：六类数据以 id → 原始 JSON 对象打包并 GZIP。 */
    public static RitualDataSyncPayload snapshot() {
        JsonObject recipes = new JsonObject();
        RitualRecipeLoader.rawAll().forEach((id, json) -> recipes.add(id.toString(), json));
        JsonObject smeltRules = new JsonObject();
        RitualSmeltRuleLoader.rawAll().forEach((id, json) -> smeltRules.add(id.toString(), json));
        JsonObject lootTables = new JsonObject();
        RitualLootLoader.rawAll().forEach((id, json) -> lootTables.add(id.toString(), json));
        JsonObject brewRules = new JsonObject();
        RitualBrewRuleLoader.rawAll().forEach((id, json) -> brewRules.add(id.toString(), json));
        JsonObject root = new JsonObject();
        root.add("recipes", recipes);
        root.add("smelt_rules", smeltRules);
        root.add("ritual_loot", lootTables);
        // 炼药试剂映射：客户端据此现算三个阶的产物图标（变换内核世界无关，客户端可独立跑）
        root.add("brew_rules", brewRules);
        JsonObject special = WatatsumiSpecialLootLoader.rawAll();
        if (special != null) {
            // 单表 loader：形态为单个对象而非 id→对象 map
            root.add("ritual_special", special);
        }
        JsonObject fuel = TsukumogamiFuelLoader.rawAll();
        if (fuel != null) {
            root.add("tsukumogami_fuel", fuel);
        }
        return new RitualDataSyncPayload(compress(root.toString()));
    }

    /** 解压为 JSON 字符串（客户端重建缓存用）。 */
    public String json() {
        return decompress(data);
    }

    private static byte[] compress(String value) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
                gzip.write(value.getBytes(StandardCharsets.UTF_8));
            }
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to compress ritual data snapshot", e);
        }
    }

    private static String decompress(byte[] value) {
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(value))) {
            return new String(gzip.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to decompress ritual data snapshot", e);
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
