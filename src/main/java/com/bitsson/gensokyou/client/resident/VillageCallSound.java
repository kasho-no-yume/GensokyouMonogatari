package com.bitsson.gensokyou.client.resident;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** Positional one-shot with an owned stop handle for immediate effect cleanup. */
final class VillageCallSound extends AbstractTickableSoundInstance {
    private final int lifetime;
    private int age;

    VillageCallSound(SoundEvent event, double x, double y, double z, float volume, float pitch, int lifetime) {
        super(event, SoundSource.AMBIENT, RandomSource.create());
        this.x = x; this.y = y; this.z = z;
        this.volume = volume; this.pitch = pitch;
        this.attenuation = Attenuation.LINEAR;
        this.lifetime = lifetime;
    }

    @Override public void tick() { if (++age >= lifetime) stop(); }
    void stopNow() { stop(); }
}
