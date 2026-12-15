package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.client.screen.DollEditorScreen;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.testkit.scenario.DollRelayAcceptance;
import com.bitsson.gensokyou.testkit.scenario.DollTerminalGameTests;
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
    private static String guestDraft;
    private static int inputStage;
    private static volatile com.bitsson.gensokyou.network.DollWorkshopStatePayload dispatchAck;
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
            if (++waits > 80) throw new IllegalStateException("Timed out at " + PHASE + " stage " + stage);
            if (launched && !HOST && mc.screen instanceof DisconnectedScreen)
                throw new IllegalStateException("Guest disconnected: " + mc.screen.getNarrationMessage().getString());
            if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                if (!mc.getLanguageManager().getSelected().equals("zh_cn")) {
                    if (language == null) { mc.options.languageCode = "zh_cn"; mc.getLanguageManager().setSelected("zh_cn"); language = mc.reloadResourcePacks(); }
                    if (!language.isDone()) return;
                }
                mc.options.pauseOnLostFocus = false; mc.options.guiScale().set(2); mc.resizeDisplay();
                mc.options.renderDistance().set(16); mc.options.simulationDistance().set(5);
                Files.createDirectories(directory(mc));
                if (HOST) {
                    for (String name : new String[]{"guest.edit", "guest.conflict", "guest.deleted", "guest.confirm", "host.ran", "host.flight", "guest.flight", "guest.end", "host.end"})
                        Files.deleteIfExists(directory(mc).resolve(name));
                    for (String name : new String[]{"guest.started", "host.started", "guest.paused", "host.paused", "guest.synced", "host.form", "guest.form", "guest.stale", "host.updated", "guest.expired", "dispatch.ordered"}) Files.deleteIfExists(directory(mc).resolve(name));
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
            if (stage == 22) {
                String result = DollRelayAcceptance.check(mc, HOST);
                if (result == null) return;
                signal(mc, HOST ? "host.flight" : "guest.flight", result);
                if (HOST && !signal(mc, "guest.done")) return;
                if (HOST) require(result.split(" ")[0].equals(Files.readString(directory(mc).resolve("guest.flight")).split(" ")[0]), "Relay changed identity");
                if (!HOST) signal(mc, "guest.done", "PASS");
                finish(mc, HOST ? "host.pass" : "guest.pass"); return;
            }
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
                                DollVariableRoute.graph(1, true).toString(), dim -> true);
                    });
                    return;
                }
                if (!signal(mc, "host.started")) {
                    if (!confirmInputs(mc)) return;
                    signal(mc, "host.started", "sent"); return;
                }
                if (!releaseDispatch(mc)) return;
                if (!signal(mc, "guest.started") || !signal(mc, "guest.paused")) return;
                var task = summary(mc).getAsJsonArray("tasks").get(2).getAsJsonObject();
                if (!task.get("status").getAsString().equals("PAUSED")) return;
                require(java.util.List.of("1040, -29, 0", "1041, -29, 0").contains(task.get("target").getAsString()), "Wrong form won");
                require(task.get("rev").getAsLong() == 2, "Concurrent starts must create only one execution");
                if (!signal(mc, "host.paused")) {
                    signal(mc, "host.paused", task.get("execution").getAsString());
                    command(mc, "stop", 2); stage = 14; return;
                }
            }
            case 14 -> {
                if (!signal(mc, "guest.synced") || !summary(mc).getAsJsonArray("stands").get(0).getAsJsonObject().get("custody").getAsString().equals("STAND")) return;
                if (!signal(mc, "guest.stale")) return;
                if (!signal(mc, "host.updated")) {
                    var open = (com.bitsson.gensokyou.network.DollWorkshopStatePayload) field(field(mc.screen, "connection"), "opened");
                    var task = summary(mc).getAsJsonArray("tasks").get(2).getAsJsonObject();
                    net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.bitsson.gensokyou.network.DollWorkshopSubmitPayload(
                            open.session(), open.workshop(), UUID.randomUUID(), "update", UUID.fromString(task.get("id").getAsString()), 3,
                            DollVariableRoute.graph(1, true).toString().replace("东仓往返", "西仓往返"), 1));
                    signal(mc, "host.updated", "v2"); return;
                }
                if (!signal(mc, "guest.expired")) return;
                mc.getSingleplayerServer().execute(() -> {
                    var world = mc.getSingleplayerServer().overworld(); var core = (RitualCoreBlockEntity) world.getBlockEntity(A); core.receive(777);
                    ((RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().get(0))).setHeld(ItemStack.EMPTY);
                    ((RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().get(3))).setHeld(ModItems.DOLL.get().getDefaultInstance());
                }); signal(mc, "host.external", "changed"); stage = 15;
            }
            case 15 -> {
                if (!signal(mc, "guest.edit")) return;
                ((net.minecraft.client.gui.components.EditBox) field(mc.screen, "taskSearch")).setValue("移动");
                stage++;
            }
            case 16 -> { row(mc, "edit", 0); stage++; }
            case 17 -> { rename(mc, "东山巡线"); stage++; }
            case 18 -> { click(mc, "gui.gensokyou.doll_terminal.live.update_return", true); stage++; }
            case 19 -> {
                if (!signal(mc, "guest.conflict")) return;
                require((int) field(mc.screen, "selectedTask") == 0 && field(mc.screen, "currentTaskQuery").equals(""), "Renamed task hidden");
                screenshot(mc, "rename-filter"); row(mc, "delete", 0); stage++;
            }
            case 20 -> { point(mc, 550, 340); stage++; }
            case 21 -> {
                if (!signal(mc, "guest.confirm")) return;
                var task = summary(mc).getAsJsonArray("tasks").get(1).getAsJsonObject();
                var open = (com.bitsson.gensokyou.network.DollWorkshopStatePayload) field(field(mc.screen, "connection"), "opened");
                var id = UUID.fromString(task.get("id").getAsString());
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.bitsson.gensokyou.network.DollWorkshopSubmitPayload(
                        open.session(), open.workshop(), UUID.randomUUID(), "start_inputs", id, 3, "{\"inputs\":[]}", 2));
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.bitsson.gensokyou.network.DollWorkshopSubmitPayload(
                        open.session(), open.workshop(), UUID.randomUUID(), "stop", id, 4, "2"));
                signal(mc, "host.ran", "sent"); stage = 9;
            }
            case 9 -> { if (!signal(mc, "guest.isolate")) return; mc.getSingleplayerServer().execute(() -> teleport(guestPlayer(mc), B)); signal(mc, "host.isolate", "B"); stage++; }
            case 10 -> { if (!signal(mc, "guest.permission")) return; mc.getSingleplayerServer().execute(() -> { var p = guestPlayer(mc); p.getAbilities().mayBuild = false; p.onUpdateAbilities(); }); signal(mc, "host.permission", "revoked"); stage++; }
            case 11 -> { if (!signal(mc, "guest.reopen")) return; mc.getSingleplayerServer().execute(() -> { var p = guestPlayer(mc); p.getAbilities().mayBuild = true; p.onUpdateAbilities(); teleport(p, A); }); signal(mc, "host.reopen", "A"); stage++; }
            case 12 -> { if (!signal(mc, "guest.distance")) return; mc.getSingleplayerServer().execute(() -> teleport(guestPlayer(mc), A.offset(30, 0, 0))); signal(mc, "host.distance", "far"); stage++; }
            case 13 -> {
                if (!signal(mc, "guest.end")) return;
                require(summary(mc).getAsJsonArray("tasks").size() == 2, "Lost shared library");
                screenshot(mc, "host-synchronized"); mc.screen.onClose();
                DollRelayAcceptance.begin(mc, true); stage = 22;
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
                    if (!confirmInputs(mc)) return;
                    signal(mc, "guest.started", "sent"); return;
                }
                var task = summary(mc).getAsJsonArray("tasks").get(2).getAsJsonObject();
                if (!signal(mc, "guest.paused")) {
                    if (!task.has("execution")) return;
                    if (!releaseDispatch(mc) || !signal(mc, "dispatch.ordered")) return;
                    guestScreen = (DollEditorScreen) mc.screen;
                    guestSelection = (int) field(guestScreen, "selectedTask");
                    command(mc, "pause", 1); signal(mc, "guest.paused", "sent"); return;
                }
                if (!signal(mc, "host.paused") || !signal(mc, "guest.synced") && !task.get("status").getAsString().equals("STOPPED")) return;
                require(mc.screen == guestScreen && task.get("execution").getAsString().equals(Files.readString(directory(mc).resolve("host.paused"))), "Two viewers lost the shared execution or screen");
                require(guestSelection >= 0 && guestSelection == (int) field(guestScreen, "selectedTask"), "Remote command reset the task selection");
                var rows = (java.util.List<?>) field(field(guestScreen, "localTasks"), "tasks");
                require(field(rows.get(2), "state").equals(task.get("version").getAsInt() == 1 ? "cancelled" : "stopped") && field(rows.get(0), "state").equals("stopped"),
                        "Stopped and unstarted tasks must have distinct badges");
                signal(mc, "guest.synced", "PASS");
                if (!signal(mc, "guest.stale")) {
                    if (field(mc.screen, "launch") == null) { click(mc, "gui.gensokyou.doll_terminal.live.start", false); return; }
                    DollTerminalAcceptance.fillPosition(mc, "1050", "-29", "0"); signal(mc, "guest.stale", "open v1"); return;
                }
                if (task.get("version").getAsInt() != 2) return;
                require(field(mc.screen, "launch") == null && task.get("rev").getAsLong() == 3, "Stale form remained active");
                signal(mc, "guest.expired", "PASS v2 invalidated v1 form");
                if (!signal(mc, "host.external") || summary(mc).get("stored").getAsLong() != 5777 - task.get("lastSpent").getAsLong()) return;
                var stands = summary(mc).getAsJsonArray("stands"); require(!stands.get(0).getAsJsonObject().has("id") && stands.get(3).getAsJsonObject().has("id"), "External deployment did not converge");
                screenshot(mc, "guest-external-deployment-cache"); signal(mc, "guest.external", "PASS"); row(mc, "edit", 0); stage = 15;
            }
            case 15 -> {
                rename(mc, "未提交的路线"); guestDraft = guestScreen.graphSnapshot();
                signal(mc, "guest.edit", "ready"); stage++;
            }
            case 16 -> {
                if (summary(mc).getAsJsonArray("tasks").get(0).getAsJsonObject().get("version").getAsInt() < 2) return;
                require(guestScreen.graphSnapshot().equals(guestDraft) && (boolean) field(field(mc.screen, "graphEditor"), "stale"), "Concurrent edit overwrote input");
                screenshot(mc, "edit-conflict"); signal(mc, "guest.conflict", "PASS"); stage++;
            }
            case 17 -> {
                if (summary(mc).getAsJsonArray("tasks").size() != 2) return;
                require(guestScreen.graphSnapshot().equals(guestDraft), "Delete overwrote input");
                click(mc, "gui.gensokyou.doll_terminal.live.cancel_edit", true); point(mc, 550, 340);
                signal(mc, "guest.deleted", "PASS"); stage++;
            }
            case 18 -> { row(mc, "delete", 2); signal(mc, "guest.confirm", "ready"); stage++; }
            case 19 -> {
                if (!signal(mc, "host.ran") || summary(mc).getAsJsonArray("tasks").get(1).getAsJsonObject().get("rev").getAsLong() < 5) return;
                require(field(mc.screen, "prompt") == null, "Stale delete confirmation still active");
                ((DollEditorScreen) mc.screen).onClose(); signal(mc, "guest.isolate", "ready"); stage = 7;
            }
            case 7 -> { if (!signal(mc, "host.isolate") || mc.player.distanceToSqr(80.5, -58, 2.5) > 16) return; open(mc, B); stage++; }
            case 8 -> { if (!(mc.screen instanceof RitualCoreScreen)) return; click(mc, "gui.gensokyou.doll_workshop.open", false); stage++; }
            case 9 -> { if (!(mc.screen instanceof DollEditorScreen)) return; require(summary(mc).getAsJsonArray("tasks").isEmpty(), "Other ritual leaked shared tasks"); var p = (com.bitsson.gensokyou.network.DollWorkshopStatePayload) field(field(mc.screen, "connection"), "opened"); require(!p.workshop().toString().equals(firstWorkshop), "Independent ritual reused identity"); screenshot(mc, "guest-independent-core"); signal(mc, "guest.permission", "ready"); stage++; }
            case 10 -> { if (!signal(mc, "host.permission") || (boolean) field(field(mc.screen, "connection"), "valid")) return; screenshot(mc, "guest-permission-expired"); ((DollEditorScreen) mc.screen).onClose(); signal(mc, "guest.reopen", "ready"); stage++; }
            case 11 -> { if (!signal(mc, "host.reopen") || mc.player.distanceToSqr(.5, -58, 2.5) > 16) return; open(mc, A); stage++; }
            case 12 -> { if (!(mc.screen instanceof RitualCoreScreen)) return; click(mc, "gui.gensokyou.doll_workshop.open", false); stage++; }
            case 13 -> { if (!(mc.screen instanceof DollEditorScreen terminal)) return; require(summary(mc).getAsJsonArray("tasks").size() == 2, "Reopen lost shared tasks"); guestScreen = terminal; signal(mc, "guest.distance", "ready"); stage++; }
            case 14 -> {
                if (!signal(mc, "host.distance")) return;
                require(mc.screen == guestScreen, "Distance expiry dismissed the standalone terminal: " + mc.screen);
                if ((boolean) field(field(guestScreen, "connection"), "valid")) return;
                screenshot(mc, "guest-distance-expired"); mc.screen.onClose();
                DollRelayAcceptance.begin(mc, false); signal(mc, "guest.end", "ready"); stage = 22;
            }
            default -> throw new IllegalStateException("guest stage");
        }
    }
    private static void point(Minecraft mc, double x, double y) {
        var pos = ((DollEditorScreen) mc.screen).previewMousePoint(new DollEditorScreen.PreviewPoint(x, y));
        require(mc.screen.mouseClicked(pos.x(), pos.y(), 0), "Task action miss");
        mc.screen.mouseReleased(pos.x(), pos.y(), 0);
    }
    private static void row(Minecraft mc, String action, int handle) {
        var hits = (java.util.List<?>) field(mc.screen, "taskHits");
        var hit = hits.stream().filter(h -> field(h, "action").equals(action) && field(h, "taskId").equals(handle)).findFirst().orElseThrow();
        var box = field(hit, "box"); point(mc, (int) field(box, "x") + 8, (int) field(box, "y") + 8);
    }
    private static void rename(Minecraft mc, String name) {
        var editor = field(mc.screen, "graphEditor");
        ((net.minecraft.client.gui.components.EditBox) field(editor, "nameEdit")).setValue(name);
    }
    private static ServerPlayer guestPlayer(Minecraft mc) { return mc.getSingleplayerServer().getPlayerList().getPlayers().stream().filter(p -> !p.getUUID().equals(mc.player.getUUID())).findFirst().orElseThrow(); }
    private static boolean confirmInputs(Minecraft mc) throws Exception {
        switch (inputStage) {
            case 0 -> { row(mc, "select", 2); inputStage++; }
            case 1 -> { click(mc, "gui.gensokyou.doll_terminal.live.start", false); inputStage++; }
            case 2 -> {
                if (field(mc.screen, "launch") == null) return false;
                DollTerminalAcceptance.fillPosition(mc, HOST ? "1040" : "1041", "-29", "0");
                signal(mc, HOST ? "host.form" : "guest.form", "ready"); inputStage++;
            }
            default -> {
                if (!signal(mc, HOST ? "guest.form" : "host.form")) return false;
                screenshot(mc, "filled");
                if (field(mc.screen, "launch") != null) {
                    mc.getConnection().getConnection().channel().pipeline().addBefore("packet_handler", "doll-delay-dispatch",
                            new io.netty.channel.ChannelInboundHandlerAdapter() {
                                @Override public void channelRead(io.netty.channel.ChannelHandlerContext context, Object message) throws Exception {
                                    if (message instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket packet
                                            && packet.payload() instanceof com.bitsson.gensokyou.network.DollWorkshopStatePayload data
                                            && data.kind().equals("ack") && data.code().equals("accepted")) {
                                        dispatchAck = data;
                                        return;
                                    }
                                    super.channelRead(context, message);
                                }
                            });
                    point(mc, 660, 458);
                }
                else {
                    var open = (com.bitsson.gensokyou.network.DollWorkshopStatePayload) field(field(mc.screen, "connection"), "opened");
                    UUID id = UUID.fromString(summary(mc).getAsJsonArray("tasks").get(2).getAsJsonObject().get("id").getAsString());
                    net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.bitsson.gensokyou.network.DollWorkshopSubmitPayload(
                            open.session(), open.workshop(), UUID.randomUUID(), "start_inputs", id, 0,
                            DollVariableRoute.inputs(DollVariableRoute.position(HOST ? 1040 : 1041, -29, 0)), 1));
                }
                return true;
            }
        }
        return false;
    }

    private static boolean releaseDispatch(Minecraft mc) throws Exception {
        var pipeline = mc.getConnection().getConnection().channel().pipeline();
        if (pipeline.get("doll-delay-dispatch") == null) return true;
        var task = summary(mc).getAsJsonArray("tasks").get(2).getAsJsonObject();
        if (!task.has("execution")) return false;
        if (dispatchAck == null && field(mc.screen, "startRequest") != null) return false;
        pipeline.remove("doll-delay-dispatch");
        if (dispatchAck != null) {
            var screen = (DollEditorScreen) mc.screen;
            require(field(screen, "launch") != null && dispatchAck.request().equals(field(screen, "startRequest")), "Snapshot closed pending form");
            point(mc, 660, 458);
            require(dispatchAck.request().equals(field(screen, "startRequest")), "Double confirmation sent a second request");
            screen.receive(dispatchAck); screen.receive(dispatchAck);
            require(field(screen, "launch") == null && field(screen, "startRequest") == null, "Late acknowledgement failed");
            signal(mc, "dispatch.ordered", "PASS " + PHASE + " snapshot before receipt, repeated confirm and receipt, execution=" + task.get("execution"));
        }
        return true;
    }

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
        signal(mc, name, "PASS actual TCP clients, separate input forms, competing parameterized starts, stale form after update, pause/stop, edit conflict, rename filter, remote delete, stale confirmation, independent library, external deployment, permission/distance expiry, flight relay");
        done = true; Gensokyou.LOGGER.info("[DOLL-DUAL] PASS {}", PHASE); mc.stop();
    }
    private static void require(boolean value, String message) { if (!value) throw new IllegalStateException(message); }
}
