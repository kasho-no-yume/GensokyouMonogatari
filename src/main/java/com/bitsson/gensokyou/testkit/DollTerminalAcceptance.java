package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.client.screen.DollEditorScreen;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.item.DollItem;
import com.bitsson.gensokyou.network.DollWorkshopStatePayload;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Opt-in real core/menu/network acceptance in a disposable flat world. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class DollTerminalAcceptance {
    private static final String PHASE = System.getProperty("gensokyou.dollTerminalAcceptance", "");
    private static final BlockPos AT = new BlockPos(0, -59, 0);
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static CompletableFuture<Void> languageReload;
    private static boolean launched, done;
    private static boolean runtimeCheckRequested, runtimeReloadCheckRequested, runtimeReloadCheckComplete;
    private static int stage, age;
    private static String expectedGraph;
    private static DollEditorScreen originalScreen;
    private static double cameraX, cameraY, cameraZoom;
    private static EditBox pendingInput;
    private static DollEditorScreen.PreviewPoint hoverPoint;
    private static volatile DollWorkshopStatePayload delayedUpdateAck;
    private static volatile DollWorkshopStatePayload previousRecord;
    private static net.minecraft.client.gui.components.EditBox retainedSearch;
    private static Map<String, Object> retainedView;
    private static int windowCase, saveY;
    private static String opsFirstExecution = "";
    private static final int[][] WINDOWS = {{1920,1080,2}, {1920,1080,0}, {1280,720,2}, {1280,800,0}, {2560,1080,2}};

    private DollTerminalAcceptance() { }

    @SubscribeEvent
    public static void renderHover(ScreenEvent.Render.Pre event) {
        if (hoverPoint == null || !(event.getScreen() instanceof DollEditorScreen screen)) return;
        var point = screen.previewMousePoint(hoverPoint);
        event.setCanceled(true);
        screen.render(event.getGuiGraphics(), (int) Math.round(point.x()), (int) Math.round(point.y()), event.getPartialTick());
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (PHASE.isEmpty() || PHASE.startsWith("dual-") || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.getOverlay() != null) return;
            if (PHASE.equals("reload") && mc.screen instanceof AccessibilityOnboardingScreen) {
                mc.screen.onClose();
                return;
            }
            if (PHASE.equals("reload") && mc.screen instanceof BackupConfirmScreen) {
                click(mc, "selectWorld.backupJoinSkipButton");
                return;
            }
            if (!launched && !PHASE.equals("reload") && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                if (!"zh_cn".equals(mc.getLanguageManager().getSelected())) {
                    if (languageReload == null) {
                        mc.options.languageCode = "zh_cn";
                        mc.getLanguageManager().setSelected("zh_cn");
                        languageReload = mc.reloadResourcePacks();
                    }
                    if (!languageReload.isDone()) return;
                    languageReload.join();
                }
                launched = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.guiScale().set(2);
                mc.options.renderDistance().set(PHASE.equals("flight") ? 16 : 4);
                mc.options.simulationDistance().set(5);
                mc.options.save();
                mc.resizeDisplay();
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("doll-terminal-" + UUID.randomUUID(),
                        new LevelSettings("Doll terminal acceptance", GameType.CREATIVE, false,
                                Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1701, false, false), registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            if (mc.player == null || mc.level == null) return;
            if (PHASE.equals("flight")) {
                if (com.bitsson.gensokyou.testkit.scenario.DollFlightAcceptance.tick(mc, REPORT)) finish(mc);
                return;
            }
            if (PHASE.equals("visual") || PHASE.equals("hands")) {
                if (com.bitsson.gensokyou.testkit.scenario.DollVisualAcceptance.tick(mc, REPORT)) finish(mc);
                return;
            }
            if (++age < ((PHASE.equals("variables") || PHASE.equals("operations") || PHASE.equals("sensors") || PHASE.equals("conditions")) && stage >= 3 ? 10 : stage >= 50 ? 21 : 50)) return;
            age = 0;
            mc.getToasts().clear();
            if (PHASE.equals("reload")) { reload(mc); return; }
            if (PHASE.equals("variables") && stage >= 3) { variables(mc); return; }
            if (PHASE.equals("operations") && stage >= 4) { operations(mc); return; }
            if (PHASE.equals("sensors") && stage >= 4) { sensors(mc); return; }
            if (PHASE.equals("conditions") && stage >= 4) { conditions(mc); return; }
            switch (stage++) {
                case 0 -> mc.getSingleplayerServer().execute(() -> {
                    try {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var level = player.serverLevel();
                        var layout = ModelRitualLayout.forPattern(Gensokyou.id("doll_orchestration_circle"), 3).orElseThrow();
                        for (var entry : layout.targets(AT).entrySet()) {
                            level.getChunkAt(entry.getKey());
                            level.setBlock(entry.getKey(), entry.getValue(), 2 | 16 | 32);
                        }
                        ModelRitualAssembly.bind(level, AT, layout);
                        player.teleportTo(.5, -58, 2.5);
                        level.setDayTime(6000);
                    } catch (Throwable error) { mc.execute(() -> fail(mc, error)); }
                });
                case 1 -> mc.getSingleplayerServer().execute(() -> {
                    try {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var level = player.serverLevel();
                        var core = (RitualCoreBlockEntity) level.getBlockEntity(AT);
                        require(core.activeMatch() != null, "Real model core did not form");
                        if (PHASE.equals("variables")) player.getInventory().setItem(4, new ItemStack(net.minecraft.world.item.Items.EMERALD, 7));
                        core.receive(123456);
                        for (int slot : new int[]{0, 3, 15}) {
                            var stand = (RitualPedestalBlockEntity) level.getBlockEntity(core.pedestalPositions().get(slot));
                            var doll = ModItems.DOLL.get().getDefaultInstance();
                            if (slot == 0 && PHASE.equals("controls")) {
                                long seed = 0;
                                while (com.bitsson.gensokyou.entity.AliceDollEntity.Appearance.randomFor(new UUID(0, seed)).color()
                                        != com.bitsson.gensokyou.entity.AliceDollEntity.ColorVariant.SILVER) seed++;
                                doll.set(com.bitsson.gensokyou.registry.ModDataComponents.DOLL_IDENTITY.get(),
                                        new com.bitsson.gensokyou.item.DollIdentity(UUID.randomUUID(), seed));
                            }
                            if (!PHASE.equals("baseline")) {
                                var tool = new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD);
                                tool.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Actual inventory"));
                                com.bitsson.gensokyou.item.DollInventory.EMPTY.with(9, tool)
                                        .with(10, new ItemStack(net.minecraft.world.item.Items.TORCH, 7))
                                        .with(0, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 17)).save(doll);
                            }
                            stand.setHeld(doll);
                        }
                        require(player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                                new BlockHitResult(Vec3.atCenterOf(AT), Direction.UP, AT, false)).consumesAction(),
                                "Actual core interaction rejected");
                    } catch (Throwable error) { mc.execute(() -> fail(mc, error)); }
                });
                case 2 -> {
                    require(mc.screen instanceof RitualCoreScreen, "Expected real traditional core menu: " + mc.screen);
                    capture(mc, "core");
                    click(mc, "gui.gensokyou.doll_workshop.open");
                }
                case 3 -> {
                    require(mc.screen instanceof DollEditorScreen, "Actual orchestration button did not open terminal");
                    click(mc, "gui.gensokyou.doll_terminal.tab.tasks");
                }
                case 4 -> { capture(mc, "tasks"); click(mc, "gui.gensokyou.doll_terminal.tab.editor"); }
                case 5 -> { capture(mc, "editor"); }
                case 6 -> {
                    if (PHASE.equals("baseline")) { finish(mc); return; }
                    require(summary(mc).getAsJsonArray("tasks").isEmpty(), "Empty ritual contains rehearsal tasks");
                    require(summary(mc).getAsJsonArray("stands").size() == 16, "Real T3 stand count");
                    require(JsonParser.parseString(terminal(mc).graphSnapshot()).getAsJsonObject().getAsJsonArray("nodes").size() == 2, "Default draft is not blank");
                    clickGraph(mc, "example");
                }
                case 7 -> {
                    if (PHASE.equals("layout")) {
                        capture(mc, "v2-create");
                        saveY = graphControl(mc, "graph.create").getY();
                        clickGraph(mc, "node.move");
                        expectedGraph = terminal(mc).graphSnapshot();
                        click(mc, "gui.gensokyou.doll_terminal.tab.tasks"); stage = 70;
                    }
                    else openTarget(mc);
                }
                case 70 -> {
                    require(field(field(mc.screen, "connection"), "confirmed").equals(expectedGraph), "Tab switch lost incomplete graph");
                    click(mc, "gui.gensokyou.doll_terminal.tab.editor");
                    require(terminal(mc).graphSnapshot().equals(expectedGraph), "Failed to resume unfinished graph");
                    clickGraphLive(mc, "undo");
                    click(mc, "gui.gensokyou.doll_terminal.tab.tasks"); stage = 50;
                }
                case 50 -> {
                    require(summary(mc).getAsJsonArray("tasks").isEmpty(), "Autosave created a task");
                    mc.getSingleplayerServer().execute(() -> {
                        var world = mc.getSingleplayerServer().overworld();
                        var core = (RitualCoreBlockEntity) world.getBlockEntity(AT);
                        var library = ((com.bitsson.gensokyou.ritual.doll.DollWorkshopState) core.behaviorState()).library();
                        var root = JsonParser.parseString(library.draft()).getAsJsonObject();
                        var nodes = root.getAsJsonArray("nodes");
                        var first = nodes.get(2).getAsJsonObject(); first.addProperty("y", 150);
                        var second = first.deepCopy(); second.addProperty("id", "other"); second.addProperty("y", 286);
                        nodes.get(1).getAsJsonObject().addProperty("y", 427);
                        nodes.set(2, second); nodes.add(first);
                        var edges = root.getAsJsonArray("edges");
                        var tail = edges.get(1).deepCopy().getAsJsonObject(); tail.addProperty("id", "last");
                        tail.getAsJsonArray("from").set(0, new com.google.gson.JsonPrimitive("other"));
                        edges.get(1).getAsJsonObject().getAsJsonArray("to").set(0, new com.google.gson.JsonPrimitive("other")); edges.add(tail);
                        root.addProperty("name", "东山巡线");
                        library.create(UUID.randomUUID(), library.revision(), root.toString(), d -> true);
                        var relocated = JsonParser.parseString(library.draft()).getAsJsonObject();
                        relocated.getAsJsonArray("nodes").get(2).getAsJsonObject().getAsJsonObject("values").add("target",
                                new com.bitsson.gensokyou.ritual.doll.DollWorldTarget(net.minecraft.world.level.Level.NETHER.location(),
                                        new BlockPos(57, 64, -16), Direction.UP).json());
                        library.create(UUID.randomUUID(), library.revision(), relocated.toString(), d -> true);
                    });
                }
                case 51 -> {
                    if (summary(mc).getAsJsonArray("tasks").size() != 2) { stage--; return; }
                    int[] test = WINDOWS[windowCase];
                    mc.options.guiScale().set(test[2]); mc.getWindow().setWindowed(test[0], test[1]); mc.resizeDisplay();
                }
                case 52 -> {
                    int[] test = WINDOWS[windowCase];
                    require(mc.getWindow().getWidth() == test[0] && mc.getWindow().getHeight() == test[1], "Framebuffer mismatch " + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight());
                    capture(mc, "list-" + windowCase); click(mc, "gui.gensokyou.doll_terminal.live.graph"); stage = 60;
                }
                case 60 -> {
                    verifyFlowPreview(mc, "preview-" + windowCase, 2);
                    taskAction(mc, "edit"); stage = 53;
                }
                case 53 -> {
                    require(graphControl(mc, "live.return").getY() == saveY, "Save moved");
                    clickGraph(mc, "flows"); clickGraph(mc, "actions"); openTarget(mc);
                    String before = terminal(mc).graphSnapshot();
                    coordinates(mc, "-29999980", "-", "-29999980"); clickGraph(mc, "apply");
                    require(terminal(mc).graphSnapshot().equals(before), "Incomplete coordinate accepted");
                    require(axis(mc, 1).isFocused(), "Apply stole focus from Y");
                    enter(mc, terminal(mc), axis(mc, 1), "2048"); clickGraph(mc, "apply");
                    require(terminal(mc).graphSnapshot().equals(before), "Out-of-range coordinate accepted");
                    enter(mc, terminal(mc), axis(mc, 1), "104");
                    terminal(mc).keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
                    require(axis(mc, 2).isFocused(), "Tab did not move from Y to Z");
                    clickGraph(mc, "apply");
                    var plan = com.bitsson.gensokyou.ritual.doll.DollTaskGraph.compileMovement(terminal(mc).graphSnapshot(), d -> true);
                    require(plan.size() == 2 && plan.getFirst().target().pos().equals(AT) && plan.getLast().target().pos().equals(new BlockPos(-29999980, 104, -29999980)),
                            "Duplicate destinations edited together or in array order");
                    require(graphControl(mc, "live.update_return").getY() == saveY, "Multi-step changes moved save action");
                    hoverPoint = movePoint(mc, 112, 103);
                }
                case 54 -> {
                    capture(mc, "port-out-" + windowCase);
                    hoverPoint = movePoint(mc, 112, 15); stage = 61;
                }
                case 61 -> {
                    capture(mc, "port-in-" + windowCase);
                    hoverPoint = movePoint(mc, 220, 67);
                }
                case 62 -> {
                    capture(mc, "parameter-in-" + windowCase);
                    hoverPoint = null;
                }
                case 63 -> {
                    capture(mc, "edit-" + windowCase); openTarget(mc);
                    require(axis(mc, 0).getValue().equals("-29999980") && axis(mc, 2).getValue().equals("-29999980"), "Long negative axes truncated");
                    stage = 55;
                }
                case 55 -> {
                    capture(mc, "axes-" + windowCase);
                    terminal(mc).keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                    var p = terminal(mc).previewMousePoint(new DollEditorScreen.PreviewPoint(455, 310));
                    terminal(mc).mouseScrolled(p.x(), p.y(), 0, -2);
                    clickGraphLive(mc, "cancel_edit"); clickPoint(mc, 540, 340);
                    stage = 64;
                }
                case 64 -> { taskAction(mc, "edit", 1); }
                case 65 -> {
                    require(graphControl(mc, "live.return").getY() == saveY, "Single-step save moved");
                    openTarget(mc);
                }
                case 66 -> {
                    capture(mc, "relocated-" + windowCase);
                    String before = terminal(mc).graphSnapshot();
                    coordinates(mc, "1280", "96", "-240");
                    terminal(mc).keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                    require(before.contains("minecraft:the_nether") && before.equals(terminal(mc).graphSnapshot()), "Cancel changed dimension");
                    openTarget(mc); clickGraph(mc, "apply");
                    require(!terminal(mc).graphSnapshot().contains("minecraft:the_nether"), "Explicit apply retained stale dimension");
                    clickGraphLive(mc, "cancel_edit"); clickPoint(mc, 540, 340); stage = 56;
                }
                case 56 -> { taskAction(mc, "delete"); }
                case 57 -> {
                    capture(mc, "delete-" + windowCase); terminal(mc).keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                    require(field(mc.screen, "prompt") == null, "Escape failed");
                    if (++windowCase < WINDOWS.length) stage = 51;
                    else {
                        var hits = (java.util.List<?>) field(terminal(mc), "taskHits");
                        var last = hits.stream().filter(h -> field(h, "action").equals("delete")).toList().getLast();
                        clickBox(mc, field(last, "box")); clickPoint(mc, 550, 340); clickPoint(mc, 550, 340);
                    }
                }
                case 58 -> {
                    require(summary(mc).getAsJsonArray("tasks").size() == 1 && number(mc.screen, "selectedTask") == 0, "Last deletion lost previous selection");
                    taskAction(mc, "delete"); clickPoint(mc, 550, 340);
                }
                case 59 -> {
                    require(summary(mc).getAsJsonArray("tasks").isEmpty() && number(mc.screen, "selectedTask") == -1, "Deleted row remained selected");
                    capture(mc, "empty"); REPORT.put("layoutAndDelete", "PASS"); finish(mc);
                }
                case 8 -> {
                    coordinates(mc, PHASE.equals("runtime") ? "10000" : "120", "64", "-30");
                    clickGraph(mc, "apply"); expectedGraph = terminal(mc).graphSnapshot();
                    clickGraph(mc, "create");
                }
                case 9 -> {
                    require(summary(mc).getAsJsonArray("tasks").size() == 1, "Actual create was not acknowledged");
                    require(!summary(mc).getAsJsonArray("tasks").get(0).getAsJsonObject().get("legacy").getAsBoolean(), "New task marked legacy");
                    capture(mc, "created");
                    terminal(mc).onClose();
                }
                case 10 -> {
                    require(!(mc.screen instanceof DollEditorScreen), "Confirmed close did not leave terminal");
                    openCore(mc);
                }
                case 11 -> click(mc, "gui.gensokyou.doll_workshop.open");
                case 12 -> {
                    require(summary(mc).getAsJsonArray("tasks").size() == 1, "Reopen lost task");
                    require(terminal(mc).graphSnapshot().equals(expectedGraph), "Reopen lost confirmed graph/coordinates");
                    click(mc, "gui.gensokyou.doll_terminal.tab.tasks");
                }
                case 13 -> { capture(mc, "v2-list"); click(mc, "gui.gensokyou.doll_terminal.live.graph"); }
                case 14 -> {
                    verifyFlowPreview(mc, "view-graph", 1);
                    require(terminal(mc).graphSnapshot().equals(expectedGraph), "Viewing the task changed the work in progress");
                }
                case 15 -> { taskAction(mc, "edit"); stage = 40; }
                case 40 -> {
                    require(terminal(mc).graphSnapshot().equals(expectedGraph), "Original opened with a different name or graph");
                    openTarget(mc);
                    if (PHASE.equals("runtime")) coordinates(mc, "10001", "64", "-30");
                    else coordinates(mc, "1280", "96", "-240");
                    clickGraph(mc, "apply");
                }
                case 41 -> {
                    capture(mc, "v2-edit");
                    if (PHASE.equals("controls")) holdUpdateReceipt(mc);
                    clickGraphLive(mc, "update_return");
                }
                case 42 -> {
                    var tasks = summary(mc).getAsJsonArray("tasks");
                    require(tasks.size() == 1 && tasks.get(0).getAsJsonObject().get("version").getAsInt() == 2, "Update lost task identity");
                    if (PHASE.equals("controls")) {
                        mc.getConnection().getConnection().channel().pipeline().remove("doll-delay-update");
                        require(delayedUpdateAck != null && field(mc.screen, "page").toString().equals("EDITOR"), "Snapshot alone completed edit");
                        terminal(mc).receive(delayedUpdateAck);
                        require(field(mc.screen, "page").toString().equals("TASKS") && number(mc.screen, "selectedTask") == 0,
                                "Receipt following snapshot lost selection");
                        var requested = field(mc.screen, "requestedGraph");
                        var stale = new JsonObject();
                        stale.addProperty("id", tasks.get(0).getAsJsonObject().get("id").getAsString());
                        stale.addProperty("version", 1); stale.addProperty("graph", expectedGraph);
                        terminal(mc).receive(new DollWorkshopStatePayload(delayedUpdateAck.dimension(), AT, delayedUpdateAck.workshop(),
                                delayedUpdateAck.session(), delayedUpdateAck.sequence(), "task", (UUID) field(requested, "request"),
                                "", stale.toString(), ItemStack.EMPTY));
                        require(field(mc.screen, "requestedGraph") == requested && ((Map<?, ?>) field(field(mc.screen, "localTasks"), "graphs")).isEmpty(),
                                "Stale detail consumed the new request");
                        REPORT.put("snapshotBeforeReceipt", "PASS");
                    }
                    require(terminal(mc).graphSnapshot().equals(expectedGraph), "Edit polluted shared draft");
                    stage = 45;
                }
                // Row hit boxes are populated by the first list render after the delayed receipt.
                case 45 -> { taskAction(mc, "delete"); stage = 43; }
                case 43 -> {
                    capture(mc, "v2-delete");
                    terminal(mc).keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                    require(field(terminal(mc), "prompt") == null && field(terminal(mc), "submitting") == null, "Cancel must have default focus");
                    taskAction(mc, "edit");
                }
                case 44 -> { clickGraphLive(mc, "copy"); clickPoint(mc, 555, 340); stage = 16; }
                case 16 -> {
                    require(summary(mc).getAsJsonArray("tasks").size() == 2, "Save as did not create independent definition");
                    click(mc, "gui.gensokyou.doll_terminal.tab.editor");
                    originalScreen = terminal(mc);
                    var editor = graphScreen(mc);
                    var viewport = field(editor, "viewport");
                    double px = number(viewport, "x") + number(viewport, "w") / 2, py = number(viewport, "y") + number(viewport, "h") / 2;
                    var point = originalScreen.previewMousePoint(new DollEditorScreen.PreviewPoint(px, py));
                    originalScreen.mouseScrolled(point.x(), point.y(), 0, 1);
                    cameraX = (double) field(editor, "cameraX"); cameraY = (double) field(editor, "cameraY"); cameraZoom = (double) field(editor, "zoom");
                    openTarget(mc); coordinates(mc, "121", "64", "-31"); pendingInput = axis(mc, 2);
                    mc.getSingleplayerServer().execute(() -> ((RitualCoreBlockEntity) mc.getSingleplayerServer().overworld().getBlockEntity(AT)).receive(23));
                }
                case 17 -> {
                    require(terminal(mc) == originalScreen, "Refresh recreated the Screen");
                    var editor = graphScreen(mc);
                    require((double) field(editor, "cameraX") == cameraX && (double) field(editor, "cameraY") == cameraY
                            && (double) field(editor, "zoom") == cameraZoom, "Refresh reset canvas camera");
                    require(pendingInput == axis(mc, 2) && pendingInput.getValue().equals("-31") && pendingInput.isFocused()
                            && axis(mc, 0).getValue().equals("121") && axis(mc, 1).getValue().equals("64"), "Refresh overwrote modal input/focus");
                    capture(mc, "input-refresh"); editor.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                    click(mc, "gui.gensokyou.doll_terminal.tab.tasks");
                }
                case 18 -> {
                    // Actual tray hit at authored stand 4, in the unchanged 960x540 layout.
                    var hits = (java.util.List<?>) field(terminal(mc), "coreHits");
                    Object hit = hits.stream().filter(v -> number(v, "number") == 4).findFirst().orElseThrow();
                    clickBox(mc, field(hit, "box"));
                }
                case 19 -> {
                    require(((java.util.Map<?, ?>) field(terminal(mc), "dollDetails")).containsKey(4), "Real inventory detail was not received");
                    capture(mc, "inventory");
                    REPORT.put("realCreateReopenViewCopy", "PASS"); REPORT.put("refreshCameraFocusInput", "PASS"); REPORT.put("elevenSlotDetail", "PASS");
                }
                case 20 -> {
                    String filterLabel = Component.translatable("gui.gensokyou.doll_terminal.filter.stopped").getString();
                    var filter = terminal(mc).children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                            .filter(widget -> widget.getMessage().getString().startsWith(filterLabel + "  ")).findFirst().orElseThrow();
                    clickPoint(mc, filter.getX() + 3, filter.getY() + 3);
                    retainedSearch = (net.minecraft.client.gui.components.EditBox) field(terminal(mc), "taskSearch");
                    enter(mc, terminal(mc), retainedSearch, "移动");
                    Object scroll = field(terminal(mc), "taskDetailScrollBox");
                    var point = terminal(mc).previewMousePoint(new DollEditorScreen.PreviewPoint(number(scroll, "x") + 5, number(scroll, "y") + 5));
                    terminal(mc).mouseScrolled(point.x(), point.y(), 0, -2);
                }
                case 21 -> {
                    require((int) field(terminal(mc), "taskFilter") == 5, "Actual task filter did not change");
                    retainedView = new LinkedHashMap<>();
                    for (String key : new String[]{"page", "selectedTask", "selectedDoll", "taskFilter", "taskScroll", "dollScroll", "detailScroll", "currentTaskQuery"})
                        retainedView.put(key, field(terminal(mc), key));
                    mc.getSingleplayerServer().execute(() -> {
                        var world = mc.getSingleplayerServer().overworld(); var core = (RitualCoreBlockEntity) world.getBlockEntity(AT);
                        var stand = (RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().get(3));
                        ItemStack doll = stand.getHeld().copy();
                        com.bitsson.gensokyou.item.DollInventory.load(doll).with(0, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 19)).save(doll);
                        stand.takeHeld(); stand.setHeld(doll); core.receive(5);
                    });
                }
                case 22 -> {
                    for (var entry : retainedView.entrySet()) require(entry.getValue().equals(field(terminal(mc), entry.getKey())), "Refresh changed " + entry.getKey());
                    require(retainedSearch == field(terminal(mc), "taskSearch") && retainedSearch.isFocused(), "Refresh rebuilt focused task search");
                    var doll = (ItemStack) ((Map<?, ?>) field(terminal(mc), "dollDetails")).get(4);
                    require(com.bitsson.gensokyou.item.DollInventory.load(doll).get(0).getCount() == 19, "Selected inventory did not refresh after external edit");
                    delayedResponses(mc); capture(mc, "search-inventory-refresh");
                    REPORT.put("refreshSelectionFilterSearchScroll", "PASS"); REPORT.put("staleAndOtherInstanceResponses", "PASS");
                    mc.getSingleplayerServer().execute(() -> {
                        var world = mc.getSingleplayerServer().overworld(); var core = (RitualCoreBlockEntity) world.getBlockEntity(AT);
                        var dollItem = ModItems.DOLL.get().getDefaultInstance();
                        if (PHASE.equals("controls")) {
                            long seed = 0;
                            while (com.bitsson.gensokyou.entity.AliceDollEntity.Appearance.randomFor(new UUID(0, seed)).color()
                                    != com.bitsson.gensokyou.entity.AliceDollEntity.ColorVariant.VIOLET) seed++;
                            dollItem.set(com.bitsson.gensokyou.registry.ModDataComponents.DOLL_IDENTITY.get(),
                                    new com.bitsson.gensokyou.item.DollIdentity(UUID.randomUUID(), seed));
                        }
                        com.bitsson.gensokyou.item.DollInventory.EMPTY.with(0, new ItemStack(net.minecraft.world.item.Items.EMERALD, 5)).save(dollItem);
                        var stand = (RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().get(3));
                        stand.takeHeld(); stand.setHeld(dollItem);
                    });
                }
                case 23 -> {
                    var doll = (ItemStack) ((Map<?, ?>) field(terminal(mc), "dollDetails")).get(4);
                    require(doll != null && com.bitsson.gensokyou.item.DollInventory.load(doll).get(0).is(net.minecraft.world.item.Items.EMERALD), "Replacement doll retained stale inventory");
                    REPORT.put("selectedDollInventoryAndReplacementRefresh", "PASS");
                    if (PHASE.equals("runtime") || PHASE.equals("controls")) startFirstTask(mc);
                    else finish(mc);
                }
                case 24 -> {
                    if (PHASE.equals("controls")) {
                        capture(mc, "violet-replacement");
                        require(terminal(mc) == originalScreen, "Run receipt reset the screen");
                        var hits = (java.util.List<?>) field(terminal(mc), "coreHits");
                        clickBox(mc, field(hits.stream().filter(v -> number(v, "number") == 1).findFirst().orElseThrow(), "box"));
                        require(!((Map<?, ?>) field(terminal(mc), "dollDetails")).containsKey(1), "Unrequested inventory was fabricated");
                    } else if (!runtimeCheckRequested) captureRuntimeCheckpoint(mc);
                }
                case 25 -> {
                    var doll = (ItemStack) ((Map<?, ?>) field(terminal(mc), "dollDetails")).get(1);
                    var stand = summary(mc).getAsJsonArray("stands").get(0).getAsJsonObject();
                    require(doll != null && stand.get("custody").getAsString().equals("REMOTE")
                            && DollItem.uuid(doll).toString().equals(stand.get("id").getAsString())
                            && DollItem.getSlot(doll, 0).getCount() == 17 && DollItem.getSlot(doll, 10).getCount() == 7
                            && DollItem.getSlot(doll, 9).getHoverName().getString().equals("Actual inventory"), "Lost remote component inventory");
                    capture(mc, "silver-remote"); click(mc, "gui.gensokyou.doll_terminal.pause_all");
                }
                case 26 -> {
                    require(summary(mc).getAsJsonArray("tasks").get(0).getAsJsonObject().get("status").getAsString().equals("PAUSED"), "Pause all button rejected");
                    require(terminal(mc) == originalScreen && number(terminal(mc), "selectedDoll") == 1, "Pause reset selection");
                    capture(mc, "paused"); REPORT.put("silverRemoteAndPauseAll", "PASS");
                    int selected = number(terminal(mc), "selectedTask");
                    click(mc, "gui.gensokyou.doll_terminal.local.back_to_task");
                    require(number(terminal(mc), "selectedDoll") == 0 && number(terminal(mc), "selectedTask") == selected,
                            "Returning from a stand lost the selected task");
                    REPORT.put("returnToSelectedTask", "PASS");
                    var all = terminal(mc).children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                            .filter(w -> w.getMessage().getString().startsWith(Component.translatable("gui.gensokyou.doll_terminal.filter.all").getString() + "  "))
                            .findFirst().orElseThrow();
                    clickPoint(mc, all.getX() + 3, all.getY() + 3);
                }
                case 27 -> taskAction(mc, "stop");
                case 28 -> taskAction(mc, "edit");
                case 29 -> {
                    openTarget(mc); coordinates(mc, "1234", "96", "-240"); clickGraph(mc, "apply");
                    clickGraphLive(mc, "update_return");
                }
                case 30 -> {
                    var task = summary(mc).getAsJsonArray("tasks").get(0).getAsJsonObject();
                    require(task.get("version").getAsInt() == 3 && task.get("runVersion").getAsInt() == 2
                            && task.get("status").getAsString().equals("UNSTARTED") && task.get("lastSpent").getAsInt() == 1,
                            "Missing previous run or current definition");
                    capture(mc, "updated-with-record");
                    click(mc, "gui.gensokyou.doll_terminal.live.graph");
                }
                case 31 -> {
                    var preview = field(mc.screen, "flowPreview");
                    var current = (String) field(field(preview, "task"), "name");
                    var source = (String) ((Map<?, ?>) field(field(mc.screen, "localTasks"), "graphs")).get(0);
                    require(!current.isBlank() && DollTaskGraph.compileMovement(source, d -> true).getFirst().target().pos().getX() == 1234,
                            "Preview cached an old definition");
                    terminal(mc).receive(delayedUpdateAck);
                    require(field(mc.screen, "flowPreview") == preview, "Repeated old receipt dismissed newer view");
                    verifyFlowPreview(mc, "updated-preview", 1);
                    click(mc, "gui.gensokyou.doll_terminal.live.log");
                }
                case 32 -> {
                    require((boolean) field(graphScreen(mc), "readOnly")
                            && DollTaskGraph.compileMovement(terminal(mc).graphSnapshot(), d -> true).getFirst().target().pos().getX() == 1280,
                            "Run record followed the edited definition");
                    capture(mc, "previous-run"); clickGraphLive(mc, "return");
                    REPORT.put("definitionAndRunVersions", "PASS"); finish(mc);
                }
                default -> throw new IllegalStateException("Unknown acceptance stage");
            }
        } catch (Throwable error) { fail(mc, error); }
    }

    private static JsonObject allValues() {
        var graph = DollVariableRoute.graph(3, false);
        var types = java.util.List.of("list<item>", "number", "string", "item_type", "item");
        var values = java.util.List.of("[{\"id\":\"minecraft:sand\",\"count\":32},{\"id\":\"minecraft:coal\",\"count\":4},{\"id\":\"minecraft:sand\",\"count\":32}]",
                "-3.25", "\" 0012 东仓 02 " + "巡查记录 ".repeat(70) + "\"", "\"minecraft:sand\"", "{\"id\":\"minecraft:sand\",\"count\":96}");
        for (int i = 0; i < types.size(); i++) {
            var fields = DollVariableRoute.node(graph, "v" + i, "declare_variable", 530, 10 + i * 125);
            fields.addProperty("name", java.util.List.of("补给", "高度", "备注", "材料", "用量").get(i));
            fields.addProperty("type", types.get(i)); fields.addProperty("parameter", true);
            fields.add("initial", JsonParser.parseString(values.get(i)));
            DollVariableRoute.node(graph, "r" + i, "read_variable", 750, 10 + i * 125).addProperty("ref", "v" + i);
        }
        graph.addProperty("name", "六类入参"); return graph;
    }

    private static DollEditorScreen.PreviewPoint variablePoint(Minecraft mc, int x, int y) {
        var editor = graphScreen(mc); var viewport = field(editor, "viewport"); double zoom = (double) field(editor, "zoom");
        return new DollEditorScreen.PreviewPoint(number(viewport, "x") + (double) field(editor, "cameraX") + x * zoom,
                number(viewport, "y") + (double) field(editor, "cameraY") + y * zoom);
    }

    private static void variableClick(Minecraft mc, int x, int y) {
        var p = variablePoint(mc, x, y); clickPoint(mc, p.x(), p.y());
    }

    private static void variables(Minecraft mc) throws Exception {
        var screen = terminal(mc);
        var tasks = summary(mc).getAsJsonArray("tasks");
        switch (stage++) {
            case 3 -> {
                clickGraph(mc, "flows"); clickGraph(mc, "node.declare_variable");
                require(screen.graphSnapshot().contains("declare_variable"), "Flow palette did not add declaration");
                var definition = JsonParser.parseString(screen.graphSnapshot()).getAsJsonObject().getAsJsonArray("nodes").get(2).getAsJsonObject();
                variableClick(mc, definition.get("x").getAsInt() + 65, definition.get("y").getAsInt() + 52);
                stage = 39;
            }
            case 39 -> {
                var popup = field(graphScreen(mc), "variables");
                var panel = ((java.util.Deque<?>)field(popup, "stack")).peek();
                enter(mc, screen, (EditBox)field(panel, "name"), "东仓");
                for (String axis : java.util.List.of("120", "80", "-30")) {
                    screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
                    for (char c : axis.toCharArray()) screen.charTyped(c, 0);
                }
                clickPoint(mc, 315, 332); screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                var graph = DollTaskGraph.stored(screen.graphSnapshot(), false);
                require(graph.variables().parameters().getFirst().initial().json().equals(DollVariableRoute.position(120, 80, -30)), "Declaration form");
                var reader = graphControl(mc, "graph.node.read_variable");
                var from = screen.previewMousePoint(new DollEditorScreen.PreviewPoint(reader.getX() + 10, reader.getY() + 15));
                var to = screen.previewMousePoint(variablePoint(mc, 97, 171));
                screen.mouseClicked(from.x(), from.y(), 0); screen.mouseDragged(to.x(), to.y(), 0, to.x()-from.x(), to.y()-from.y());
                screen.mouseReleased(to.x(), to.y(), 0);
                require(screen.graphSnapshot().contains("read_variable"), "Reader drag failed");
                variableClick(mc, 91, 186);
            }
            case 40 -> {
                clickPoint(mc, 390, 122);
                var doc = DollTaskGraph.stored(screen.graphSnapshot(), false);
                require(doc.nodes().getLast().values().get("ref").getAsString().equals(doc.variables().parameters().getFirst().id()), "Reader selection");
                REPORT.put("declareDragBind", "PASS");
                for (int i = 0; i < 4; i++) clickGraphLive(mc, "undo");
                require(DollTaskGraph.stored(screen.graphSnapshot(), false).nodes().size() == 2, "Undo variable placement");
                click(mc, "gui.gensokyou.doll_terminal.tab.tasks"); stage = 4;
                mc.getSingleplayerServer().execute(() -> {
                    var core = (RitualCoreBlockEntity) mc.getSingleplayerServer().overworld().getBlockEntity(AT);
                    var library = ((com.bitsson.gensokyou.ritual.doll.DollWorkshopState) core.behaviorState()).library();
                    var graph = DollVariableRoute.graph(3, false);
                    graph.getAsJsonArray("edges").asList().removeIf(e -> e.getAsJsonObject().get("type").getAsString().equals("position"));
                    library.create(UUID.randomUUID(), library.revision(), graph.toString(), d -> true);
                    library.create(UUID.randomUUID(), library.revision(), allValues().toString(), d -> true);
                });
            }
            case 4 -> { if (tasks.size() < 2) { stage--; return; } taskAction(mc, "edit"); }
            case 5 -> {
                var from = screen.previewMousePoint(variablePoint(mc, 208, 280));
                var to = screen.previewMousePoint(variablePoint(mc, 471, 172));
                screen.mouseClicked(from.x(), from.y(), 0); screen.mouseDragged(to.x(), to.y(), 0, to.x()-from.x(), to.y()-from.y());
                screen.mouseReleased(to.x(), to.y(), 0); variableClick(mc, 208, 280); variableClick(mc, 471, 448);
                var document = DollTaskGraph.stored(screen.graphSnapshot(), true);
                require(document.edges().size() == 6 && document.targets().getFirst().equals(document.targets().getLast()), "Fan-out gesture failed");
                variableClick(mc, 320, 172); variableClick(mc, 320, 172);
                require(field(graphScreen(mc), "modalKind").equals(""), "Linked field opened");
                hoverPoint = variablePoint(mc, 320, 172);
            }
            case 6 -> { capture(mc, "connected"); hoverPoint = null; variableClick(mc, 84, 93); }
            case 7 -> {
                require(field(graphScreen(mc), "variables") != null, "Declaration hit"); capture(mc, "declaration");
                screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0); clickGraphLive(mc, "update_return");
            }
            case 8 -> { if (tasks.get(0).getAsJsonObject().get("version").getAsInt() != 2) { stage--; return; } click(mc, "gui.gensokyou.doll_terminal.live.graph"); }
            case 9 -> {
                require(((java.util.List<?>)field(field(screen, "flowPreview"), "paths")).size() == 6, "Definition data paths");
                capture(mc, "defaults"); screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                click(mc, "gui.gensokyou.doll_terminal.live.start");
            }
            case 10 -> {
                fillPosition(mc, "220", "96", "-40"); capture(mc, "before-change");
                screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0); click(mc, "gui.gensokyou.doll_terminal.live.start");
            }
            case 11 -> fillPosition(mc, "220", "96", "-40");
            case 12 -> {
                capture(mc, "launch");
                mc.getConnection().getConnection().channel().pipeline().addBefore("packet_handler", "doll-observe-record",
                        new io.netty.channel.ChannelInboundHandlerAdapter() {
                            @Override public void channelRead(io.netty.channel.ChannelHandlerContext context, Object message) throws Exception {
                                if (message instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket packet
                                        && packet.payload() instanceof DollWorkshopStatePayload data && data.kind().equals("record") && previousRecord == null)
                                    previousRecord = data;
                                super.channelRead(context, message);
                            }
                        });
                clickPoint(mc, 659, 460); screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
            }
            case 13 -> {
                var route = (java.util.List<?>) field(screen, "actualRoute");
                if (route == null && tasks.get(0).getAsJsonObject().has("target")) { stage--; return; }
                require(route != null && route.size() == 3 && route.getFirst().toString().contains("220") && route.getLast().toString().contains("220"), "Actual route");
                capture(mc, "route"); click(mc, "gui.gensokyou.doll_terminal.live.log");
            }
            case 14 -> { capture(mc, "actual"); variableClick(mc, 95, 133); }
            case 15 -> {
                require(field(graphScreen(mc), "variables") != null, "Read-only value hit"); capture(mc, "values");
                screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0); clickGraphLive(mc, "return");
            }
            case 16 -> { taskAction(mc, "stop"); stage = 32; }
            case 32 -> click(mc, "gui.gensokyou.doll_terminal.live.start");
            case 33 -> { fillPosition(mc, "225", "98", "-44"); clickPoint(mc, 660, 458); }
            case 34 -> {
                var route = field(screen, "actualRoute");
                require(previousRecord != null && route != null && route.toString().contains("225"), "Same-version restart lost route");
                screen.receive(previousRecord);
                require(field(screen, "actualRoute") == route, "Late previous record replaced this execution");
                mc.getConnection().getConnection().channel().pipeline().remove("doll-observe-record");
                REPORT.put("lateRecordAfterRestart", "PASS"); taskAction(mc, "select", 1); stage = 17;
            }
            case 17 -> click(mc, "gui.gensokyou.doll_terminal.live.start");
            case 18 -> {
                var form = field(screen, "launch"); require(form != null, "Six-value form");
                capture(mc, "six"); fillPosition(mc, "230", "80", "-30");
                enter(mc, screen, launchBox(mc, 2), "-"); screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                require(field(screen, "launch") == form && launchBox(mc, 2).getValue().equals("-") && launchBox(mc, 2).isFocused(), "Invalid input lost");
                enter(mc, screen, launchBox(mc, 2), "0"); clickPoint(mc, 380, 255);
            }
            case 19 -> { capture(mc, "list"); clickPoint(mc, 398, 164); }
            case 20 -> clickPoint(mc, 360, 215);
            case 21 -> {
                var form = field(screen, "launch"); var layers = (java.util.Deque<?>) field(form, "stack");
                require(layers.size() == 4, "Nested picker");
                var search = (EditBox) field(layers.peek(), "search"); enter(mc, screen, search, "minecraft:coal");
                pendingInput = search;
            }
            case 22 -> {
                int[] test = WINDOWS[windowCase]; mc.options.guiScale().set(test[2]); mc.getWindow().setWindowed(test[0], test[1]); mc.resizeDisplay();
                if (windowCase == 3) {
                    mc.options.languageCode = "en_us"; mc.getLanguageManager().setSelected("en_us"); languageReload = mc.reloadResourcePacks();
                }
            }
            case 23 -> {
                int[] test = WINDOWS[windowCase]; require(mc.getWindow().getWidth() == test[0] && mc.getWindow().getHeight() == test[1], "Frame size");
                require(pendingInput.isFocused() && pendingInput.getValue().equals("minecraft:coal"), "Picker focus lost");
                capture(mc, "picker-" + windowCase); clickPoint(mc, 263, 164);
                if (++windowCase < WINDOWS.length) stage = 22;
            }
            case 24 -> clickPoint(mc, 660, 459);
            case 25 -> clickPoint(mc, 660, 459);
            case 26 -> { capture(mc, "changed-list"); clickPoint(mc, 602, 164); clickPoint(mc, 660, 459); }
            case 27 -> { for (int i = 0; i < 12; i++) screen.mouseScrolled(400, 300, 0, -1); }
            case 28 -> {
                capture(mc, "last");
                enter(mc, screen, launchBox(mc, 3), " 0012 仓库 "); enter(mc, screen, launchBox(mc, 5), "129");
                clickPoint(mc, 338, 261); stage = 35;
            }
            case 35 -> clickPoint(mc, 660, 121);
            case 36 -> { clickPoint(mc, 263, 164); }
            case 37 -> { capture(mc, "inventory"); clickPoint(mc, 660, 459); }
            case 38 -> {
                var sample = mc.player.getInventory().getItem(4);
                require(sample.is(net.minecraft.world.item.Items.EMERALD) && sample.getCount() == 7, "Inventory sample was consumed");
                capture(mc, "changed-inputs"); clickPoint(mc, 660, 459); stage = 29;
            }
            case 29 -> { require(tasks.get(1).getAsJsonObject().has("execution"), "Second dispatch failed"); click(mc, "gui.gensokyou.doll_terminal.live.log"); }
            case 30 -> {
                var doc = DollTaskGraph.stored(screen.graphSnapshot(), true);
                require(doc.variables().parameters().size() == 6, "Lost variable type");
                var actual = (Map<?, ?>)field(field(graphScreen(mc), "graph"), "overrides");
                require(actual.size() == 6 && actual.get("v0") instanceof com.bitsson.gensokyou.ritual.doll.DollValue.Sequence list
                        && list.items().getFirst().json().getAsJsonObject().get("count").getAsInt() == 4
                        && list.items().get(1).json().getAsJsonObject().get("id").getAsString().equals("minecraft:coal")
                        && actual.get("v1").equals(com.bitsson.gensokyou.ritual.doll.DollValue.number("0"))
                        && actual.get("v2").equals(new com.bitsson.gensokyou.ritual.doll.DollValue.Text(" 0012 仓库 "))
                        && actual.get("v3").toString().contains("emerald") && actual.get("v4").toString().contains("129")
                        && actual.get("east").toString().contains("230"), "Override mismatch: " + actual);
                capture(mc, "all-values"); variableClick(mc, 600, 351);
            }
            case 31 -> {
                require(field(graphScreen(mc), "variables") != null, "Long text detail"); capture(mc, "long-text");
                REPORT.put("route", "220,96,-40 / 0,70,0 / 220,96,-40"); REPORT.put("types", 6); finish(mc);
            }
            default -> throw new IllegalStateException("Unexpected variable stage");
        }
    }

    private static int sensorWait;

    private static void conditions(Minecraft mc) throws Exception {
        var screen = terminal(mc);
        var tasks = summary(mc).getAsJsonArray("tasks");
        require((boolean) field(field(screen, "connection"), "valid"), "Terminal lease expired");
        require(++sensorWait < 180, "Condition stage timed out: " + tasks);
        var center = new BlockPos(8, 70, 8);
        switch (stage++) {
            case 4 -> click(mc, "gui.gensokyou.doll_terminal.tab.editor");
            case 5 -> {
                clickGraph(mc, "flows"); clickGraph(mc, "node.condition");
                var doc = DollTaskGraph.stored(screen.graphSnapshot(), false);
                require(doc.nodes().size() == 4 && doc.edges().size() == 2, "Pair with two direct paths");
            }
            case 6 -> {
                capture(mc, "pair-zh");
                var doc = DollTaskGraph.stored(screen.graphSnapshot(), false);
                var test = doc.nodes().stream().filter(n -> n.kind().equals("condition")).findFirst().orElseThrow();
                variableClick(mc, (int) test.x() + 76, (int) test.y() + 66);
            }
            case 7 -> {
                require(field(graphScreen(mc), "variables") != null, "Boolean control");
                clickPoint(mc, 606, 165);
                stage = 30;
            }
            case 30 -> {
                capture(mc, "boolean-zh"); screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                var doc = DollTaskGraph.stored(screen.graphSnapshot(), false);
                var test = doc.nodes().stream().filter(n -> n.kind().equals("condition")).findFirst().orElseThrow();
                require(!test.values().get("test").getAsBoolean(), "Explicit false");
                clickGraph(mc, "actions");
                var move = graphControl(mc, "graph.node.move");
                var from = screen.previewMousePoint(new DollEditorScreen.PreviewPoint(move.getX() + 10, move.getY() + 15));
                var to = screen.previewMousePoint(variablePoint(mc, (int)test.x() + 75, (int)test.y() + 230));
                screen.mouseClicked(from.x(), from.y(), 0); screen.mouseDragged(to.x(), to.y(), 0, to.x()-from.x(), to.y()-from.y());
                screen.mouseReleased(to.x(), to.y(), 0);
                var split = DollTaskGraph.stored(screen.graphSnapshot(), false);
                require(split.edges().size() == 3 && split.edges().stream().anyMatch(e -> e.output().equals("no") && e.input().equals("no")), "Only split Yes");
            }
            case 31 -> {
                capture(mc, "insert-zh");
                clickGraphLive(mc, "undo"); clickGraphLive(mc, "undo");
                clickGraphLive(mc, "undo");
                require(DollTaskGraph.stored(screen.graphSnapshot(), false).nodes().size() == 2, "Pair undo");
                stage = 8;
                clickGraph(mc, "operations");
                require(((Map<?, ?>) field(graphScreen(mc), "palette")).keySet().containsAll(
                        com.bitsson.gensokyou.ritual.doll.DollOperations.LOGIC), "Logic palette");
                click(mc, "gui.gensokyou.doll_terminal.tab.tasks");
                mc.getSingleplayerServer().execute(() -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var core = (RitualCoreBlockEntity) level.getBlockEntity(AT);
                    var library = ((com.bitsson.gensokyou.ritual.doll.DollWorkshopState) core.behaviorState()).library();
                    for (var p : java.util.List.of(center.west(2), center.east(2)))
                        level.setBlock(p, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 2);
                    library.create(UUID.randomUUID(), library.revision(), DollConditionalRoute.choose(center).toString(), d -> true);
                    var far = DollConditionalRoute.choose(center.east(50000)); far.addProperty("name", "Remote");
                    library.create(UUID.randomUUID(), library.revision(), far.toString(), d -> true);
                });
            }
            case 8 -> {
                if (tasks.size() < 2 || !widgetReady(mc, "gui.gensokyou.doll_terminal.live.start")) { stage--; return; }
                require(tasks.get(0).getAsJsonObject().get("price").getAsInt() == 9, "Price bound");
                click(mc, "gui.gensokyou.doll_terminal.live.graph");
            }
            case 9 -> {
                if (field(screen, "flowPreview") == null) { stage--; return; }
                capture(mc, "definition-zh"); screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            }
            case 10, 15, 19 -> {
                if (!widgetReady(mc, "gui.gensokyou.doll_terminal.live.start")) { stage--; return; }
                click(mc, "gui.gensokyou.doll_terminal.live.start");
            }
            case 11, 16 -> {
                var task = tasks.get(0).getAsJsonObject();
                require(!task.get("status").getAsString().equals("FAILED"), task.toString());
                if (!task.get("status").getAsString().equals("COMPLETED")) { stage--; return; }
                require(task.get("step").getAsInt() == 5 && task.get("total").getAsInt() == 5 && task.get("spent").getAsInt() == 9, "Five steps, one movement");
                click(mc, "gui.gensokyou.doll_terminal.live.log");
            }
            case 12, 17 -> {
                if (!field(screen, "page").toString().equals("EDITOR")) { stage--; return; }
                var graph = field(graphScreen(mc), "graph");
                boolean found = stage == 13;
                require(field(graph, "choices").equals(Map.of("choice", found)), "Actual decision");
                require(field(graph, "skipped").equals(java.util.Set.of(found ? "empty" : "found")), "Skipped side");
                require(field(graph, "comparisons").equals(Map.of("choice", found ? "2 > 0" : "0 > 0")), "Actual comparison");
                var records = (java.util.List<?>) field(graph, "observations");
                require(records.size() == 3 && field(records.getLast(), "node").equals(found ? "found" : "empty"), "Selected assignment");
                var destination = (com.bitsson.gensokyou.ritual.doll.DollValue.Position) field(records.getLast(), "after");
                require(found ? destination.target().pos().equals(center.west(2)) : destination.equals(field(records.getFirst(), "after")), "Actual destination");
                REPORT.put(found ? "yes" : "no", destination.target().coordinates() + ", 5 steps, 9 spirit");
                var p = screen.previewMousePoint(variablePoint(mc, 362, 650));
                screen.mouseScrolled(p.x(), p.y(), 0, 5);
            }
            case 13 -> {
                capture(mc, "yes-zh"); clickGraphLive(mc, "return");
                mc.getSingleplayerServer().execute(() -> {
                    var level = mc.getSingleplayerServer().overworld();
                    level.removeBlock(center.west(2), false); level.removeBlock(center.east(2), false);
                });
                mc.options.languageCode = "en_us"; mc.getLanguageManager().setSelected("en_us");
                languageReload = mc.reloadResourcePacks(); mc.getWindow().setWindowed(1280, 720); mc.resizeDisplay();
            }
            case 14 -> { if (!languageReload.isDone()) { stage--; return; } languageReload.join(); }
            case 18 -> { capture(mc, "no-en"); clickGraphLive(mc, "return"); stage = 32; }
            case 32 -> { taskAction(mc, "select", 1); stage = 19; }
            case 20 -> {
                var task = tasks.get(1).getAsJsonObject();
                if (!task.get("status").getAsString().equals("FAILED")) { stage--; return; }
                require(task.get("reason").getAsString().equals("sensor_unloaded:setboxes:readboxes") && task.get("spent").getAsInt() == 2, "Upstream failure");
                click(mc, "gui.gensokyou.doll_terminal.live.log");
            }
            case 21 -> {
                if (!field(screen, "page").toString().equals("EDITOR")) { stage--; return; }
                var graph = field(graphScreen(mc), "graph");
                require(field(graph, "choices").equals(Map.of()) && field(graph, "failedSensor").equals("readboxes"), "No decision before search");
                REPORT.put("unloaded", "setboxes:readboxes, pending, 2 spirit");
                var p = screen.previewMousePoint(variablePoint(mc, 360, 460));
                screen.mouseScrolled(p.x(), p.y(), 0, 5);
            }
            case 22 -> { capture(mc, "pending-en"); clickGraphLive(mc, "return"); }
            case 23 -> taskAction(mc, "edit");
            case 24 -> {
                if (!field(screen, "page").toString().equals("EDITOR")) { stage--; return; }
                var p = screen.previewMousePoint(variablePoint(mc, 130, 550));
                screen.mouseScrolled(p.x(), p.y(), 0, 6);
                variableClick(mc, 90, 552);
            }
            case 25 -> {
                require(field(graphScreen(mc), "variables") != null, "Comparison editor");
                capture(mc, "compare-en"); screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                clickGraphLive(mc, "copy"); clickPoint(mc, 555, 340);
            }
            case 26 -> {
                if (tasks.size() < 3) { stage--; return; }
                var original = tasks.get(0).getAsJsonObject(); var copy = tasks.get(2).getAsJsonObject();
                require(original.get("spent").getAsInt() == 9 && !original.get("id").equals(copy.get("id"))
                        && copy.get("price").getAsInt() == 9 && !copy.has("execution"), "Independent copy and original history");
                REPORT.put("copy", "new definition, 9 spirit bound, original execution preserved");
                taskAction(mc, "edit", 1);
            }
            case 27 -> {
                if (!field(screen, "page").toString().equals("EDITOR")) { stage--; return; }
                var doc = DollTaskGraph.stored(screen.graphSnapshot(), true);
                require(doc.conditional() && doc.edges().size() == 18 && doc.price() == 9, "Copied graph and both paths");
                capture(mc, "copy-en"); finish(mc);
            }
            default -> throw new IllegalStateException("Unexpected condition stage");
        }
    }

    private static void sensors(Minecraft mc) throws Exception {
        var screen = terminal(mc);
        var tasks = summary(mc).getAsJsonArray("tasks");
        require((boolean)field(field(screen, "connection"), "valid"), "Terminal lease expired during sensor walkthrough");
        require(++sensorWait < 180, "Sensor stage timed out: " + tasks);
        switch (stage++) {
            case 4 -> click(mc, "gui.gensokyou.doll_terminal.tab.editor");
            case 5 -> {
                var palette = (Map<?, ?>) field(graphScreen(mc), "palette");
                require(palette.keySet().containsAll(com.bitsson.gensokyou.ritual.doll.DollSensors.KINDS), "Missing sensors");
                var clip = field(graphScreen(mc), "paletteClip");
                var p = screen.previewMousePoint(new DollEditorScreen.PreviewPoint(number(clip, "x") + 45, number(clip, "y") + 40));
                screen.mouseScrolled(p.x(), p.y(), 0, -6);
            }
            case 6 -> {
                capture(mc, "palette-zh"); clickGraph(mc, "node.sensor_chests");
                var doc = DollTaskGraph.stored(screen.graphSnapshot(), false);
                var node = doc.nodes().stream().filter(n -> n.kind().equals("sensor_chests")).findFirst().orElseThrow();
                require(node.values().get("radius").getAsInt() == 4 && node.values().get("limit").getAsInt() == 8, "Search defaults");
                variableClick(mc, (int)node.x() + 62, (int)node.y() + 50);
            }
            case 7 -> {
                require(field(graphScreen(mc), "variables") != null, "Search editor");
                capture(mc, "search-zh");
                screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0); clickGraphLive(mc, "undo");
                click(mc, "gui.gensokyou.doll_terminal.tab.tasks");
                mc.getSingleplayerServer().execute(() -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var core = (RitualCoreBlockEntity) level.getBlockEntity(AT);
                    var library = ((com.bitsson.gensokyou.ritual.doll.DollWorkshopState) core.behaviorState()).library();
                    var center = new BlockPos(8, 70, 8);
                    for (var pos : java.util.List.of(center.west(2), center.east(2), center.above(4)))
                        level.setBlock(pos, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 2);
                    library.create(UUID.randomUUID(), library.revision(), DollSensorRoute.nearby(center, 2).toString(), d -> true);
                    var far = DollSensorRoute.nearby(center.east(50000), 8);
                    far.addProperty("name", "Remote search");
                    library.create(UUID.randomUUID(), library.revision(), far.toString(), d -> true);
                });
            }
            case 8 -> {
                if (tasks.isEmpty() || !widgetReady(mc, "gui.gensokyou.doll_terminal.live.start")) { stage--; return; }
                require(tasks.get(0).getAsJsonObject().get("price").getAsInt() == 10, "Five work steps plus five spirit");
                click(mc, "gui.gensokyou.doll_terminal.live.start");
            }
            case 9 -> {
                var task = tasks.get(0).getAsJsonObject();
                require(!task.get("status").getAsString().equals("FAILED"), task.toString());
                if (task.get("step").getAsInt() == 4 && task.has("target")) {
                    require(task.get("target").getAsString().equals("6, 70, 8"), "Closest chest");
                    REPORT.put("nearest", "6, 70, 8");
                }
                if (task.get("step").getAsInt() == 5 && task.has("target")) REPORT.put("home", task.get("target").getAsString());
                if (!task.get("status").getAsString().equals("COMPLETED")) { stage--; return; }
                require(REPORT.containsKey("nearest") && REPORT.containsKey("home") && task.get("spent").getAsInt() == 10, "Return to start");
                click(mc, "gui.gensokyou.doll_terminal.live.log");
            }
            case 10 -> {
                if (!field(screen, "page").toString().equals("EDITOR")) { stage--; return; }
                var editor = graphScreen(mc);
                var readings = (java.util.List<?>) field(field(editor, "graph"), "readings");
                require(readings.size() == 3 && (boolean) field(readings.getLast(), "truncated"), "Ordered readings");
                var p = screen.previewMousePoint(variablePoint(mc, 108, 466));
                double old = (double) field(editor, "zoom");
                screen.mouseScrolled(p.x(), p.y(), 0, 4);
                require((double) field(editor, "zoom") > old, "Record zoom");
            }
            case 11 -> { capture(mc, "record-zh"); variableClick(mc, 108, 466); }
            case 12 -> {
                require(field(graphScreen(mc), "variables") != null, "Reading details");
                capture(mc, "detail-zh");
                mc.options.languageCode = "en_us"; mc.getLanguageManager().setSelected("en_us");
                languageReload = mc.reloadResourcePacks();
                mc.getWindow().setWindowed(1280, 720); mc.resizeDisplay();
            }
            case 13 -> {
                if (!languageReload.isDone()) { stage--; return; }
                languageReload.join();
                if (field(graphScreen(mc), "variables") == null) variableClick(mc, 108, 466);
            }
            case 14 -> {
                require(field(graphScreen(mc), "variables") != null, "Reading dialog after resize");
                capture(mc, "detail-en"); screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            }
            case 15 -> {
                require(tasks.get(0).getAsJsonObject().get("spent").getAsInt() == 10, "Viewing charged again");
                capture(mc, "record-en"); clickGraphLive(mc, "return");
                mc.getSingleplayerServer().execute(() -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var center = new BlockPos(8, 70, 8);
                    for (var pos : java.util.List.of(center.west(2), center.east(2), center.above(4))) level.removeBlock(pos, false);
                });
            }
            case 16 -> {
                if (!widgetReady(mc, "gui.gensokyou.doll_terminal.live.start")) { stage--; return; }
                click(mc, "gui.gensokyou.doll_terminal.live.start");
            }
            case 17 -> {
                var job = tasks.get(0).getAsJsonObject();
                if (!job.get("status").getAsString().equals("FAILED")) { stage--; return; }
                require(job.get("reason").getAsString().equals("expr_index:visit:nearest:1:0") && job.get("spent").getAsInt() == 8,
                        "Paid empty search, no move");
                capture(mc, "empty-en"); click(mc, "gui.gensokyou.doll_terminal.live.log");
            }
            case 18 -> {
                if (!field(screen, "page").toString().equals("EDITOR")) { stage--; return; }
                var readings = (java.util.List<?>) field(field(graphScreen(mc), "graph"), "readings");
                var list = (com.bitsson.gensokyou.ritual.doll.DollValue.Sequence) field(readings.getLast(), "value");
                require(list.items().isEmpty() && list.element().equals("position"), "Typed empty list");
                REPORT.put("empty", "step 4, item 1 of 0, spent 8"); clickGraphLive(mc, "return");
            }
            case 19 -> taskAction(mc, "select", 1);
            case 20 -> {
                if (!widgetReady(mc, "gui.gensokyou.doll_terminal.live.start")) { stage--; return; }
                click(mc, "gui.gensokyou.doll_terminal.live.start");
            }
            case 21 -> {
                var job = tasks.get(1).getAsJsonObject();
                if (!job.get("status").getAsString().equals("FAILED")) { stage--; return; }
                require(job.get("reason").getAsString().equals("sensor_unloaded:setboxes:readboxes") && job.get("spent").getAsInt() == 4,
                        "Incomplete coverage before search fee");
                REPORT.put("unloaded", "step 3, spent 4"); capture(mc, "unloaded-en");
                click(mc, "gui.gensokyou.doll_terminal.live.log");
            }
            case 22 -> {
                if (!field(screen, "page").toString().equals("EDITOR")) { stage--; return; }
                var graph = field(graphScreen(mc), "graph");
                require(field(graph, "failedSensor").equals("readboxes") && ((java.util.List<?>) field(graph, "readings")).size() == 2,
                        "Failure did not identify search");
                variableClick(mc, 108, 466);
            }
            case 23 -> {
                require(field(graphScreen(mc), "variables") != null, "Failure detail");
                capture(mc, "unloaded-detail-en"); finish(mc);
            }
            default -> throw new IllegalStateException("Unexpected sensor stage");
        }
    }

    private static void operations(Minecraft mc) throws Exception {
        var screen = terminal(mc);
        var tasks = summary(mc).getAsJsonArray("tasks");
        switch (stage++) {
            case 4 -> click(mc, "gui.gensokyou.doll_terminal.tab.editor");
            case 5 -> {
                require(screen != null, "terminal");
                clickGraph(mc, "operations");
                clickGraph(mc, "node.op_position");
                var document = DollTaskGraph.stored(screen.graphSnapshot(), false);
                require(document.operations() && document.nodes().stream().anyMatch(node -> node.kind().equals("op_position")),
                        "Operations palette did not add position card");
                var node = document.nodes().stream().filter(entry -> entry.kind().equals("op_position")).findFirst().orElseThrow();
                variableClick(mc, (int) node.x() + 40, (int) node.y() + 30);
            }
            case 6 -> {
                require(field(graphScreen(mc), "variables") != null, "Operation card dialog did not open");
                capture(mc, "operations-card");
                screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                clickGraphLive(mc, "undo");
                click(mc, "gui.gensokyou.doll_terminal.tab.tasks");
                mc.getSingleplayerServer().execute(() -> {
                    var core = (RitualCoreBlockEntity) mc.getSingleplayerServer().overworld().getBlockEntity(AT);
                    var library = ((com.bitsson.gensokyou.ritual.doll.DollWorkshopState) core.behaviorState()).library();
                    library.create(UUID.randomUUID(), library.revision(), DollOperationRoute.cruiseSource(80), d -> true);
                });
            }
            case 7 -> {
                if (tasks.isEmpty() || !field(screen, "page").toString().equals("TASKS")) { stage--; return; }
                if (!widgetReady(mc, "gui.gensokyou.doll_terminal.live.start")) { stage--; return; }
                click(mc, "gui.gensokyou.doll_terminal.live.start");
            }
            case 8 -> {
                require(field(screen, "launch") != null, "Launch form for operation task");
                enter(mc, screen, launchBox(mc, 0), "90");
                clickPoint(mc, 661, 458);
            }
            case 9 -> {
                var task = tasks.get(0).getAsJsonObject();
                if (!task.get("status").getAsString().equals("COMPLETED")) { stage--; return; }
                click(mc, "gui.gensokyou.doll_terminal.live.log");
            }
            case 10 -> {
                if (!field(screen, "page").toString().equals("EDITOR")) { stage--; return; }
                var summary = String.valueOf(field(graphScreen(mc), "recordSummary"));
                if (!summary.contains("→")) { stage--; return; }
                var route = recordedRoute(mc);
                require(route.size() == 2 && route.getFirst().target().coordinates().equals("120, 90, -30")
                        && route.getLast().target().coordinates().equals("120, 106, -30"), "Launch override route: " + route);
                require(summary.contains("90 → 106"), "Record observation: " + summary);
                require(DollTaskGraph.stored(screen.graphSnapshot(), true).operations(), "Record kept the v5 definition");
                capture(mc, "operations-record");
                REPORT.put("operationsOverride", "90→106");
                clickGraphLive(mc, "return");
            }
            case 11 -> {
                if (!field(screen, "page").toString().equals("TASKS")
                        || !widgetReady(mc, "gui.gensokyou.doll_terminal.live.start")) { stage--; return; }
                var task = tasks.get(0).getAsJsonObject();
                opsFirstExecution = task.has("execution") ? task.get("execution").getAsString() : "";
                click(mc, "gui.gensokyou.doll_terminal.live.start");
            }
            case 12 -> {
                require(field(screen, "launch") != null, "Second launch form");
                require(launchBox(mc, 0).getValue().equals("80"), "Launch form kept declaration default 80");
                clickPoint(mc, 661, 458);
            }
            case 13 -> {
                var task = tasks.get(0).getAsJsonObject();
                var execution = task.has("execution") ? task.get("execution").getAsString() : "";
                if (!task.get("status").getAsString().equals("COMPLETED") || execution.equals(opsFirstExecution)) { stage--; return; }
                click(mc, "gui.gensokyou.doll_terminal.live.log");
            }
            case 14 -> {
                if (!field(screen, "page").toString().equals("EDITOR")) { stage--; return; }
                var summary = String.valueOf(field(graphScreen(mc), "recordSummary"));
                if (!summary.contains("→")) { stage--; return; }
                var route = recordedRoute(mc);
                require(route.size() == 2 && route.getFirst().target().coordinates().equals("120, 80, -30")
                        && route.getLast().target().coordinates().equals("120, 96, -30"), "Default route: " + route);
                require(summary.contains("80 → 96"), "Default record observation");
                capture(mc, "operations-default");
                REPORT.put("operationsDefault", "80→96");
                REPORT.put("operationsResult", "PASS");
                finish(mc);
            }
            default -> throw new IllegalStateException("Unexpected operations stage");
        }
    }

    @SuppressWarnings("unchecked")
    private static java.util.List<DollTaskGraph.Move> recordedRoute(Minecraft mc) {
        var editor = graphScreen(mc);
        var overrides = (Map<String, com.bitsson.gensokyou.ritual.doll.DollValue>) field(field(editor, "graph"), "overrides");
        return DollTaskGraph.stored(terminal(mc).graphSnapshot(), true).movement(overrides);
    }

    private static EditBox launchBox(Minecraft mc, int index) {
        var layers = (java.util.Deque<?>) field(field(mc.screen, "launch"), "stack");
        var input = ((java.util.List<?>) field(layers.peek(), "fields")).get(index);
        return (EditBox) ((java.util.List<?>) field(input, "boxes")).getFirst();
    }

    static void fillPosition(Minecraft mc, String x, String y, String z) {
        var form = field(mc.screen, "launch"); var layers = (java.util.Deque<?>) field(form, "stack");
        var first = ((java.util.List<?>) field(layers.peek(), "fields")).getFirst();
        var axes = (java.util.List<?>) field(first, "boxes");
        require(((EditBox) axes.getFirst()).getValue().equals("120"), "Form retained previous override");
        for (int i = 0; i < 3; i++) enter(mc, terminal(mc), (EditBox) axes.get(i), java.util.List.of(x,y,z).get(i));
    }

    private static void click(Minecraft mc, String key) {
        String label = Component.translatable(key).getString();
        var widget = mc.screen.children().stream().filter(AbstractWidget.class::isInstance)
                .map(AbstractWidget.class::cast).filter(w -> w.visible && w.active && w.getMessage().getString().equals(label))
                .findFirst().orElseThrow(() -> new IllegalStateException("Actual button missing: " + key));
        double x = widget.getX() + widget.getWidth() / 2.0, y = widget.getY() + widget.getHeight() / 2.0;
        if (mc.screen instanceof DollEditorScreen terminal) {
            var point = terminal.previewMousePoint(new DollEditorScreen.PreviewPoint(x, y));
            x = point.x(); y = point.y();
        }
        require(mc.screen.mouseClicked(x, y, 0), "Button did not receive mouse click: " + key);
        mc.screen.mouseReleased(x, y, 0);
    }

    private static DollEditorScreen terminal(Minecraft mc) {
        if (mc.screen instanceof DollEditorScreen screen) return screen;
        throw new IllegalStateException("Expected actual terminal, got " + mc.screen);
    }
    private static net.minecraft.client.gui.screens.Screen graphScreen(Minecraft mc) {
        return (net.minecraft.client.gui.screens.Screen) field(terminal(mc), "graphEditor");
    }
    private static JsonObject summary(Minecraft mc) { return (JsonObject) field(field(terminal(mc), "connection"), "summary"); }
    private static Object field(Object value, String name) {
        try { var f = value.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(value); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private static int number(Object value, String name) { return ((Number) field(value, name)).intValue(); }
    private static void clickGraph(Minecraft mc, String key) {
        clickGraphKey(mc, "graph." + key);
    }
    private static void clickGraphLive(Minecraft mc, String key) { clickGraphKey(mc, "live." + key); }
    private static void clickGraphKey(Minecraft mc, String key) {
        var widget = graphControl(mc, key);
        clickPoint(mc, widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0);
    }
    private static AbstractWidget graphControl(Minecraft mc, String key) {
        String label = Component.translatable("gui.gensokyou.doll_terminal." + key).getString();
        return graphScreen(mc).children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                .filter(w -> w.visible && w.active && w.getMessage().getString().equals(label)).findFirst().orElseThrow(() -> new IllegalStateException("Graph control missing: " + key));
    }
    private static void clickPoint(Minecraft mc, double x, double y) {
        var point = terminal(mc).previewMousePoint(new DollEditorScreen.PreviewPoint(x, y));
        require(mc.screen.mouseClicked(point.x(), point.y(), 0), "Real input did not hit control");
        mc.screen.mouseReleased(point.x(), point.y(), 0);
    }
    private static void clickBox(Minecraft mc, Object box) { clickPoint(mc, number(box, "x") + number(box, "w") / 2.0, number(box, "y") + number(box, "h") / 2.0); }
    private static void openTarget(Minecraft mc) {
        var point = movePoint(mc, 110, 67);
        clickPoint(mc, point.x(), point.y());
    }
    private static DollEditorScreen.PreviewPoint movePoint(Minecraft mc, int offsetX, int offsetY) {
        var root = JsonParser.parseString(terminal(mc).graphSnapshot()).getAsJsonObject();
        var move = root.getAsJsonArray("nodes").asList().stream().map(v -> v.getAsJsonObject()).filter(n -> n.get("kind").getAsString().equals("move")).findFirst().orElseThrow();
        var editor = graphScreen(mc); var viewport = field(editor, "viewport"); double zoom = (double) field(editor, "zoom");
        double x = number(viewport, "x") + (double) field(editor, "cameraX") + (move.get("x").getAsDouble() + offsetX) * zoom;
        double y = number(viewport, "y") + (double) field(editor, "cameraY") + (move.get("y").getAsDouble() + offsetY) * zoom;
        return new DollEditorScreen.PreviewPoint(x, y);
    }
    private static EditBox axis(Minecraft mc, int index) {
        var fields = (java.util.List<?>) field(graphScreen(mc), "parameterEdits");
        require(fields.size() == 3, "Expected separate X/Y/Z fields");
        return (EditBox) fields.get(index);
    }
    private static void coordinates(Minecraft mc, String x, String y, String z) {
        enter(mc, terminal(mc), axis(mc, 0), x);
        enter(mc, terminal(mc), axis(mc, 1), y);
        enter(mc, terminal(mc), axis(mc, 2), z);
    }
    private static void verifyFlowPreview(Minecraft mc, String shot, int steps) {
        var screen = terminal(mc);
        var preview = field(screen, "flowPreview");
        require(preview != null && field(screen, "page").toString().equals("TASKS"), "View left the task list");
        require(((java.util.List<?>) field(preview, "paths")).size() == steps + 1, "Wrong task flow");
        capture(mc, shot);
        int selected = number(screen, "selectedTask"), scroll = number(screen, "taskScroll");
        double editZoom = (double) field(graphScreen(mc), "zoom"), zoom = (double) field(preview, "zoom");
        var start = screen.previewMousePoint(new DollEditorScreen.PreviewPoint(480, 270));
        var end = screen.previewMousePoint(new DollEditorScreen.PreviewPoint(510, 290));
        screen.mouseScrolled(start.x(), start.y(), 0, 2);
        require((double) field(preview, "zoom") > zoom, "Preview zoom did not change");
        double x = (double) field(preview, "cameraX"), y = (double) field(preview, "cameraY");
        screen.mouseClicked(start.x(), start.y(), 0);
        screen.mouseDragged(end.x(), end.y(), 0, end.x() - start.x(), end.y() - start.y());
        screen.mouseReleased(end.x(), end.y(), 0);
        require(Math.abs((double) field(preview, "cameraX") - x - 30) < .01
                && Math.abs((double) field(preview, "cameraY") - y - 20) < .01, "Preview pan lost viewport transform");
        taskAction(mc, "delete");
        click(mc, "gui.gensokyou.doll_terminal.tab.editor");
        screen.keyPressed(GLFW.GLFW_KEY_DOWN, 0, 0); screen.charTyped('x', 0);
        require(field(screen, "prompt") == null && field(screen, "flowPreview") == preview, "Preview click-through");
        screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
        require(mc.screen == screen && field(screen, "flowPreview") == null && field(screen, "page").toString().equals("TASKS")
                && number(screen, "selectedTask") == selected && number(screen, "taskScroll") == scroll
                && (double) field(graphScreen(mc), "zoom") == editZoom, "Closing preview changed terminal state");
        REPORT.put("flowPreviewIsolation", "PASS");
    }
    private static void enter(Minecraft mc, net.minecraft.client.gui.screens.Screen editor, net.minecraft.client.gui.components.EditBox input, String text) {
        require(input != null, "Parameter field missing"); clickPoint(mc, input.getX() + 3, input.getY() + 3);
        editor.keyPressed(GLFW.GLFW_KEY_END, 0, 0);
        int length = input.getValue().length();
        for (int i = 0; i < length; i++) editor.keyPressed(GLFW.GLFW_KEY_BACKSPACE, 0, 0);
        for (char c : text.toCharArray()) editor.charTyped(c, 0);
        require(input.getValue().equals(text), "Actual parameter input failed");
    }
    private static void taskAction(Minecraft mc, String action) {
        taskAction(mc, action, 0);
    }
    private static boolean widgetReady(Minecraft mc, String key) {
        String label = Component.translatable(key).getString();
        return mc.screen.children().stream().filter(AbstractWidget.class::isInstance)
                .map(AbstractWidget.class::cast)
                .anyMatch(w -> w.visible && w.active && w.getMessage().getString().equals(label));
    }
    private static void taskAction(Minecraft mc, String action, int index) {
        var hits = (java.util.List<?>) field(terminal(mc), "taskHits");
        Object hit = hits.stream().filter(v -> field(v, "action").equals(action)).skip(index).findFirst().orElseThrow(); clickBox(mc, field(hit, "box"));
    }
    private static void openCore(Minecraft mc) {
        mc.getSingleplayerServer().execute(() -> {
            var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(AT), Direction.UP, AT, false));
        });
    }
    private static void reload(Minecraft mc) throws Exception {
        if (!"zh_cn".equals(mc.getLanguageManager().getSelected())) {
            if (languageReload == null) {
                mc.options.languageCode = "zh_cn"; mc.getLanguageManager().setSelected("zh_cn");
                languageReload = mc.reloadResourcePacks();
            }
            if (!languageReload.isDone()) return;
        }
        switch (stage++) {
            case 0 -> { mc.options.guiScale().set(2); mc.resizeDisplay(); openCore(mc); }
            case 1 -> click(mc, "gui.gensokyou.doll_workshop.open");
            case 2 -> {
                require(summary(mc).getAsJsonArray("tasks").size() == 2, "Disk/world reload lost definitions");
                var root = JsonParser.parseString(terminal(mc).graphSnapshot()).getAsJsonObject();
                var move = root.getAsJsonArray("nodes").asList().stream().map(v -> v.getAsJsonObject()).filter(n -> n.get("kind").getAsString().equals("move")).findFirst().orElseThrow();
                var target = com.bitsson.gensokyou.ritual.doll.DollWorldTarget.read(move.getAsJsonObject("values").getAsJsonObject("target"));
                JsonObject checkpoint = runtimeCheckpoint(mc);
                int expectedX = checkpoint == null ? 120 : 10_000;
                require(target.pos().equals(new BlockPos(expectedX, 64, -30)) && target.dimension().toString().equals("minecraft:overworld"), "Disk reload changed absolute target");
                if (checkpoint != null && !runtimeReloadCheckComplete) {
                    if (!runtimeReloadCheckRequested) checkRuntimeReload(mc, checkpoint);
                    stage = 2;
                    return;
                }
                REPORT.put("actualWorldSaveReload", "PASS"); click(mc, "gui.gensokyou.doll_terminal.tab.tasks");
            }
            case 3 -> { capture(mc, "disk-reload"); }
            case 4 -> finish(mc);
            default -> throw new IllegalStateException("reload stage");
        }
    }

    // Hold only this test world's update receipt. Let the real broadcast reach the terminal first.
    private static void holdUpdateReceipt(Minecraft mc) {
        mc.getConnection().getConnection().channel().pipeline().addBefore("packet_handler", "doll-delay-update",
                new io.netty.channel.ChannelInboundHandlerAdapter() {
                    @Override public void channelRead(io.netty.channel.ChannelHandlerContext context, Object message) throws Exception {
                        if (message instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket packet
                                && packet.payload() instanceof DollWorkshopStatePayload data && data.kind().equals("ack") && data.code().equals("updated")) {
                            delayedUpdateAck = data;
                            return;
                        }
                        super.channelRead(context, message);
                    }
                });
    }

    private static void delayedResponses(Minecraft mc) {
        Object connection = field(terminal(mc), "connection");
        var opened = (com.bitsson.gensokyou.network.DollWorkshopStatePayload) field(connection, "opened");
        long sequence = (long) field(connection, "sequence");
        JsonObject before = summary(mc).deepCopy(), stale = before.deepCopy(); stale.addProperty("stored", -1);
        terminal(mc).receive(new com.bitsson.gensokyou.network.DollWorkshopStatePayload(opened.dimension(), opened.pos(), opened.workshop(), opened.session(), sequence - 1,
                "update", UUID.randomUUID(), "", stale.toString(), ItemStack.EMPTY));
        terminal(mc).receive(new com.bitsson.gensokyou.network.DollWorkshopStatePayload(opened.dimension(), opened.pos(), UUID.randomUUID(), opened.session(), sequence + 100,
                "update", UUID.randomUUID(), "", stale.toString(), ItemStack.EMPTY));
        stale.addProperty("revision", before.get("revision").getAsLong() - 1);
        terminal(mc).receive(new DollWorkshopStatePayload(opened.dimension(), opened.pos(), opened.workshop(), opened.session(), sequence + 100,
                "update", UUID.randomUUID(), "", stale.toString(), ItemStack.EMPTY));
        var receipt = new JsonObject(); receipt.addProperty("stateRevision", Long.MAX_VALUE);
        terminal(mc).receive(new com.bitsson.gensokyou.network.DollWorkshopStatePayload(opened.dimension(), opened.pos(), opened.workshop(), opened.session(), sequence + 100,
                "ack", UUID.randomUUID(), "created", receipt.toString(), ItemStack.EMPTY));
        require(summary(mc).equals(before) && (long) field(connection, "sequence") == sequence, "Delayed or unrelated payload overwrote the current view");
    }

    private static void startFirstTask(Minecraft mc) {
        JsonObject task = summary(mc).getAsJsonArray("tasks").get(0).getAsJsonObject();
        var opened = (com.bitsson.gensokyou.network.DollWorkshopStatePayload)
                field(field(terminal(mc), "connection"), "opened");
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new com.bitsson.gensokyou.network.DollWorkshopSubmitPayload(opened.session(), opened.workshop(),
                        UUID.randomUUID(), "start", UUID.fromString(task.get("id").getAsString()),
                        task.get("rev").getAsLong(), Integer.toString(task.get("version").getAsInt())));
    }

    private static Path runtimeCheckpointPath(Minecraft mc) {
        return mc.gameDirectory.toPath().resolve("doll-terminal-runtime-expected.json");
    }

    private static JsonObject runtimeCheckpoint(Minecraft mc) throws Exception {
        Path path = runtimeCheckpointPath(mc);
        return Files.exists(path) ? JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject() : null;
    }

    private static void captureRuntimeCheckpoint(Minecraft mc) {
        runtimeCheckRequested = true;
        mc.getSingleplayerServer().execute(() -> {
            try {
                var serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                var level = serverPlayer.serverLevel();
                var core = (RitualCoreBlockEntity) level.getBlockEntity(AT);
                var snapshot = com.bitsson.gensokyou.ritual.doll.DollTerminalSessions.summary(core);
                JsonObject task = snapshot.getAsJsonArray("tasks").get(0).getAsJsonObject();
                require(task.get("status").getAsString().equals("RUNNING") && task.get("spent").getAsLong() == 1,
                        "Runtime checkpoint is not a paid in-flight execution: " + task);
                require(snapshot.get("stored").getAsLong() == 123483L && snapshot.get("reserved").getAsLong() == 0,
                        "Runtime checkpoint spirit balance is not settled at one spent node");
                var stand = (RitualPedestalBlockEntity) level.getBlockEntity(core.pedestalPositions().get(0));
                ItemStack doll = com.bitsson.gensokyou.ritual.doll.DollJobLedger.contents(stand);
                var inventory = com.bitsson.gensokyou.item.DollInventory.load(doll);
                require(stand.dollSeal() != null && stand.locked(), "Remote doll custody was not sealed before save");
                require(inventory.get(0).is(net.minecraft.world.item.Items.DIAMOND) && inventory.get(0).getCount() == 17
                                && inventory.get(9).is(net.minecraft.world.item.Items.DIAMOND_SWORD)
                                && inventory.get(10).is(net.minecraft.world.item.Items.TORCH) && inventory.get(10).getCount() == 7,
                        "Runtime checkpoint inventory components are incomplete");
                JsonObject expected = new JsonObject();
                expected.addProperty("task", task.get("id").getAsString());
                expected.addProperty("execution", task.get("execution").getAsString());
                expected.addProperty("spent", task.get("spent").getAsLong());
                expected.addProperty("stored", snapshot.get("stored").getAsLong());
                expected.addProperty("eta", task.get("eta").getAsLong());
                expected.addProperty("doll", DollItem.uuid(doll).toString());
                Files.writeString(runtimeCheckpointPath(mc), new GsonBuilder().setPrettyPrinting().create().toJson(expected), StandardCharsets.UTF_8);
                mc.execute(() -> {
                    try {
                        REPORT.put("runtimeCheckpoint", "PASS"); capture(mc, "runtime-in-flight"); finish(mc);
                    } catch (Exception error) { fail(mc, error); }
                });
            } catch (Throwable error) { mc.execute(() -> fail(mc, error)); }
        });
    }

    private static void checkRuntimeReload(Minecraft mc, JsonObject expected) {
        runtimeReloadCheckRequested = true;
        mc.getSingleplayerServer().execute(() -> {
            try {
                var serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                var level = serverPlayer.serverLevel();
                var core = (RitualCoreBlockEntity) level.getBlockEntity(AT);
                var snapshot = com.bitsson.gensokyou.ritual.doll.DollTerminalSessions.summary(core);
                JsonObject task = snapshot.getAsJsonArray("tasks").get(0).getAsJsonObject();
                require(task.get("id").getAsString().equals(expected.get("task").getAsString())
                                && task.get("execution").getAsString().equals(expected.get("execution").getAsString())
                                && task.get("status").getAsString().equals("RUNNING")
                                && task.get("spent").getAsLong() == expected.get("spent").getAsLong(),
                        "Server restart changed the in-flight execution identity or cost");
                require(snapshot.get("stored").getAsLong() == expected.get("stored").getAsLong()
                                && task.get("eta").getAsLong() < expected.get("eta").getAsLong(),
                        "Server restart changed the balance or failed to resume elapsed flight progress");
                var stand = (RitualPedestalBlockEntity) level.getBlockEntity(core.pedestalPositions().get(0));
                JsonObject standState = snapshot.getAsJsonArray("stands").get(0).getAsJsonObject();
                ItemStack doll = com.bitsson.gensokyou.ritual.doll.DollJobLedger.contents(stand);
                var inventory = com.bitsson.gensokyou.item.DollInventory.load(doll);
                require(standState.get("custody").getAsString().equals("REMOTE") && stand.locked()
                                && DollItem.uuid(doll).toString().equals(expected.get("doll").getAsString()),
                        "Server restart changed doll identity or custody ownership");
                require(inventory.get(0).is(net.minecraft.world.item.Items.DIAMOND) && inventory.get(0).getCount() == 17
                                && inventory.get(9).is(net.minecraft.world.item.Items.DIAMOND_SWORD)
                                && inventory.get(10).is(net.minecraft.world.item.Items.TORCH) && inventory.get(10).getCount() == 7,
                        "Server restart changed the authoritative eleven-slot inventory");
                mc.execute(() -> {
                    runtimeReloadCheckComplete = true; REPORT.put("runtimeProgressInventoryBalanceResume", "PASS");
                });
            } catch (Throwable error) { mc.execute(() -> fail(mc, error)); }
        });
    }

    private static void capture(Minecraft mc, String page) {
        Screenshot.grab(mc.gameDirectory, "doll-terminal-" + PHASE + "-" + page + ".png", mc.getMainRenderTarget(), result -> {});
        REPORT.put(page, mc.screen.getClass().getName());
    }

    private static void finish(Minecraft mc) throws Exception {
        REPORT.put("phase", PHASE);
        REPORT.put("framebuffer", mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight());
        REPORT.put("guiScale", mc.options.guiScale().get());
        REPORT.put("logical", mc.getWindow().getGuiScaledWidth() + "x" + mc.getWindow().getGuiScaledHeight());
        REPORT.put("fullscreen", mc.getWindow().isFullscreen());
        REPORT.put("language", mc.getLanguageManager().getSelected());
        REPORT.put("minecraft", net.minecraft.SharedConstants.getCurrentVersion().getName());
        REPORT.put("result", "PASS");
        Files.writeString(mc.gameDirectory.toPath().resolve("doll-terminal-report.json"),
                new GsonBuilder().setPrettyPrinting().create().toJson(REPORT), StandardCharsets.UTF_8);
        done = true;
        Gensokyou.LOGGER.info("[DOLL-TERMINAL] PASS {}", REPORT);
        mc.stop();
    }

    private static void fail(Minecraft mc, Throwable error) {
        done = true;
        Gensokyou.LOGGER.error("[DOLL-TERMINAL] FAIL stage={}", stage, error);
        mc.stop();
    }

    private static void require(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
}
