package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.List;
import java.util.SplittableRandom;

/** One reusable renderer input, never inserted into a level or ticked as a mob. */
final class GroveRabbits {
    private static final Rabbit.Variant[] COATS = {Rabbit.Variant.WHITE, Rabbit.Variant.WHITE_SPLOTCHED,
            Rabbit.Variant.SALT, Rabbit.Variant.BROWN};
    private static RabbitRelay relay;
    private static RabbitHabitat habitat;
    private static Pose pose;
    private static boolean observe;

    static List<RabbitRelay.Runner> active() { return relay == null ? List.of() : relay.runners; }

    private static final class Pose extends Rabbit {
        private float phase;
        Pose(ClientLevel level) { super(EntityType.RABBIT, level); }
        @Override public float getJumpCompletion(float partial) { return phase; }
    }

    static void clear() {
        relay = null;
        habitat = null;
        pose = null;
        observe = false;
    }

    static void tick(ClientLevel level, BlockPos viewer) {
        var route = FoldClient.exits(level);
        if (route == null) return;
        if ((relay == null || relay.runners.isEmpty()) && route.step(viewer.getX(), viewer.getZ()) == null) {
            if (relay != null) clear();
            return;
        }
        if (relay == null) {
            habitat = new RabbitHabitat(level);
            relay = new RabbitRelay(route, FoldSpace.plan(level), habitat, new SplittableRandom());
        }
        relay.tick();
        observe = true;
    }

    static boolean prepare(RenderLevelStageEvent event, List<List<FoldSight.Pane>> layers) {
        var mc = Minecraft.getInstance();
        if (relay == null || mc.level != habitat.level() || mc.player == null || !event.getCamera().isInitialized()) return false;
        if (observe && !mc.isPaused()) {
            observe = false;
            var eye = event.getCamera().getPosition();
            var plan = FoldSpace.plan(mc.level);
            // Use the actual camera projection, not the expanded chunk-culling frustum or the player's yaw.
            var frustum = new Frustum(event.getModelViewMatrix(), event.getProjectionMatrix());
            int fog = GroveMist.viewDistance(eye);
            int range = fog <= FoldSpace.UNDERSTORY_RANGE ? fog : mc.options.getEffectiveRenderDistance() * 16 + 16;
            var view = new RabbitView(plan, eye, event.getCamera().getLookVector(), frustum, layers, range, habitat);
            relay.observe(mc.player.blockPosition(), view, event.getPartialTick().getGameTimeDeltaPartialTick(false));
        }
        if (relay.runners.isEmpty()) return false;
        if (pose == null) pose = new Pose(mc.level);
        return true;
    }

    static void render(RenderLevelStageEvent event, Vec3 eye, BambooPlan.Face window) {
        var mc = Minecraft.getInstance();
        if (pose == null || habitat.level() != mc.level || relay.runners.isEmpty()) return;
        var renderer = mc.getEntityRenderDispatcher().getRenderer(pose);
        var buffers = mc.renderBuffers().bufferSource();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean drawn = false;
        for (var runner : relay.runners) {
            var position = runner.position(partial);
            var local = FoldRenderer.project(mc.level, position, eye, window);
            if (local == null || !mc.level.hasChunkAt(BlockPos.containing(position))) continue;
            float yaw = runner.yaw(partial);
            pose.setPos(position);
            pose.setVariant(COATS[runner.coat]);
            pose.yBodyRot = pose.yBodyRotO = pose.yHeadRot = pose.yHeadRotO = yaw;
            pose.phase = runner.phase(partial);
            var stack = new PoseStack();
            stack.translate(local.x - eye.x, local.y - eye.y, local.z - eye.z);
            renderer.render(pose, yaw, partial, stack, buffers, LevelRenderer.getLightColor(mc.level, pose.blockPosition()));
            drawn = true;
        }
        if (drawn) buffers.endBatch();
    }
}
