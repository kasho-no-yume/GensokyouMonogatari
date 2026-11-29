package com.bitsson.gensokyou.network;

import com.bitsson.gensokyou.network.HumanVillageLayoutSyncPayload.InstanceEntry;
import com.bitsson.gensokyou.worldgen.forest.ForestSiteManifest;
import com.bitsson.gensokyou.worldgen.forest.ForestSitePlan;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.List;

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
        var ids = new HashSet<ResourceLocation>();
        for (var e : instances) {
            if (!e.templateId().getNamespace().equals("gensokyou") || !e.templateId().getPath().startsWith("forest/")
                    || !ForestSiteManifest.IDS.contains(e.templateId().getPath().substring("forest/".length()))
                    || e.rotationOrdinal() != 0 || e.paletteThemeId() != -1 || !ids.add(e.templateId()))
                throw new IllegalArgumentException("Invalid forest site descriptor");
        }
    }
    public static ForestSitesSyncPayload of(List<ForestSitePlan.Placement> sites) {
        return new ForestSitesSyncPayload(sites.stream().map(p -> new InstanceEntry(
                ResourceLocation.fromNamespaceAndPath("gensokyou", "forest/" + p.site().id()),
                p.minX(), p.minY(), p.minZ(), p.site().bounds().sizeX(), p.site().bounds().sizeY(), p.site().bounds().sizeZ(),
                (byte) 0, (byte) -1)).toList());
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
