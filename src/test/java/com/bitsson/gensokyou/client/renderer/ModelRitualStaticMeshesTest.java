package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.resources.model.ModelResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModelRitualStaticMeshesTest {
    @Test void boundedCacheEvictsLeastRecentlyUsedAndDisposesEveryGpuOwner() {
        List<String> disposed = new ArrayList<>();
        var cache = new BoundedMeshCache<String, String>(5, disposed::add);
        cache.put("a", "A", 2);
        cache.put("b", "B", 2);
        assertEquals("A", cache.get("a"));
        cache.put("c", "C", 3);
        assertNull(cache.get("b"));
        assertEquals(5, cache.bytes());
        assertEquals(List.of("B"), disposed);
        assertFalse(cache.put("large", "L", 6));
        assertEquals(List.of("B", "L"), disposed);
        cache.clear();
        assertEquals(List.of("B", "L", "A", "C"), disposed);
        assertEquals(0, cache.bytes());
    }

    @Test void cacheIdentitySeparatesLightOverlayModelAndState() {
        var model = ModelResourceLocation.standalone(ResourceLocation.parse("gensokyou:block/chinkon/core"));
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var base = new ModelRitualStaticMeshes.Key(model, stone, 0x00F000F0, 0);
        assertNotEquals(base, new ModelRitualStaticMeshes.Key(model, stone, 0x00E000E0, 0));
        assertNotEquals(base, new ModelRitualStaticMeshes.Key(model, stone, 0x00F000F0, 1));
        assertNotEquals(base, new ModelRitualStaticMeshes.Key(model, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 0x00F000F0, 0));
        assertNotEquals(base, new ModelRitualStaticMeshes.Key(ModelResourceLocation.standalone(ResourceLocation.parse("gensokyou:block/chinkon/tray")), stone, 0x00F000F0, 0));
    }

    @Test void staticQualificationIncludesIdleOpaqueMeshesAndRejectsAnimatedOrTranslucentMeshes() {
        var layout = ModelRitualLayout.chinkon(5);
        var bones = layout.clip("idle").bones();
        assertTrue(bones.stream().anyMatch(ModelRitualStaticMeshes::eligible), "the authored static layout has reusable opaque meshes");
        assertTrue(bones.stream().filter(bone -> !bone.tracks().isEmpty())
                .noneMatch(ModelRitualStaticMeshes::eligible), "tracked bones stay on the animated path");
        var water = ModelRitualLayout.byId("gensokyou:reiyoku_circle_t3").clip("idle").bones().stream()
                .filter(bone -> bone.name().equals("visual_water")).findFirst().orElseThrow();
        assertFalse(ModelRitualStaticMeshes.eligible(water), "translucent water keeps its sorting path");
    }

    @Test void lanternEnvelopeContainsHaloAndMaximumUnlitBeaconAndIsFinite() {
        var offsets = List.of(new BlockPos(-12, -1, 8), new BlockPos(11, -1, -7));
        var bounds = ModelRitualRenderBounds.lanterns(offsets, .75, 48, 9, 2);
        assertTrue(Double.isFinite(bounds.minX) && Double.isFinite(bounds.maxY));
        assertTrue(bounds.minX <= -12.5 && bounds.maxX >= 12.5);
        assertTrue(bounds.minY <= -1 && bounds.maxY >= 47.15);
        assertTrue(bounds.minX <= -9 && bounds.maxX >= 9);
    }

    @Test void fogBandIncludesTheFullMeshRatherThanOnlyItsAnchor() {
        var bounds = new net.minecraft.world.phys.AABB(-10, -2, -10, 10, 8, 10);
        assertTrue(ModelRitualStaticMeshes.unfogged(bounds, 0, 0, 20, 64));
        assertFalse(ModelRitualStaticMeshes.unfogged(bounds, 0, 0, 50, 64), "a visible edge can enter fog before its anchor");
        assertFalse(ModelRitualStaticMeshes.unfogged(bounds, 0, 0, 0, Double.NaN));
    }

    @Test void bakedFacingSeparatesWorldTranslationFromVertexAndNormalRotation() {
        var layout = ModelRitualLayout.chinkon(1);
        for (var facing : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var orientation = new com.mojang.blaze3d.vertex.PoseStack();
            ModelRitualRenderer.orient(orientation, layout.facing(facing));
            var local = orientation.last().pose();
            var world = new org.joml.Matrix4f().translation(30, 10, -25).mul(local);
            var draw = new org.joml.Matrix4f(world).mul(new org.joml.Matrix4f(local).invert());
            assertTrue(ModelRitualStaticMeshes.translationOnly(draw));
            assertEquals(30, draw.m30(), 1e-5);
            assertEquals(-25, draw.m32(), 1e-5);
        }
        assertFalse(ModelRitualStaticMeshes.translationOnly(new org.joml.Matrix4f().rotateY(.3F)));
        assertFalse(ModelRitualStaticMeshes.translationOnly(new org.joml.Matrix4f().scale(2)));
    }
}
