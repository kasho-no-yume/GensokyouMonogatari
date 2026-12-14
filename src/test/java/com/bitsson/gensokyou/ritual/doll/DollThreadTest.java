package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.network.DollFlightPayload;
import com.bitsson.gensokyou.network.DollFlightPayload.Sample;
import com.bitsson.gensokyou.network.DollFlightPayload.View;
import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DollThreadTest {
    @Test void cameraSeesHomeMidpointAndDollIndependentlyEvenOnVeryLongRoutes() {
        var line = DollThread.between(new Vec3(-29_999_980, 80, 0), new Vec3(29_999_980, 78.95, 0));
        var home = line.clip(line.start(), 256);
        assertEquals(line.start(), home.start());
        assertEquals(256, home.end().distanceTo(home.start()), 1e-6);
        var middle = line.clip(new Vec3(0, 80, -60), 100);
        assertEquals(-80, middle.start().x, 1e-6);
        assertEquals(80, middle.end().x, 1e-6);
        assertEquals(line.end(), line.clip(line.end(), 256).end());
        assertEquals(line.start(), line.closestTo(line.start().add(-100, 0, 0)));
        assertNull(line.clip(new Vec3(0, 80, 101), 100));
        assertNull(line.clip(line.end().add(150, 0, 0), 100));
        assertNull(new DollThread(Vec3.ZERO, Vec3.ZERO).clip(Vec3.ZERO, 64));
    }

    @Test void threadOnlyAndBodyBatchesPreserveTimingFlagsAndAccountForAllBytes() {
        MinecraftTestBootstrap.ensureStarted();
        var id = new DollFlightPayload.Identity(UUID.randomUUID(), UUID.randomUUID(), 500, -9, Vec3.ZERO);
        var payload = new DollFlightPayload(ResourceLocation.parse("minecraft:overworld"), 152, 9_000_000L, List.of(
                new Sample(UUID.randomUUID(), id, new Vec3(4500, 68, 2), 234, -172, true, View.THREAD),
                new Sample(UUID.randomUUID(), null, new Vec3(4, 78, 24), 10, 36, false, View.BODY),
                new Sample(UUID.randomUUID(), null, Vec3.ZERO, 1532, 65, true, View.LANDING),
                Sample.remove(UUID.randomUUID())));
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            DollFlightPayload.STREAM_CODEC.encode(buf, payload);
            assertEquals(payload.encodedBytes(), buf.readableBytes());
            assertEquals(payload, DollFlightPayload.STREAM_CODEC.decode(buf));
            assertFalse(buf.isReadable());
        } finally { buf.release(); }
    }
}
