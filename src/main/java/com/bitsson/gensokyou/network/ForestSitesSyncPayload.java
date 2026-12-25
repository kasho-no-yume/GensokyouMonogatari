package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.network.HumanVillageLayoutSyncPayload.InstanceEntry;
import com.bitsson.gensokyou.worldgen.forest.ForestSiteManifest;
import com.bitsson.gensokyou.worldgen.forest.ForestSitePlan;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;

/** Reuse the existing bounded GLC3 instance wire format; only three whole-site descriptors are sent. */
public record ForestSitesSyncPayload(List<InstanceEntry> instances) implements CustomPacketPayload {
    public static final Type<ForestSitesSyncPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("gensokyou", "forest_sites"));
    public static final StreamCodec<FriendlyByteBuf, ForestSitesSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override public ForestSitesSyncPayload decode(FriendlyByteBuf buf) {
            return new ForestSitesSyncPayload(HumanVillageLayoutSyncPayload.STREAM_CODEC.decode(buf).instances());
        }
        @Override public void encode(FriendlyByteBuf buf, ForestSitesSyncPayload value) {
            HumanVillageLayoutSyncPayload.STREAM_CODEC.encode(buf, new HumanVillageLayoutSyncPayload(value.instances));
        }
    };
    public ForestSitesSyncPayload {
        instances = List.copyOf(instances);
        if (instances.size() > 3) throw new IllegalArgumentException("Too many forest site descriptors");
        var ids = new HashSet<String>();
        for (var e : instances) {
            var key = e.templateId();
            if (!key.getNamespace().equals("gensokyou") || !key.getPath().startsWith("forest/"))
                throw new IllegalArgumentException("Invalid forest color key");
            boolean inverseRain = key.equals(ForestSiteManifest.INVERSE_RAIN_COLORS);
            String id = inverseRain ? "tree" : key.getPath().substring("forest/".length());
            var b = ForestSiteManifest.INVERSE_RAIN_BOUNDS;
            if (inverseRain && (e.sizeX() != b.sizeX() || e.sizeY() != b.sizeY() || e.sizeZ() != b.sizeZ()))
                throw new IllegalArgumentException("Incorrect inverse rain color bounds");
            if (!ForestSiteManifest.IDS.contains(id) || !ids.add(id) || e.rotationOrdinal() != 0 || e.paletteThemeId() != -1)
                throw new IllegalArgumentException("Invalid forest site descriptor");
        }
    }
    public static ForestSitesSyncPayload of(List<ForestSitePlan.Placement> sites) {
        return new ForestSitesSyncPayload(sites.stream().map(p -> new InstanceEntry(
                p.site().colorKey(),
                p.minX(), p.minY(), p.minZ(), p.site().bounds().sizeX(), p.site().bounds().sizeY(), p.site().bounds().sizeZ(),
                (byte) 0, (byte) -1)).toList());
    }
    public Optional<BlockPos> inverseRainOrigin() {
        var b = ForestSiteManifest.INVERSE_RAIN_BOUNDS;
        return instances.stream().filter(e -> e.templateId().equals(ForestSiteManifest.INVERSE_RAIN_COLORS))
                .map(e -> new BlockPos(e.minX() - b.minX(), e.minY() - b.minY(), e.minZ() - b.minZ())).findFirst();
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
