package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Post-render readback for the opt-in solo walk. Coordinates are real, including across cuts. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class RabbitSurvey {
    private static final Set<RabbitRelay.Runner> previous = new HashSet<>();
    private static long last = -1;
    private static String shot = "";
    private static int age;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void sample(RenderLevelStageEvent event) throws IOException {
        if (!Boolean.getBoolean("gensokyou.bambooFoldRabbits") || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || last == mc.player.tickCount || !Files.exists(Path.of("step.txt"))) return;
        last = mc.player.tickCount;
        String name = Files.readString(Path.of("step.txt")).trim();
        if (!name.startsWith("RABBIT_")) return;
        if (!shot.equals(name)) {
            if (shot.isEmpty()) Files.writeString(Path.of("rabbits.txt"), "");
            shot = name;
            age = 0;
        }
        var eye = event.getCamera().getPosition();
        var plan = FoldSpace.plan(mc.level);
        int fog = GroveMist.viewDistance(eye);
        var ground = new RabbitHabitat(mc.level);
        var view = new RabbitView(plan, eye, event.getCamera().getLookVector(), new Frustum(event.getModelViewMatrix(), event.getProjectionMatrix()),
                plan == null ? List.of() : FoldSight.layers(plan, eye.x, eye.z, fog), fog <= 28 ? fog : 96, ground);
        var rabbits = GroveRabbits.active();
        var line = new StringBuilder(shot).append(' ').append(++age);
        for (var r : rabbits) {
            var pos = r.position(event.getPartialTick().getGameTimeDeltaPartialTick(false));
            line.append(' ').append(Integer.toHexString(System.identityHashCode(r))).append(':');
            if (view.seen(pos)) line.append('V');
            if (view.blind(pos)) line.append('B');
            if (!previous.contains(r)) line.append('N');
            line.append('@').append(BlockPos.containing(pos).toShortString().replace(" ", ""));
        }
        previous.clear();
        previous.addAll(rabbits);
        Files.writeString(Path.of("rabbits.txt"), line.append('\n'), StandardOpenOption.APPEND);
    }
}
