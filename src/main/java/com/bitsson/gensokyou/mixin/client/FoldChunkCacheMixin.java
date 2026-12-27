package com.bitsson.gensokyou.mixin.client;

import com.bitsson.gensokyou.bamboo.FoldSpace;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** In a folded level two live columns can have the same vanilla ring-buffer slot. Keep their
 * real coordinates from receipt to ForgetLevelChunk, independent of changes of view center. */
@Mixin(ClientChunkCache.class)
abstract class FoldChunkCacheMixin {
    @Shadow @Final ClientLevel level;
    @Unique private final Map<Long, LevelChunk> bamboo$columns = new ConcurrentHashMap<>();

    @Inject(method = "replaceWithPacketData", at = @At("HEAD"), cancellable = true)
    private void bamboo$receive(int x, int z, FriendlyByteBuf buf, CompoundTag tag,
                                Consumer<ClientboundLevelChunkPacketData.BlockEntityTagOutput> tags,
                                CallbackInfoReturnable<LevelChunk> cir) {
        if (FoldSpace.plan(level) == null) return;
        var pos = new ChunkPos(x, z);
        var chunk = bamboo$columns.get(pos.toLong());
        if (chunk == null) chunk = new LevelChunk(level, pos);
        chunk.replaceWithPacketData(buf, tag, tags);
        bamboo$columns.put(pos.toLong(), chunk);
        level.onChunkLoaded(pos);
        NeoForge.EVENT_BUS.post(new ChunkEvent.Load(chunk, false));
        cir.setReturnValue(chunk);
    }

    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/LevelChunk;", at = @At("HEAD"), cancellable = true)
    private void bamboo$get(int x, int z, ChunkStatus status, boolean required, CallbackInfoReturnable<LevelChunk> cir) {
        if (bamboo$columns.isEmpty()) return;
        var chunk = bamboo$columns.get(ChunkPos.asLong(x, z));
        if (chunk != null) cir.setReturnValue(chunk);
    }

    @Inject(method = "drop", at = @At("HEAD"), cancellable = true)
    private void bamboo$drop(ChunkPos pos, CallbackInfo ci) {
        var chunk = bamboo$columns.remove(pos.toLong());
        if (chunk == null) return;
        NeoForge.EVENT_BUS.post(new ChunkEvent.Unload(chunk));
        level.unload(chunk);
        ci.cancel();
    }

    @Inject(method = "replaceBiomes", at = @At("HEAD"), cancellable = true)
    private void bamboo$biomes(int x, int z, FriendlyByteBuf buf, CallbackInfo ci) {
        var chunk = bamboo$columns.get(ChunkPos.asLong(x, z));
        if (chunk == null) return;
        chunk.replaceBiomes(buf);
        ci.cancel();
    }

    @Inject(method = "getLoadedChunksCount", at = @At("RETURN"), cancellable = true)
    private void bamboo$count(CallbackInfoReturnable<Integer> cir) {
        if (!bamboo$columns.isEmpty()) cir.setReturnValue(cir.getReturnValue() + bamboo$columns.size());
    }
}
