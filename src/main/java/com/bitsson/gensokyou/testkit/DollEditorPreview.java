package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.client.screen.DollEditorScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.io.File;

/** Opt-in capture of the actual widgets at a small scaled window; no world or user profile required. */
@EventBusSubscriber(modid="gensokyou",value=Dist.CLIENT)
public final class DollEditorPreview {
    private static int phase;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!Boolean.getBoolean("gensokyou.dollEditorPreview"))return;
        var mc=Minecraft.getInstance();if(mc.getOverlay()!=null)return;
        if(phase==0 && mc.screen!=null){
            mc.setScreen(new DollEditorScreen(BlockPos.ZERO,2,"""
                    {"version":1,"name":"从东仓向工房补货","steps":[{"op":"repeat","times":3,"body":[{"op":"take","id":"minecraft:cobblestone","count":8,"dx":2,"dy":0,"dz":0},{"op":"put","id":"minecraft:cobblestone","count":8,"dx":4,"dy":0,"dz":0}]},{"op":"notify","text":"工序完成"}]}
                    """,(s,b)->{}));phase=1;
        }else if(phase>0 && ++phase==40 && mc.screen instanceof DollEditorScreen screen){
            int panel=Math.min(screen.width-6,690),left=(screen.width-panel)/2;
            int top=(screen.height-Math.min(screen.height-6,378))/2;
            int cx=left+Math.min(108,Math.max(66,panel/5))+27;
            screen.mouseClicked(cx,top+55+21+8,0);screen.mouseReleased(cx,top+55+21+8,0);
        }else if(phase==60){Screenshot.grab(mc.gameDirectory,"doll-editor.png",mc.getMainRenderTarget(),result->mc.execute(mc::stop));}
    }
}
