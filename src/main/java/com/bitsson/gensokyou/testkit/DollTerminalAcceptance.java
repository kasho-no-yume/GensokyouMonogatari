package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.client.screen.DollEditorScreen;
import com.bitsson.gensokyou.client.screen.RitualCoreScreen;
import com.bitsson.gensokyou.registry.ModItems;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
    private static int stage, age;
    private static String expectedGraph;
    private static DollEditorScreen originalScreen;
    private static double cameraX, cameraY, cameraZoom;
    private static net.minecraft.client.gui.components.EditBox pendingInput;
    private static net.minecraft.client.gui.components.EditBox retainedSearch;
    private static Map<String, Object> retainedView;

    private DollTerminalAcceptance() { }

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
                mc.options.renderDistance().set(4);
                mc.options.simulationDistance().set(4);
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
            if (mc.player == null || mc.level == null || ++age < 50) return;
            age = 0;
            mc.getToasts().clear();
            if (PHASE.equals("reload")) { reload(mc); return; }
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
                        core.receive(123456);
                        for (int slot : new int[]{0, 3, 15}) {
                            var stand = (RitualPedestalBlockEntity) level.getBlockEntity(core.pedestalPositions().get(slot));
                            var doll = ModItems.DOLL.get().getDefaultInstance();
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
                case 7 -> openTarget(mc);
                case 8 -> {
                    enter(mc, graphScreen(mc), parameter(mc), "120, 64, -30");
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
                case 13 -> taskAction(mc, "graph");
                case 14 -> {
                    require(terminal(mc).graphSnapshot().equals(expectedGraph), "Saved task graph differs from immutable definition");
                    capture(mc, "view-graph"); clickGraph(mc, "edit_copy");
                }
                case 15 -> { clickGraph(mc, "create"); }
                case 16 -> {
                    require(summary(mc).getAsJsonArray("tasks").size() == 2, "Edit-copy did not create independent definition");
                    click(mc, "gui.gensokyou.doll_terminal.tab.editor");
                    originalScreen = terminal(mc);
                    var editor = graphScreen(mc);
                    var viewport = field(editor, "viewport");
                    double px = number(viewport, "x") + number(viewport, "w") / 2, py = number(viewport, "y") + number(viewport, "h") / 2;
                    var point = originalScreen.previewMousePoint(new DollEditorScreen.PreviewPoint(px, py));
                    originalScreen.mouseScrolled(point.x(), point.y(), 0, 1);
                    cameraX = (double) field(editor, "cameraX"); cameraY = (double) field(editor, "cameraY"); cameraZoom = (double) field(editor, "zoom");
                    openTarget(mc); pendingInput = parameter(mc); enter(mc, editor, pendingInput, "121, 64, -31");
                    mc.getSingleplayerServer().execute(() -> ((RitualCoreBlockEntity) mc.getSingleplayerServer().overworld().getBlockEntity(AT)).receive(23));
                }
                case 17 -> {
                    require(terminal(mc) == originalScreen, "Refresh recreated the Screen");
                    var editor = graphScreen(mc);
                    require((double) field(editor, "cameraX") == cameraX && (double) field(editor, "cameraY") == cameraY
                            && (double) field(editor, "zoom") == cameraZoom, "Refresh reset canvas camera");
                    require(pendingInput == parameter(mc) && pendingInput.getValue().equals("121, 64, -31") && pendingInput.isFocused(), "Refresh overwrote modal input/focus");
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
                        stand.setHeld(doll); core.receive(5);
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
                        com.bitsson.gensokyou.item.DollInventory.EMPTY.with(0, new ItemStack(net.minecraft.world.item.Items.EMERALD, 5)).save(dollItem);
                        ((RitualPedestalBlockEntity) world.getBlockEntity(core.pedestalPositions().get(3))).setHeld(dollItem);
                    });
                }
                case 23 -> {
                    var doll = (ItemStack) ((Map<?, ?>) field(terminal(mc), "dollDetails")).get(4);
                    require(doll != null && com.bitsson.gensokyou.item.DollInventory.load(doll).get(0).is(net.minecraft.world.item.Items.EMERALD), "Replacement doll retained stale inventory");
                    REPORT.put("selectedDollInventoryAndReplacementRefresh", "PASS"); finish(mc);
                }
                default -> throw new IllegalStateException("Unknown acceptance stage");
            }
        } catch (Throwable error) { fail(mc, error); }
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
        String label = Component.translatable("gui.gensokyou.doll_terminal.graph." + key).getString();
        var widget = graphScreen(mc).children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                .filter(w -> w.visible && w.active && w.getMessage().getString().equals(label)).findFirst().orElseThrow(() -> new IllegalStateException("Graph control missing: " + key));
        clickPoint(mc, widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0);
    }
    private static void clickPoint(Minecraft mc, double x, double y) {
        var point = terminal(mc).previewMousePoint(new DollEditorScreen.PreviewPoint(x, y));
        require(mc.screen.mouseClicked(point.x(), point.y(), 0), "Real input did not hit control");
        mc.screen.mouseReleased(point.x(), point.y(), 0);
    }
    private static void clickBox(Minecraft mc, Object box) { clickPoint(mc, number(box, "x") + number(box, "w") / 2.0, number(box, "y") + number(box, "h") / 2.0); }
    private static void openTarget(Minecraft mc) {
        var root = JsonParser.parseString(terminal(mc).graphSnapshot()).getAsJsonObject();
        var move = root.getAsJsonArray("nodes").asList().stream().map(v -> v.getAsJsonObject()).filter(n -> n.get("kind").getAsString().equals("move")).findFirst().orElseThrow();
        var editor = graphScreen(mc); var viewport = field(editor, "viewport"); double zoom = (double) field(editor, "zoom");
        double x = number(viewport, "x") + (double) field(editor, "cameraX") + (move.get("x").getAsDouble() + 110) * zoom;
        double y = number(viewport, "y") + (double) field(editor, "cameraY") + (move.get("y").getAsDouble() + 67) * zoom;
        clickPoint(mc, x, y);
    }
    private static net.minecraft.client.gui.components.EditBox parameter(Minecraft mc) {
        return (net.minecraft.client.gui.components.EditBox) field(graphScreen(mc), "parameterEdit");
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
        var hits = (java.util.List<?>) field(terminal(mc), "taskHits");
        Object hit = hits.stream().filter(v -> field(v, "action").equals(action)).findFirst().orElseThrow(); clickBox(mc, field(hit, "box"));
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
                require(target.pos().equals(new BlockPos(120, 64, -30)) && target.dimension().toString().equals("minecraft:overworld"), "Disk reload changed absolute target");
                REPORT.put("actualWorldSaveReload", "PASS"); click(mc, "gui.gensokyou.doll_terminal.tab.tasks");
            }
            case 3 -> { capture(mc, "disk-reload"); }
            case 4 -> finish(mc);
            default -> throw new IllegalStateException("reload stage");
        }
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
        var receipt = new JsonObject(); receipt.addProperty("stateRevision", Long.MAX_VALUE);
        terminal(mc).receive(new com.bitsson.gensokyou.network.DollWorkshopStatePayload(opened.dimension(), opened.pos(), opened.workshop(), opened.session(), sequence + 100,
                "ack", UUID.randomUUID(), "created", receipt.toString(), ItemStack.EMPTY));
        require(summary(mc).equals(before) && (long) field(connection, "sequence") == sequence, "Delayed or unrelated payload overwrote the current view");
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
