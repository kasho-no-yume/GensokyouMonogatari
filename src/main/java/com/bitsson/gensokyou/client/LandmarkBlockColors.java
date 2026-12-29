package com.bitsson.gensokyou.client;

import com.bitsson.gensokyou.landmark.HakureiOuterGrounds;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.landmark.HakureiShrinePreview;
import com.bitsson.gensokyou.landmark.HumanVillageShowcase;
import com.bitsson.gensokyou.landmark.HumanVillageProceduralColors;
import com.bitsson.gensokyou.landmark.LandmarkColors;
import com.bitsson.gensokyou.landmark.LandmarkSample;
import com.bitsson.gensokyou.mixin.client.RenderChunkRegionAccessor;
import com.bitsson.gensokyou.registry.LandmarkBlocks;
import com.bitsson.gensokyou.registry.MechanismBlocks;
import com.mojang.logging.LogUtils;
import net.minecraft.client.color.block.BlockColor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

import java.io.IOException;

@EventBusSubscriber(modid = "gensokyou", value = Dist.CLIENT)
public final class LandmarkBlockColors {
    private LandmarkBlockColors() {}

    @SubscribeEvent
    public static void register(RegisterColorHandlersEvent.Block event) {
        LandmarkColors sampleColors = load(LandmarkSample.ID.getPath());
        LandmarkColors shrinePreviewColors = load(HakureiShrinePreview.ID.getPath());
        LandmarkColors gensokyoShrineColors = load(HakureiShrineLandmark.COLOR_ID.getPath());
        LandmarkColors scarlet = load("scarlet_mansion");
        LandmarkColors eientei = load("eientei");
        LandmarkColors[] gensokyoColors = {
                gensokyoShrineColors,
                load(HakureiOuterGrounds.FRONT.colorId().getPath()),
                load(HakureiOuterGrounds.NORTH.colorId().getPath()),
                load(HakureiOuterGrounds.EAST.colorId().getPath())
        };
        BlockColor colorsByPosition = (state, view, pos, tint) -> {
            if (tint != 0 || pos == null) {
                return LandmarkColors.NO_TINT;
            }
            Level level = view instanceof RenderChunkRegionAccessor region ? region.gensokyou$level()
                    : view instanceof Level world ? world : null;
            if (level == null) {
                return LandmarkColors.NO_TINT;
            }
            var blockKey = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            if (level.dimension().equals(com.bitsson.gensokyou.ritual.ferry.SukimaDimension.KEY)
                    && state.is(LandmarkBlocks.BRICK.get())) {
                int x = pos.getX(), z = pos.getZ();
                if (Math.abs(x) <= 9 && Math.abs(z) <= 9) {
                    int radius = (int) Math.round(Math.hypot(x, z));
                    if (radius == 4 || radius == 8 || radius < 8 && (x == 0 || z == 0)) return 0xFFE4AE78;
                }
                return switch (HumanVillageProceduralColors.mix32(x, pos.getY(), z) & 3) {
                    case 0 -> 0xFF82325B;
                    case 1 -> 0xFF752850;
                    default -> 0xFF7C2D55;
                };
            }
            if (level.dimension().equals(HakureiShrineLandmark.GENSOKYO_DIMENSION)) {
                if (scarlet != null && com.bitsson.gensokyou.worldgen.GensokyoLayout.inScarletCourt(pos.getX(), pos.getZ(), 0)) {
                    return scarlet.colorAt(pos.getX(), pos.getY(), pos.getZ(), blockKey);
                }
                if (eientei != null && com.bitsson.gensokyou.worldgen.GensokyoLayout.inEientei(pos.getX(), pos.getZ(), 0)) {
                    return eientei.colorAt(pos.getX(), pos.getY(), pos.getZ(), blockKey);
                }
                for (LandmarkColors colors : gensokyoColors) {
                    if (colors == null) {
                        continue;
                    }
                    int color = colors.colorAt(pos.getX(), pos.getY(), pos.getZ(), blockKey);
                    if (color != LandmarkColors.NO_TINT) {
                        return color;
                    }
                }
                int forestColor = ClientForestColors.colorAt(pos.getX(), pos.getY(), pos.getZ(), blockKey);
                if (forestColor != LandmarkColors.NO_TINT) return forestColor;
                int instanceColor = ClientVillageColors.colorAt(pos.getX(), pos.getY(), pos.getZ(), blockKey);
                return instanceColor != LandmarkColors.NO_TINT ? instanceColor
                        : ClientVillageColors.allowsProceduralColor(pos.getX(),pos.getZ())
                        ? HumanVillageProceduralColors.colorAt(pos.getX(), pos.getY(), pos.getZ(), blockKey) : LandmarkColors.NO_TINT;
            }
            if (!level.dimension().equals(LandmarkSample.DIMENSION)) {
                return LandmarkColors.NO_TINT;
            }
            if (sampleColors != null) {
                int color = sampleColors.colorAt(pos.getX(), pos.getY(), pos.getZ(), blockKey);
                if (color != LandmarkColors.NO_TINT) {
                    return color;
                }
            }
            if (shrinePreviewColors != null) {
                int color = shrinePreviewColors.colorAt(pos.getX(), pos.getY(), pos.getZ(), blockKey);
                if (color != LandmarkColors.NO_TINT) {
                    return color;
                }
            }
            return HumanVillageShowcase.colorAt(pos.getX(), pos.getY(), pos.getZ(), blockKey);
        };
        event.register(colorsByPosition, LandmarkBlocks.tintedBlocks());
        event.register(colorsByPosition, MechanismBlocks.all());
    }

    private static boolean hasAny(LandmarkColors[] colors) {
        for (LandmarkColors value : colors) {
            if (value != null) {
                return true;
            }
        }
        return false;
    }

    private static LandmarkColors load(String idPath) {
        String path = "/assets/gensokyou/landmark/" + idPath + ".bin";
        try (var resource = LandmarkBlockColors.class.getResourceAsStream(path)) {
            if (resource == null) {
                throw new IOException("Missing resource " + path);
            }
            return LandmarkColors.read(resource);
        } catch (IOException exception) {
            LogUtils.getLogger().error("Could not load landmark sample colors", exception);
            return null;
        }
    }
}
