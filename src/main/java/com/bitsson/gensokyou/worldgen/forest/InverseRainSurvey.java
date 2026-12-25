package com.bitsson.gensokyou.worldgen.forest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.MapColor.Brightness;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.List;

/** South elevation cut at z=0. One block per pixel on both axes, without reading any world chunks. */
final class InverseRainSurvey {
    private final byte[] pixels = new byte[128 * 128];

    InverseRainSurvey(BlockState[] cells, InverseRainAnchors anchors) {
        var b = ForestSiteManifest.INVERSE_RAIN_BOUNDS;
        for (int row = 0; row < 128; row++) for (int col = 0; col < 128; col++) {
            int x = col - 64, y = 109 - row;
            boolean border = row == 2 || row == 125 || col == 2 || col == 125;
            boolean grid = x % 10 == 0 || y % 10 == 0;
            byte color = border ? MapColor.TERRACOTTA_BROWN.getPackedId(Brightness.NORMAL)
                    : MapColor.SAND.getPackedId(grid ? Brightness.LOW : Brightness.NORMAL);
            if (b.contains(x, y, 0)) {
                for (int z = 0; z >= b.minZ(); z--) {
                    var state = cells[InverseRainStructure.index(x, y, z)];
                    if (state == null || state.isAir()) continue;
                    var ink = state.getBlock() instanceof LeavesBlock ? MapColor.PLANT
                            : state.is(Blocks.WATER) ? MapColor.COLOR_CYAN
                            : state.is(Blocks.BLACKSTONE) || y < -1 ? MapColor.DEEPSLATE : MapColor.TERRACOTTA_BROWN;
                    color = ink.getPackedId(z == 0 ? Brightness.LOWEST : z > -10 ? Brightness.NORMAL : Brightness.HIGH);
                    break;
                }
            }
            pixels[row * 128 + col] = color;
        }
        // Project the bridge and its two sights, which lie in front of the section plane.
        var bridge = anchors.feet().get("bridge");
        var controls = anchors.interact();
        for (int x = bridge.getX(); x <= controls.get("telescope").getX(); x++) {
            for (int y = bridge.getY() - 1; y >= bridge.getY() - 3; y--) {
                var state = cells[InverseRainStructure.index(x, y, bridge.getZ())];
                if (state != null && !state.isAir()) { plot(x, y, MapColor.GOLD); break; }
            }
        }
        for (int y = 1; y < anchors.fx().get("rain_top").getY(); y += 3) plot(0, y, MapColor.DIAMOND);
        mark(controls.get("gate_1"), MapColor.COLOR_LIGHT_BLUE);
        mark(anchors.fx().get("spring"), MapColor.DIAMOND);
        mark(controls.get("bridge_calibration"), MapColor.GOLD);
        mark(controls.get("telescope"), MapColor.GOLD);
        mark(controls.get("flower"), MapColor.COLOR_PINK);
    }

    private void mark(BlockPos p, MapColor ink) {
        for (int u = -2; u <= 2; u++) for (int v = -2; v <= 2; v++) {
            int d = Math.abs(u) + Math.abs(v);
            if (d <= 2) plot(p.getX() + u, p.getY() + v, d == 2 ? MapColor.COLOR_BLACK : ink);
        }
    }

    private void plot(int x, int y, MapColor color) {
        pixels[(109 - y) * 128 + x + 64] = color.getPackedId(Brightness.HIGH);
    }

    ItemStack copy(ServerLevel level, BlockPos origin) {
        var map = MapItemSavedData.createFresh(origin.getX(), origin.getZ(), (byte) 0, false, false, level.dimension()).locked();
        map.colors = pixels.clone();
        var id = level.getFreeMapId();
        level.setMapData(id, map);
        var stack = new ItemStack(Items.FILLED_MAP);
        stack.set(DataComponents.MAP_ID, id);
        stack.set(DataComponents.CUSTOM_NAME, Component.translatable("item.gensokyou.inverse_rain_survey"));
        stack.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.gensokyou.inverse_rain_survey.scale"),
                Component.translatable("item.gensokyou.inverse_rain_survey.key"))));
        return stack;
    }
}
