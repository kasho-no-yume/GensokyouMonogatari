package com.bitsson.gensokyou.ritual.ferry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** World-wide directory. Chunk unload is not a station closure. */
public final class FerryData extends SavedData {
    public record Station(GlobalPos location, int tier, String name) {}

    private final Map<GlobalPos, Station> stations = new LinkedHashMap<>();
    private final Map<UUID, GlobalPos> origins = new HashMap<>();

    public static FerryData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                new Factory<>(FerryData::new, FerryData::load), "gensokyou_sukima_ferry");
    }

    public void publish(Station station) {
        if (!station.equals(stations.put(station.location(), station))) setDirty();
    }

    public void remove(GlobalPos location) {
        if (stations.remove(location) != null) setDirty();
    }

    public Station station(GlobalPos location) { return stations.get(location); }

    public List<Station> destinations(GlobalPos source, int tier) {
        return stations.values().stream().filter(s -> !s.location().equals(source))
                .filter(s -> source.dimension().equals(s.location().dimension()) || tier == 4 && s.tier() == 4)
                .sorted(Comparator.comparingDouble(s -> source.dimension().equals(s.location().dimension())
                        ? source.pos().distSqr(s.location().pos()) : Double.POSITIVE_INFINITY))
                .toList();
    }

    public GlobalPos origin(UUID player) { return origins.get(player); }

    public void remember(UUID player, GlobalPos origin) {
        origins.put(player, origin);
        setDirty();
    }

    public void forget(UUID player) {
        if (origins.remove(player) != null) setDirty();
    }

    private static CompoundTag write(GlobalPos location) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Dimension", location.dimension().location().toString());
        tag.putLong("Pos", location.pos().asLong());
        return tag;
    }

    private static GlobalPos read(CompoundTag tag) {
        return GlobalPos.of(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString("Dimension"))),
                BlockPos.of(tag.getLong("Pos")));
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag stops = new ListTag(), returns = new ListTag();
        for (Station station : stations.values()) {
            CompoundTag row = write(station.location());
            row.putInt("Tier", station.tier());
            row.putString("Name", station.name());
            stops.add(row);
        }
        origins.forEach((player, location) -> {
            CompoundTag row = write(location);
            row.putUUID("Player", player);
            returns.add(row);
        });
        tag.put("Stations", stops);
        tag.put("Origins", returns);
        return tag;
    }

    static FerryData load(CompoundTag tag, HolderLookup.Provider registries) {
        FerryData data = new FerryData();
        for (Tag entry : tag.getList("Stations", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            GlobalPos location = read(row);
            data.stations.put(location, new Station(location, row.getInt("Tier"), row.getString("Name")));
        }
        for (Tag entry : tag.getList("Origins", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            data.origins.put(row.getUUID("Player"), read(row));
        }
        return data;
    }
}
