package com.bitsson.gensokyou.ritual.ferry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FerryTest {
    private static GlobalPos at(String world, int x, int y, int z) {
        return GlobalPos.of(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(world)), new BlockPos(x, y, z));
    }

    @Test void fareStepsOnTrueThreeDimensionalDistance() {
        FerryFares fares = new FerryFares(100, 100000, 800000);
        var zero = at("overworld", 0, 0, 0);
        assertEquals(1000, fares.price(zero, at("overworld", 60, 80, 0)));
        assertEquals(1100, fares.price(zero, at("overworld", 60, 80, 1)));
        assertEquals(3200, fares.price(zero, at("overworld", -1000, 0, 0)));
        assertEquals(100000, fares.price(at("overworld", -29999980, 60, 0), at("overworld", 29999980, 60, 0)));
        assertEquals(800000, fares.price(zero, at("gensokyou:sukima", 0, 0, 0)));
    }

    @Test void directoryAndPersonalOriginsSurviveReloadAndStationRemoval() {
        FerryData data = new FerryData();
        var home = at("overworld", 10, 65, 20);
        var near = new FerryData.Station(at("overworld", 10, 68, 20), 3, "桥头");
        var far = new FerryData.Station(at("overworld", 110, 65, 20), 4, "桥头");
        var remote = new FerryData.Station(at("gensokyou:sukima", 30, 64, 0), 4, "远灯");
        var remoteLow = new FerryData.Station(at("the_nether", 30, 64, 0), 3, "渡口");
        for (var s : List.of(remoteLow, far, near, remote, new FerryData.Station(home, 3, "家"))) data.publish(s);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        data.remember(a, near.location());
        data.remember(a, home);
        data.remember(b, remoteLow.location());
        var loaded = FerryData.load(data.save(new CompoundTag(), null), null);
        assertEquals(List.of(near, far), loaded.destinations(home, 3));
        assertEquals(List.of(near, far, remote), loaded.destinations(home, 4));
        loaded.remove(home);
        assertNull(loaded.station(home));
        assertEquals(home, loaded.origin(a));
        loaded.forget(a);
        assertNull(loaded.origin(a));
        assertEquals(remoteLow.location(), loaded.origin(b));
    }
}
