package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.client.screen.DollEditorScreen;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.doll.DollWorkshopState;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Two separate rendered clients, real TCP LAN connection, actual GUI and C2S/S2C handlers. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class DollTerminalMultiplayerAcceptance {
    private static final String PHASE = System.getProperty("gensokyou.dollTerminalAcceptance", "");
    private static final boolean HOST = PHASE.equals("dual-host");
    private static final BlockPos A = new BlockPos(0, -59, 0), B = new BlockPos(80, -59, 0);
    private static int stage, age, waits;
    private static boolean launched, done;
    private static CompletableFuture<Void> language;
    private static String firstWorkshop;
    private static DollEditorScreen guestScreen;
    private static int guestSelection;
    private DollTerminalMultiplayerAcceptance() { }
    private static Path directory(Minecraft mc) { return mc.gameDirectory.toPath().toAbsolutePath().normalize().getParent().resolve("doll-terminal-dual"); }
    private static boolean signal(Minecraft mc, String name) { return Files.exists(directory(mc).resolve(name)); }
    private static void signal(Minecraft mc, String name, String value) throws Exception { Files.writeString(directory(mc).resolve(name), value, StandardCharsets.UTF_8); }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!PHASE.startsWith("dual-") || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.getOverlay() != null || ++age < 30) return;
            age = 0;
            if (++waits > 360) throw new IllegalStateException("Timed out at " + PHASE + " stage " + stage);
            if (launched && !HOST && mc.screen instanceof DisconnectedScreen)
                throw new IllegalStateException("Guest disconnected: " + mc.screen.getNarrationMessage().getString());
            if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                if (!mc.getLanguageManager().getSelected().equals("zh_cn")) {
                    if (language == null) { mc.options.languageCode = "zh_cn"; mc.getLanguageManager().setSelected("zh_cn"); language = mc.reloadResourcePacks(); }
                    if (!language.isDone()) return;
                }
                mc.options.pauseOnLostFocus = false; mc.options.guiScale().set(2); mc.resizeDisplay();
                mc.options.renderDistance().set(4); mc.options.simulationDistance().set(4);
                Files.createDirectories(directory(mc));
                if (HOST) {
                    for (String name : new String[]{"guest.started", "host.started", "guest.paused", "host.paused", "guest.synced"}) Files.deleteIfExists(directory(mc).resolve(name));
                    for (String name : new String[]{"host.ready", "guest.ready", "host.created", "guest.created", "host.external", "guest.external", "guest.isolate", "host.isolate", "guest.permission", "host.permission", "guest.reopen", "host.reopen", "guest.distance", "host.distance", "guest.done", "host.pass", "guest.pass"}) Files.deleteIfExists(directory(mc).resolve(name));
                    var rules = new GameRules(); rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                    mc.createWorldOpenFlows().createFreshLevel("doll-dual-" + UUID.randomUUID(),
                            new LevelSettings("Doll dual-client acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                            new WorldOptions(1701, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                } else {
                    if (!signal(mc, "host.ready")) return;
                    var server = new ServerData("Doll acceptance", "127.0.0.1:25579", ServerData.Type.OTHER);
                    ConnectScreen.startConnecting(mc.screen, mc, ServerAddress.parseString(server.ip), server, false, null);
                }
                launched = true; waits = 0; return;
            }
            if (mc.player == null || mc.level == null) return;
            mc.getToasts().clear(); int old = stage;
            if (HOST) host(mc); else guest(mc);
            if (old != stage) { waits = 0; Gensokyou.LOGGER.info("[DOLL-DUAL] {} stage={}", PHASE, stage); }
        } catch (Throwable error) {
            done = true; Gensokyou.LOGGER.error("[DOLL-DUAL] FAIL {} stage={}", PHASE, stage, error); mc.stop();
        }
    }
    private static void host(Minecraft mc) throws Exception {
        switch (stage) {
            case 0 -> { mc.getSingleplayerServer().execute(() -> {
                build(mc, A); build(mc, B);
                var owner = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID()); teleport(owner, A);
            }); stage++; }
            case 1 -> { require(mc.getSingleplayerServer().publishServer(GameType.CREATIVE, true, 25579), "LAN server did not bind"); mc.getSingleplayerServer().setUsesAuthentication(false); open(mc, A); stage++; }
            case 2 -> { if (!(mc.screen instanceof RitualCoreScreen)) return; click(mc, "gui.gensokyou.doll_workshop.open", false); stage++; }
            case 3 -> { if (!(mc.screen instanceof DollEditorScreen)) return; signal(mc, "host.ready", "ready"); stage++; }
            case 4 -> {
                if (mc.getSingleplayerServer().getPlayerList().getPlayerCount() < 2) return;
                mc.getSingleplayerServer().execute(() -> teleport(guestPlayer(mc), A)); stage++;
            }
            case 5 -> { if (!signal(mc, "guest.ready")) return; click(mc, "gui.gensokyou.doll_terminal.graph.example", true); stage++; }
            case 6 -> { click(mc, "gui.gensokyou.doll_terminal.graph.create", true); stage++; }
            case 7 -> { if (summary(mc).getAsJsonArray("tasks").size() != 1) return; signal(mc, "host.created", "1"); stage++; }
            case 8 -> {
                if (!signal(mc, "guest.created")) return;
                if (summary(mc).getAsJsonArray("tasks").size() == 2) {
                    mc.getSingleplayerServer().execute(() -> {
                        var world = mc.getSingleplayerServer().overworld();
                        var core = (RitualCoreBlockEntity) world.getBlockEntity(A);
                        var library = ((com.bitsson.gensokyou.ritual.doll.DollWorkshopState) core.behaviorState()).library();
                        if (library.definitions().size() == 2) library.create(UUID.randomUUID(), library.revision(),
                                com.bitsson.gensokyou.testkit.scenario.DollTerminalGameTests.graph(world.dimension().location()), dim -> true);
                    });
                    return;
                }
                if (!signal(mc, "host.started")) {
                    command(mc, "start", 0);
                    signal(mc, "host.started", "sent"); return;
                }
                if (!signal(mc, "guest.started") || !signal(mc, "guest.paused")) return;
                var task = summary(mc).getAsJsonArray("tasks").get(2).getAsJsonObject();
                if (!task.get("status").getAsString().equals("PAUSED")) return;
                require(task.get("rev").getAsLong() == 2, "Concurrent starts must create only one execution");
                if (!signal(mc, "host.paused")) {
                    signal(mc, "host.paused", task.get("execution").getAsString());
                    command(mc, "stop", 2); stage = 14; return;
                }
            }
            case 14 -> {
                if (!signal(mc, "guest.synced") || !summary(mc).getAsJsonArray("stands").get(0).getAsJsonObject().get("custody").getAsString().equals("STAND")) return;
                mc.getSingleplayerServer().execute(() -> {
                    var world = mc.getSingleplayerServer().overworld(); var core = (RitualCoreBlockEntity) world.getBlockEntity(A); core.receive(777);
                    ((RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().get(0))).setHeld(ItemStack.EMPTY);
                    ((RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().get(3))).setHeld(ModItems.DOLL.get().getDefaultInstance());
                }); signal(mc, "host.external", "changed"); stage = 9;
            }
            case 9 -> { if (!signal(mc, "guest.isolate")) return; mc.getSingleplayerServer().execute(() -> teleport(guestPlayer(mc), B)); signal(mc, "host.isolate", "B"); stage++; }
            case 10 -> { if (!signal(mc, "guest.permission")) return; mc.getSingleplayerServer().execute(() -> { var p = guestPlayer(mc); p.getAbilities().mayBuild = false; p.onUpdateAbilities(); }); signal(mc, "host.permission", "revoked"); stage++; }
            case 11 -> { if (!signal(mc, "guest.reopen")) return; mc.getSingleplayerServer().execute(() -> { var p = guestPlayer(mc); p.getAbilities().mayBuild = true; p.onUpdateAbilities(); teleport(p, A); }); signal(mc, "host.reopen", "A"); stage++; }
            case 12 -> { if (!signal(mc, "guest.distance")) return; mc.getSingleplayerServer().execute(() -> teleport(guestPlayer(mc), A.offset(30, 0, 0))); signal(mc, "host.distance", "far"); stage++; }
            case 13 -> {
                if (!signal(mc, "guest.done") || mc.getSingleplayerServer().getPlayerList().getPlayerCount() != 1) return;
                require(summary(mc).getAsJsonArray("tasks").size() == 3, "Offline viewer changed durable task library");
                screenshot(mc, "host-synchronized"); finish(mc, "host.pass");
            }
            default -> throw new IllegalStateException("host stage");
        }
    }
    private static void guest(Minecraft mc) throws Exception {
        switch (stage) {
            case 0 -> { if (mc.player.distanceToSqr(.5, -58, 2.5) > 16) return; open(mc, A); stage++; }
            case 1 -> { if (!(mc.screen instanceof RitualCoreScreen)) return; click(mc, "gui.gensokyou.doll_workshop.open", false); stage++; }
            case 2 -> { if (!(mc.screen instanceof DollEditorScreen)) return; require(summary(mc).getAsJsonArray("tasks").isEmpty(), "Initial shared library not empty"); firstWorkshop = field(field(mc.screen, "connection"), "opened") instanceof com.bitsson.gensokyou.network.DollWorkshopStatePayload p ? p.workshop().toString() : ""; signal(mc, "guest.ready", "open"); stage++; }
            case 3 -> { if (!signal(mc, "host.created") || summary(mc).getAsJsonArray("tasks").size() != 1) return; screenshot(mc, "guest-received-host-task"); click(mc, "gui.gensokyou.doll_terminal.tab.editor", false); stage++; }
            case 4 -> { click(mc, "gui.gensokyou.doll_terminal.graph.create", true); stage++; }
            case 5 -> { if (summary(mc).getAsJsonArray("tasks").size() != 2) return; signal(mc, "guest.created", "2"); stage++; }
            case 6 -> {
                if (summary(mc).getAsJsonArray("tasks").size() != 3) return;
                if (!signal(mc, "guest.started")) {
                    command(mc, "start", 0); signal(mc, "guest.started", "sent"); return;
                }
                var task = summary(mc).getAsJsonArray("tasks").get(2).getAsJsonObject();
                if (!signal(mc, "guest.paused")) {
                    if (!task.has("execution")) return;
                    guestScreen = (DollEditorScreen) mc.screen;
                    guestSelection = (int) field(guestScreen, "selectedTask");
                    command(mc, "pause", 1); signal(mc, "guest.paused", "sent"); return;
                }
                if (!signal(mc, "host.paused") || !task.get("status").getAsString().equals("STOPPED")) return;
                require(mc.screen == guestScreen && task.get("execution").getAsString().equals(Files.readString(directory(mc).resolve("host.paused"))), "Two viewers lost the shared execution or screen");
                require(guestSelection >= 0 && guestSelection == (int) field(guestScreen, "selectedTask"), "Remote command reset the task selection");
                var rows = (java.util.List<?>) field(field(guestScreen, "localTasks"), "tasks");
                require(field(rows.get(2), "state").equals("cancelled") && field(rows.get(0), "state").equals("stopped"),
                        "Stopped and unstarted tasks must have distinct badges");
                signal(mc, "guest.synced", "PASS");
                if (!signal(mc, "host.external") || summary(mc).get("stored").getAsLong() != 5777 - task.get("spent").getAsLong()) return;
                var stands = summary(mc).getAsJsonArray("stands"); require(!stands.get(0).getAsJsonObject().has("id") && stands.get(3).getAsJsonObject().has("id"), "External deployment did not converge");
                screenshot(mc, "guest-external-deployment-cache"); signal(mc, "guest.external", "PASS"); ((DollEditorScreen) mc.screen).onClose(); signal(mc, "guest.isolate", "ready"); stage++;
            }
            case 7 -> { if (!signal(mc, "host.isolate") || mc.player.distanceToSqr(80.5, -58, 2.5) > 16) return; open(mc, B); stage++; }
            case 8 -> { if (!(mc.screen instanceof RitualCoreScreen)) return; click(mc, "gui.gensokyou.doll_workshop.open", false); stage++; }
            case 9 -> { if (!(mc.screen instanceof DollEditorScreen)) return; require(summary(mc).getAsJsonArray("tasks").isEmpty(), "Other ritual leaked shared tasks"); var p = (com.bitsson.gensokyou.network.DollWorkshopStatePayload) field(field(mc.screen, "connection"), "opened"); require(!p.workshop().toString().equals(firstWorkshop), "Independent ritual reused identity"); screenshot(mc, "guest-independent-core"); signal(mc, "guest.permission", "ready"); stage++; }
            case 10 -> { if (!signal(mc, "host.permission") || (boolean) field(field(mc.screen, "connection"), "valid")) return; screenshot(mc, "guest-permission-expired"); ((DollEditorScreen) mc.screen).onClose(); signal(mc, "guest.reopen", "ready"); stage++; }
            case 11 -> { if (!signal(mc, "host.reopen") || mc.player.distanceToSqr(.5, -58, 2.5) > 16) return; open(mc, A); stage++; }
            case 12 -> { if (!(mc.screen instanceof RitualCoreScreen)) return; click(mc, "gui.gensokyou.doll_workshop.open", false); stage++; }
            case 13 -> { if (!(mc.screen instanceof DollEditorScreen terminal)) return; require(summary(mc).getAsJsonArray("tasks").size() == 3, "Reopen lost shared tasks"); guestScreen = terminal; signal(mc, "guest.distance", "ready"); stage++; }
            case 14 -> {
                if (!signal(mc, "host.distance")) return;
                require(mc.screen == guestScreen, "Distance expiry dismissed the standalone terminal: " + mc.screen);
                if ((boolean) field(field(guestScreen, "connection"), "valid")) return;
                screenshot(mc, "guest-distance-expired"); signal(mc, "guest.done", "PASS"); finish(mc, "guest.pass");
            }
            default -> throw new IllegalStateException("guest stage");
        }
    }
    private static ServerPlayer guestPlayer(Minecraft mc) { return mc.getSingleplayerServer().getPlayerList().getPlayers().stream().filter(p -> !p.getUUID().equals(mc.player.getUUID())).findFirst().orElseThrow(); }
    private static void command(Minecraft mc, String operation, long revision) {
        var open = (com.bitsson.gensokyou.network.DollWorkshopStatePayload) field(field(mc.screen, "connection"), "opened");
        UUID id = UUID.fromString(summary(mc).getAsJsonArray("tasks").get(2).getAsJsonObject().get("id").getAsString());
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.bitsson.gensokyou.network.DollWorkshopSubmitPayload(
                open.session(), open.workshop(), UUID.randomUUID(), operation, id, revision, "1"));
    }
    private static void teleport(ServerPlayer player, BlockPos at) { player.teleportTo(at.getX() + .5, at.getY() + 1, at.getZ() + 2.5); }
    private static void build(Minecraft mc, BlockPos at) {
        var world = mc.getSingleplayerServer().overworld(); var layout = ModelRitualLayout.forPattern(Gensokyou.id("doll_orchestration_circle"), 3).orElseThrow();
        for (var entry : layout.targets(at).entrySet()) { world.getChunkAt(entry.getKey()); world.setBlock(entry.getKey(), entry.getValue(), 2 | 16 | 32); }
        ModelRitualAssembly.bind(world, at, layout); var core = (RitualCoreBlockEntity) world.getBlockEntity(at);
        for (int i = 0; i < 20; i++) RitualCoreBlockEntity.serverTick(world, at, core.getBlockState(), core);
        core.receive(5000); ((RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().get(0))).setHeld(ModItems.DOLL.get().getDefaultInstance());
    }
    private static void open(Minecraft mc, BlockPos at) {
        if (mc.screen != null) mc.setScreen(null);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
    }
    private static void click(Minecraft mc, String key, boolean graph) {
        var screen = graph ? (Screen) field(mc.screen, "graphEditor") : mc.screen;
        String label = Component.translatable(key).getString();
        var widget = screen.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                .filter(w -> w.visible && w.active && w.getMessage().getString().equals(label)).findFirst().orElseThrow(() -> new IllegalStateException("Control missing: " + key));
        double x = widget.getX() + widget.getWidth() / 2.0, y = widget.getY() + widget.getHeight() / 2.0;
        if (mc.screen instanceof DollEditorScreen terminal) { var p = terminal.previewMousePoint(new DollEditorScreen.PreviewPoint(x, y)); x = p.x(); y = p.y(); }
        require(mc.screen.mouseClicked(x, y, 0), "Actual mouse input rejected"); mc.screen.mouseReleased(x, y, 0);
    }
    private static Object field(Object object, String name) {
        try { var f = object.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(object); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private static JsonObject summary(Minecraft mc) { return (JsonObject) field(field(mc.screen, "connection"), "summary"); }
    private static void screenshot(Minecraft mc, String name) { Screenshot.grab(mc.gameDirectory, "doll-dual-" + name + ".png", mc.getMainRenderTarget(), r -> {}); }
    private static void finish(Minecraft mc, String name) throws Exception {
        signal(mc, name, "PASS actual TCP clients: shared create, competing starts, pause/stop, selection and badges, independent library, external cache/deployment, permission/distance expiry, offline viewer");
        done = true; Gensokyou.LOGGER.info("[DOLL-DUAL] PASS {}", PHASE); mc.stop();
    }
    private static void require(boolean value, String message) { if (!value) throw new IllegalStateException(message); }
}
