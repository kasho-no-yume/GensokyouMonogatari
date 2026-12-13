package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.entity.AliceDollEntity;
import com.bitsson.gensokyou.item.DollIdentity;
import com.bitsson.gensokyou.item.DollInventory;
import com.bitsson.gensokyou.registry.ModCreativeTabs;
import com.bitsson.gensokyou.registry.ModDataComponents;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.doll.DollTerminalSessions;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.ritual.model.ModelRitualOrientation;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Real creative menu, item contexts, authored stands and tracked entities in a disposable client world. */
public final class DollVisualAcceptance {
    private static int stage, age, layoutIndex, floor;
    private static int wait = 50;
    private static BlockPos anchor = new BlockPos(0, -59, 0);
    private static ModelRitualLayout layout;
    private static Vec3 eye, focus, home;
    private static DollIdentity sample, deployed;
    private static CompletableFuture<Void> pending;
    private static final List<String> shots = new ArrayList<>();
    private static final List<Direction> FACINGS = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);

    private DollVisualAcceptance() {}

    private static final class Catalogue extends CreativeModeInventoryScreen {
        Catalogue(Minecraft mc) { super(mc.player, mc.player.connection.enabledFeatures(), false); }
        void showDolls() throws Exception {
            var select = CreativeModeInventoryScreen.class.getDeclaredMethod("selectTab", CreativeModeTab.class);
            select.setAccessible(true);
            select.invoke(this, ModCreativeTabs.GENSOKYOU_TAB.get());
        }
        void acquire(int hotbar) {
            var slot = getMenu().slots.stream().limit(45).filter(s -> s.getItem().is(ModItems.DOLL.get())).findFirst().orElseThrow();
            check(!slot.getItem().has(ModDataComponents.DOLL_IDENTITY.get()), "Catalogue acquired an identity");
            slotClicked(slot, slot.index, hotbar, ClickType.SWAP);
        }
    }

    public static boolean tick(Minecraft mc, Map<String, Object> report) throws Exception {
        if (pending != null) {
            if (!pending.isDone()) return false;
            pending.join(); pending = null;
        }
        if (eye != null) {
            var delta = focus.subtract(eye);
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
            mc.player.yRotO = mc.player.getYRot(); mc.player.xRotO = mc.player.getXRot();
        }
        if (++age < wait) return false;
        age = 0; wait = 14; mc.getToasts().clear();
        switch (stage++) {
            case 0 -> {
                mc.options.fov().set(58); mc.options.enableVsync().set(false); mc.getWindow().updateVsync(false);
                mc.options.framerateLimit().set(60); mc.options.hideGui = false;
                server(mc, p -> {
                    p.getAbilities().flying = true; p.onUpdateAbilities(); p.setNoGravity(true);
                    p.serverLevel().setDayTime(6000); p.teleportTo(.5, -55, 2);
                });
            }
            case 1 -> {
                var menu = new Catalogue(mc); mc.setScreen(menu); menu.showDolls();
            }
            case 2 -> { shot(mc, "catalogue"); ((Catalogue) mc.screen).acquire(0); }
            case 3 -> { ((Catalogue) mc.screen).acquire(1); }
            case 4 -> {
                shot(mc, "inventory");
                sample = identity(mc.player.getInventory().getItem(0));
                var second = identity(mc.player.getInventory().getItem(1));
                check(sample != null && second != null && !sample.id().equals(second.id()), "Creative hotbar identities missing or reused");
                mc.screen.onClose(); mc.options.setCameraType(CameraType.FIRST_PERSON);
            }
            case 5 -> { shot(mc, "first-person"); mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); }
            case 6 -> {
                shot(mc, "third-person"); mc.options.setCameraType(CameraType.FIRST_PERSON);
                pending = mc.reloadResourcePacks();
            }
            case 7 -> {
                check(sample.equals(identity(mc.player.getMainHandItem())), "Resource reload changed sample");
                shot(mc, "reloaded"); mc.options.hideGui = true;
                report.put("creativeAndReload", "PASS");
                if ("hands".equals(System.getProperty("gensokyou.dollTerminalAcceptance"))) return true;
            }
            case 8 -> {
                int tier = 3 + layoutIndex / 4;
                layout = ModelRitualLayout.forPattern(Gensokyou.id("doll_orchestration_circle"), tier).orElseThrow().facing(FACINGS.get(layoutIndex % 4));
                anchor = new BlockPos(48 * layoutIndex, -59, 0); floor = 0;
                aimFloor();
                server(mc, p -> {
                    p.serverLevel().setDayTime(6000);
                    DollTerminalGameTests.build(p.serverLevel(), anchor, tier, layout.facing());
                    move(p);
                });
                wait = 40;
            }
            case 9 -> {
                shot(mc, label() + "-empty");
                server(mc, p -> {
                    Set<UUID> ids = new HashSet<>();
                    var stands = layout.pedestalPositions(anchor);
                    for (int i = 0; i < stands.size(); i++) {
                        var pos = stands.get(i);
                        var stand = (RitualPedestalBlockEntity) p.serverLevel().getBlockEntity(pos);
                        if (layoutIndex == 0 && i < 3) {
                            p.gameMode.useItemOn(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND,
                                    new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
                            var copy = identity(stand.getHeld());
                            check(copy != null && !sample.id().equals(copy.id()) && sample.appearanceSeed() == copy.appearanceSeed()
                                    && sample.equals(identity(p.getMainHandItem())) && DollInventory.load(stand.getHeld()).equals(DollInventory.EMPTY), "Creative deployment");
                            if (i == 0) deployed = copy;
                        } else {
                            var stack = ModItems.DOLL.get().catalogueSample();
                            long seed = i;
                            while (AliceDollEntity.Appearance.randomFor(new UUID(0, seed)).color().ordinal() != i % 7) seed += 17;
                            stack.set(ModDataComponents.DOLL_IDENTITY.get(), new DollIdentity(UUID.randomUUID(), seed));
                            stand.setHeld(stack);
                        }
                        check(ids.add(identity(stand.getHeld()).id()), "Duplicate deployment");
                    }
                });
                wait = 25;
            }
            case 10 -> {
                for (var pos : layout.pedestalPositions(anchor)) check(mc.level.getBlockEntity(pos) instanceof RitualPedestalBlockEntity p
                        && identity(p.getHeld()) != null && !p.isDollWorking(), "Missing seated client doll " + pos);
                shot(mc, label() + "-floor" + (floor + 1));
                if (++floor < layout.level() - 2) {
                    aimFloor(); server(mc, DollVisualAcceptance::move); stage = 10;
                } else if (++layoutIndex < 12) stage = 8;
            }
            case 11 -> {
                anchor = new BlockPos(0, -59, 0);
                layout = ModelRitualLayout.forPattern(Gensokyou.id("doll_orchestration_circle"), 3).orElseThrow();
                var slot = layout.logicalSlotAt(0);
                home = Vec3.atBottomCenterOf(anchor).add(slot.x()/16, slot.y()/16, slot.z()/16);
                focus = home.add(0, .8, 1.5); eye = focus.add(3.8, .85, -.6);
                server(mc, DollVisualAcceptance::move); wait = 55;
            }
            case 12 -> {
                check(deployed.equals(identity(stand(mc).getHeld())), "Lost seated identity after chunk reload");
                shot(mc, "seated"); server(mc, p -> launch(p, anchor.offset(-2, 5, 15))); wait = 10;
            }
            case 13 -> {
                check(stand(mc).isDollWorking(), "No departure silk"); checkProjection(mc);
                shot(mc, "takeoff");
                eye = home.add(5, 3.5, 6); focus = home.add(0, 2.5, 7);
                server(mc, DollVisualAcceptance::move); wait = 23;
            }
            case 14 -> { checkProjection(mc); shot(mc, "near"); wait = 13; }
            case 15 -> { checkProjection(mc); shot(mc, "returning"); wait = 50; }
            case 16 -> {
                check(!stand(mc).isDollWorking() && deployed.equals(identity(stand(mc).getHeld())), "Return missing");
                eye = home.add(2.8, 1.5, .7); focus = home.add(0, .4, 0);
                server(mc, DollVisualAcceptance::move);
            }
            case 17 -> {
                shot(mc, "checked-in");
                var target = anchor.offset(-2, 6, 144);
                focus = Vec3.atCenterOf(target).add(0, .5, -1.5); eye = focus.add(4, 1.1, -1.2);
                server(mc, p -> { launch(p, target); p.server.tickRateManager().setTickRate(48); }); wait = 22;
            }
            case 18 -> { server(mc, DollVisualAcceptance::move); wait = 100; }
            case 19 -> {
                if (projections(mc).isEmpty()) { check(++floor < 250, "Missing distant projection"); stage--; wait = 1; return false; }
                check(mc.level.getChunkSource().getChunk(anchor.getX() >> 4, anchor.getZ() >> 4,
                        net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) == null, "Client still has workshop"); checkProjection(mc);
                server(mc, p -> p.server.tickRateManager().setTickRate(8)); wait = 2;
            }
            case 20 -> { checkProjection(mc); shot(mc, "far"); wait = 5; }
            case 21 -> { checkProjection(mc); shot(mc, "far-arrival"); }
            case 22 -> { report.put("screenshots", shots); report.put("allFacingsAndFlights", "PASS"); return true; }
            default -> throw new IllegalStateException();
        }
        return false;
    }

    private static void launch(ServerPlayer p, BlockPos target) {
        p.teleportTo(.5, -58, 2.5);
        var core = (RitualCoreBlockEntity) p.serverLevel().getBlockEntity(anchor);
        core.receive(1);
        check(DollTerminalSessions.open(p, core), "Could not dispatch");
        DollTerminalGameTests.start(core, p, DollTerminalGameTests.to(p.serverLevel(), target, false));
        move(p);
    }

    private static void aimFloor() {
        var origin = Vec3.atBottomCenterOf(anchor);
        int turns = ModelRitualOrientation.turns(layout.facing());
        eye = origin.add(ModelRitualOrientation.vector(new Vec3(0, 2.75 + floor * 3.5, floor == 0 ? -.65 : -2.4), turns));
        focus = origin.add(ModelRitualOrientation.vector(new Vec3(0, 2.05 + floor * 3.5, floor == 0 ? -4 : -7), turns));
    }
    private static String label() { return "t" + layout.level() + "-" + layout.facing().getName(); }
    private static RitualPedestalBlockEntity stand(Minecraft mc) { return (RitualPedestalBlockEntity) mc.level.getBlockEntity(layout.pedestalPositions(anchor).getFirst()); }
    private static DollIdentity identity(ItemStack stack) { return stack.get(ModDataComponents.DOLL_IDENTITY.get()); }
    private static List<AliceDollEntity> projections(Minecraft mc) { return mc.level.getEntitiesOfClass(AliceDollEntity.class, new AABB(mc.player.blockPosition()).inflate(24)); }
    private static void checkProjection(Minecraft mc) {
        var dolls = projections(mc);
        check(dolls.size() == 1 && home.distanceTo(dolls.getFirst().threadAnchor()) < .001
                && dolls.getFirst().appearance().equals(AliceDollEntity.Appearance.randomFor(new UUID(0, deployed.appearanceSeed()))), "Anchor or appearance mismatch");
    }
    private static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var server = mc.getSingleplayerServer(); var uuid = mc.player.getUUID();
        pending = CompletableFuture.runAsync(() -> action.accept(server.getPlayerList().getPlayer(uuid)), server);
    }
    private static void move(ServerPlayer player) { player.teleportTo(eye.x, eye.y - player.getEyeHeight(), eye.z); }
    private static void shot(Minecraft mc, String name) {
        shots.add(name); Gensokyou.LOGGER.info("[DOLL-VISUAL] {}", name);
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), result -> {});
    }
    private static void check(boolean value, String problem) {
        if (!value) throw new IllegalStateException("Visual step " + (stage - 1) + ": " + problem);
    }
}
