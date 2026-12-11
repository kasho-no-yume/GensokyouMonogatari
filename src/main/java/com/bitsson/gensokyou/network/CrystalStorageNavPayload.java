package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S：无尽藏晶界面的搜索 / 滚动 / 排序变更（sortMode 取绝对值，-1 = 不变）。 */
public record CrystalStorageNavPayload(int containerId, String query, int scrollDelta, int sortMode,
                                      java.util.List<String> translationKeys, int searchBatch)
        implements CustomPacketPayload {

    public static final int REPLACE = 0, BEGIN = 1, APPEND = 2, FINISH = 3;

    public CrystalStorageNavPayload { translationKeys = java.util.List.copyOf(translationKeys); }
    public CrystalStorageNavPayload(int containerId, String query, int scrollDelta, int sortMode) {
        this(containerId, query, scrollDelta, sortMode, java.util.List.of(), REPLACE);
    }

    public static final Type<CrystalStorageNavPayload> TYPE =
            new Type<>(Gensokyou.id("crystal_storage_nav"));

    public static final StreamCodec<FriendlyByteBuf, CrystalStorageNavPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, CrystalStorageNavPayload::containerId,
                    ByteBufCodecs.stringUtf8(64), CrystalStorageNavPayload::query,
                    ByteBufCodecs.VAR_INT, CrystalStorageNavPayload::scrollDelta,
                    ByteBufCodecs.VAR_INT, CrystalStorageNavPayload::sortMode,
                    ByteBufCodecs.stringUtf8(256).apply(ByteBufCodecs.list(8192)), CrystalStorageNavPayload::translationKeys,
                    ByteBufCodecs.VAR_INT, CrystalStorageNavPayload::searchBatch,
                    CrystalStorageNavPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
