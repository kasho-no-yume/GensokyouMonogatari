package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.client.screen.DollEditorScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Opt-in capture of the actual widgets at a small scaled window; no world or user profile required. */
@EventBusSubscriber(modid="gensokyou",value=Dist.CLIENT)
public final class DollEditorPreview {
    private static int phase;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!Boolean.getBoolean("gensokyou.dollEditorPreview"))return;
        var mc=Minecraft.getInstance();if(mc.getOverlay()!=null)return;
        if(phase==0 && mc.screen!=null){
            var screen = new DollEditorScreen(BlockPos.ZERO,2,"""
                    {"version":1,"name":"从东仓向工房补货","steps":[{"op":"repeat","times":3,"body":[{"op":"take","id":"minecraft:cobblestone","count":8,"dx":2,"dy":0,"dz":0},{"op":"put","id":"minecraft:cobblestone","count":8,"dx":4,"dy":0,"dz":0}]},{"op":"notify","text":"工序完成"}]}
                    """,(s,b)->{},true);
            int count = Integer.getInteger("gensokyou.dollEditorPreviewDolls",16);
            screen.previewSetDollCount(count);
            if("tasks".equalsIgnoreCase(System.getProperty("gensokyou.dollEditorPreviewPage","editor")))
                screen.previewSelectTasks();
            else screen.previewSelectFirstStep();
            mc.setScreen(screen);phase=1;
        }else if(phase==60){
            String name=System.getProperty("gensokyou.dollEditorPreviewScreenshot","doll-editor.png");
            Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),result->mc.execute(mc::stop));
        }else if(phase>0){phase++;}
    }
}
