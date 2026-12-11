package com.bitsson.gensokyou.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

public record RitualMatch(ResourceLocation patternId, int level, BlockPos anchorPos,
                          Map<Character, List<BlockPos>> keyedPositions, int ritualTier,
                          String representation, int layoutVersion, net.minecraft.core.Direction facing) {

    public RitualMatch(ResourceLocation patternId, int level, BlockPos anchorPos,
                       Map<Character, List<BlockPos>> keyedPositions, int ritualTier,
                       String representation, int layoutVersion) {
        this(patternId, level, anchorPos, keyedPositions, ritualTier, representation, layoutVersion, net.minecraft.core.Direction.NORTH);
    }

    public RitualMatch {
        com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.turns(facing);
        if (!"model".equals(representation) || layoutVersion < 1) {
            throw new IllegalArgumentException("template_changed");
        }
        anchorPos = anchorPos.immutable();
        keyedPositions = keyedPositions.entrySet().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                Map.Entry::getKey, entry -> entry.getValue().stream().map(BlockPos::immutable).toList()));
    }

    public boolean isModel() { return representation.equals("model"); }

    /** 取某字符键的全部世界坐标（如所有祭品台位置）。 */
    public List<BlockPos> positionsOf(char key) {
        return keyedPositions.getOrDefault(key, List.of());
    }
}
