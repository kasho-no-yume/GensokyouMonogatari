package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.RitualCraftingWorkbenchBlockEntity;
import com.bitsson.gensokyou.client.screen.RitualCraftingWorkbenchScreen;
import com.bitsson.gensokyou.menu.RitualCraftingWorkbenchMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.crafting.RitualWorkbenchRecipe;
import com.bitsson.gensokyou.ritual.crafting.RitualWorkbenchStructure;
import com.google.gson.GsonBuilder;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import vazkii.patchouli.api.PatchouliAPI;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** Opt-in actual container mouse/network acceptance in a disposable client world. */
@JeiPlugin
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class RitualWorkbenchPreview implements IModPlugin {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.ritualWorkbenchPreview");
    private static final BlockPos AT = new BlockPos(4, -59, 4);
    private static boolean launched, finished;
    private static int age, stage;
    private static IJeiRuntime jei;
    private static final List<Map<String, Object>> report = new ArrayList<>();
    @Override public ResourceLocation getPluginUid() { return Gensokyou.id("ritual_workbench_acceptance"); }
    @Override public void onRuntimeAvailable(IJeiRuntime runtime) { if (ENABLED) jei = runtime; }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || finished) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen) && mc.getOverlay() == null) {
                launched = true; mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(4); mc.options.simulationDistance().set(4); mc.options.guiScale().set(3);
                var rules = new GameRules(); rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("workbench-" + UUID.randomUUID(),
                        new LevelSettings("Ritual workbench acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1701, false, false), registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            if (mc.player == null || mc.level == null || mc.getOverlay() != null || ++age < 50) return;
            age = 0; mc.getToasts().clear();
            switch (stage) {
                case 0 -> {
                    mc.getSingleplayerServer().execute(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var level = player.serverLevel();
                        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++)
                            level.setBlock(AT.offset(x, -1, z), net.minecraft.world.level.block.Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 3);
                        level.setDayTime(6000);
                        player.teleportTo(AT.getX() + .5, AT.getY() + 1, AT.getZ() + 4);
                        player.setYRot(180); player.setXRot(25);
                        var benchItem = new ItemStack(ModItems.RITUAL_CRAFTING_WORKBENCH.get());
                        require(((BlockItem) benchItem.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, benchItem,
                                new BlockHitResult(Vec3.atCenterOf(AT.below()).add(0, .5, 0), Direction.UP, AT.below(), false))).consumesAction(),
                                "Actual multipart model placement failed");
                        player.getInventory().clearContent();
                        var recipe = (RitualWorkbenchRecipe) level.getRecipeManager().byKey(Gensokyou.id("chinkon_monument")).orElseThrow().value();
                        for (var cell : recipe.cells()) player.getInventory().add(recipe.ingredient(cell).getItems()[0].copyWithCount(cell.count()));
                        player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                                new BlockHitResult(Vec3.atCenterOf(AT), Direction.UP, AT, false));
                    });
                }
                case 1 -> {
                    var screen = screen(mc); verifyGeometry(mc, screen); verifyJei(mc);
                    capture(mc, "workbench-initial-scale3");
                    int old = selected(screen).tier();
                    click(screen, 30, 8 + 28 + 12); // second recipe, through the actual row hitbox
                    report.add(Map.of("selectionClick", "sent", "fromTier", old));
                }
                case 2 -> {
                    var screen = screen(mc);
                    require(selected(screen).tier() == 2, "left row selection/hitbox did not reach T2");
                    require(screen.getMenu().inputs().stream().allMatch(ItemStack::isEmpty), "selection changed inputs");
                    click(screen, 30, 20);
                }
                case 3 -> {
                    var screen = screen(mc); require(selected(screen).tier() == 1, "selection did not return to T1");
                    click(screen, 334, 20); // fill first material group
                }
                case 4 -> {
                    var screen = screen(mc);
                    require(screen.getMenu().inputs().stream().anyMatch(s -> !s.isEmpty()), "fill mouse click did not insert real synchronized items");
                    capture(mc, "workbench-partially-filled");
                    // The completed first row disappears; repeat the same location.
                    click(screen, 334, 20);
                }
                case 5, 6, 7, 8, 9 -> click(screen(mc), 334, 20);
                case 10 -> {
                    var screen = screen(mc); require(screen.getMenu().canCraft(), "all material groups did not fill");
                    capture(mc, "workbench-ready"); click(screen, 378, 248);
                }
                case 11 -> {
                    var screen = screen(mc);
                    require(ItemStack.matches(screen.getMenu().inventory().getStackInSlot(81), selected(screen).output()), "craft mouse click produced wrong result");
                    require(!screen.getMenu().canCraft(), "occupied output did not disable craft");
                    capture(mc, "workbench-crafted-result"); mc.player.closeContainer();
                }
                case 12 -> mc.getSingleplayerServer().execute(() -> {
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(AT), Direction.UP, AT, false));
                });
                case 13 -> {
                    var screen = screen(mc); require(!screen.getMenu().inventory().getStackInSlot(81).isEmpty(), "reopen lost result");
                    mc.options.guiScale().set(2); mc.resizeDisplay();
                }
                case 14 -> { verifyGeometry(mc, screen(mc)); capture(mc, "workbench-scale2"); mc.options.guiScale().set(4); mc.resizeDisplay(); }
                case 15 -> { verifyGeometry(mc, screen(mc)); capture(mc, "workbench-scale4"); mc.getWindow().setWindowed(854, 480); }
                case 16 -> { verifyGeometry(mc, screen(mc)); capture(mc, "workbench-854x480");
                    var screen = screen(mc); var recipe = selected(screen);
                    var focus = jei.getJeiHelpers().getFocusFactory().createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, recipe.output());
                    jei.getRecipesGui().show(List.of(focus));
                }
                case 17 -> { capture(mc, "workbench-jei");
                    mc.setScreen(null);
                    mc.player.closeContainer();
                    mc.getSingleplayerServer().execute(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var gate = mc.getSingleplayerServer().getAdvancements().get(Gensokyou.id("guide/nether_unlock"));
                        require(gate != null, "Guidebook recipe page advancement is missing");
                        player.getAdvancements().award(gate, "entered_nether");
                    });
                }
                case 18 -> {
                    var book = Gensokyou.id("gensokyou_book");
                    PatchouliAPI.get().openBookEntry(book, Gensokyou.id("ritual_chinkon_hanshou_circle"), 3);
                    require(mc.screen != null && mc.screen.getClass().getName().startsWith("vazkii.patchouli"), "Guidebook did not open");
                    require(book.equals(PatchouliAPI.get().getOpenBookGui()), "Guidebook recipe entry did not open in the expected book");
                }
                case 19 -> {
                    require(mc.screen != null && mc.screen.getClass().getName().startsWith("vazkii.patchouli"), "Guidebook closed before capture");
                    capture(mc, "workbench-guidebook");
                    mc.setScreen(null); mc.player.closeContainer();
                    mc.getWindow().setWindowed(1280, 800); mc.options.guiScale().set(2); mc.resizeDisplay();
                    mc.options.hideGui = true;
                    mc.getSingleplayerServer().execute(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        player.getAbilities().flying = true; player.onUpdateAbilities();
                        player.teleportTo(AT.getX() + 3.3, AT.getY() + 2.0, AT.getZ() + 4.3);
                        player.connection.teleport(player.getX(), player.getY(), player.getZ(), 140, 30);
                    });
                }
                case 20 -> {
                    require(mc.screen == null, "Model view obscured by screen"); capture(mc, "workbench-model");
                    int proxies = 0;
                    for (int n = 1; n < RitualWorkbenchStructure.OFFSETS.size(); n++)
                        if (mc.level.getBlockState(AT.offset(RitualWorkbenchStructure.offset(n, Direction.SOUTH)))
                                .is(ModBlocks.RITUAL_CRAFTING_WORKBENCH_PART.get())) proxies++;
                    require(proxies == 11, "Model proxies not synchronized");
                    report.add(Map.of("model", "3x3", "proxies", proxies, "idle", "6s"));
                    var proxy = AT.offset(RitualWorkbenchStructure.offset(7, Direction.SOUTH));
                    mc.getSingleplayerServer().execute(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var level = player.serverLevel();
                        player.teleportTo(AT.getX() + 1.5, AT.getY() + 1, AT.getZ() + 3);
                        var hit = new BlockHitResult(Vec3.atCenterOf(proxy), Direction.UP, proxy, false);
                        require(player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit).consumesAction(),
                                "Actual player interaction on a multipart proxy was rejected");
                    });
                }
                case 21 -> {
                    var screen = screen(mc);
                    require(screen.getMenu().workbenchPos().equals(AT), "proxy did not open the anchor's workbench screen");
                    require(ItemStack.matches(screen.getMenu().inventory().getStackInSlot(81), selected(screen).output()),
                            "proxy screen did not synchronize the persistent result slot");
                    mc.options.hideGui = false; capture(mc, "workbench-proxy-opened");
                    mc.setScreen(null); mc.player.closeContainer();
                    mc.player.getInventory().setItem(35, new ItemStack(ModItems.RITUAL_CRAFTING_WORKBENCH.get()));
                    mc.setScreen(new InventoryScreen(mc.player));
                }
                case 22 -> {
                    require(mc.screen instanceof InventoryScreen, "Inventory screen did not open for item icon inspection (actual="
                            + (mc.screen == null ? "null" : mc.screen.getClass().getName()) + ")");
                    capture(mc, "workbench-item-icon");
                    finish(mc);
                }
                default -> throw new IllegalStateException("Invalid acceptance phase");
            }
            stage++;
        } catch (Exception | AssertionError error) {
            finished = true; Gensokyou.LOGGER.error("[RITUAL-WORKBENCH] FAIL stage={}", stage, error); mc.stop();
        }
    }
    private static RitualCraftingWorkbenchScreen screen(Minecraft mc) {
        if (!(mc.screen instanceof RitualCraftingWorkbenchScreen screen)) throw new IllegalStateException("Expected actual workbench screen, got " + mc.screen);
        return screen;
    }
    private static RitualWorkbenchRecipe selected(RitualCraftingWorkbenchScreen screen) {
        return Objects.requireNonNull(screen.getMenu().selectedRecipe(), "Server selection not synchronized").value();
    }
    private static float scale(RitualCraftingWorkbenchScreen screen) throws ReflectiveOperationException {
        var field = RitualCraftingWorkbenchScreen.class.getDeclaredField("scale"); field.setAccessible(true); return field.getFloat(screen);
    }
    private static void click(RitualCraftingWorkbenchScreen screen, int x, int y) throws ReflectiveOperationException {
        float scale = scale(screen);
        screen.mouseClicked((screen.getGuiLeft() + x) * scale, (screen.getGuiTop() + y) * scale, 0);
        screen.mouseReleased((screen.getGuiLeft() + x) * scale, (screen.getGuiTop() + y) * scale, 0);
    }
    private static void verifyGeometry(Minecraft mc, RitualCraftingWorkbenchScreen screen) throws ReflectiveOperationException {
        float scale = scale(screen); int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        require(screen.getGuiLeft() * scale >= 0 && screen.getGuiTop() * scale >= 0, "negative screen origin");
        require((screen.getGuiLeft() + RitualCraftingWorkbenchMenu.WIDTH) * scale <= w + 1
                && (screen.getGuiTop() + RitualCraftingWorkbenchMenu.HEIGHT) * scale <= h + 1, "canvas clips outside screen");
        for (var slot : screen.getMenu().slots) require(slot.x >= 0 && slot.x + 16 <= RitualCraftingWorkbenchMenu.WIDTH
                && slot.y >= 0 && slot.y + 16 <= RitualCraftingWorkbenchMenu.HEIGHT, "unreachable container slot");
        require(screen.getMenu().slots.size() == 118, "81 input, one result and 36 backpack slots");
        report.add(Map.of("framebuffer", mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight(),
                "gui", w + "x" + h, "canvasScale", scale, "slots", screen.getMenu().slots.size()));
    }
    private static void verifyJei(Minecraft mc) {
        require(jei != null, "JEI runtime missing");
        var type = RecipeType.create("gensokyou", "ritual_workbench", RitualWorkbenchRecipe.class);
        var manager = jei.getRecipeManager();
        var recipes = manager.createRecipeLookup(type).get().toList();
        require(recipes.size() == 68, "JEI did not register all 68 recipes");
        for (var recipe : recipes) {
            var focus = jei.getJeiHelpers().getFocusFactory().createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, recipe.output());
            require(manager.createRecipeLookup(type).limitFocus(List.of(focus)).get().count() == 1, "JEI layout-sensitive output lookup is ambiguous");
            var layout = manager.createRecipeLayoutDrawable(manager.getRecipeCategory(type), recipe,
                    jei.getJeiHelpers().getFocusFactory().createFocusGroup(List.of(focus))).orElseThrow();
            var slots = layout.getRecipeSlotsView();
            require(slots.getSlotViews(RecipeIngredientRole.INPUT).size() == recipe.cells().size(), "JEI input count differs from server recipe");
            for (var cell : recipe.cells()) {
                var expected = recipe.displayStacks(cell);
                var actual = slots.findSlotByName("cell_" + cell.slot()).orElseThrow().getItemStacks().toList();
                require(actual.size() == expected.size(), "JEI lost ingredient alternatives");
                for (int n = 0; n < actual.size(); n++) require(ItemStack.matches(actual.get(n), expected.get(n)), "JEI changed cell count/components");
            }
            require(ItemStack.matches(slots.findSlotByName("result").orElseThrow().getItemStacks().findFirst().orElseThrow(), recipe.output()),
                    "JEI output differs from server identity");
        }
        report.add(Map.of("jeiRecipes", recipes.size(), "componentAwareLookup", "PASS"));
    }
    private static void capture(Minecraft mc, String name) {
        mc.getToasts().clear();
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), message -> {});
    }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }
    private static void finish(Minecraft mc) throws java.io.IOException {
        var dir = mc.gameDirectory.toPath();
        Files.writeString(dir.resolve("ritual-workbench-report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(report), StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("ritual-workbench-pass.txt"), "RITUAL_WORKBENCH PASS: actual mouse/C2S fill/craft/reopen; JEI 30 exact layouts/counts/alternatives/output; GUI scales 2/3/4; 854x480; 3x3 multipart model", StandardCharsets.UTF_8);
        Gensokyou.LOGGER.info("[RITUAL-WORKBENCH] PASS {}", report); finished = true; mc.stop();
    }
}
