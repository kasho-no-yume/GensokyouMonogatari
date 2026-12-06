package com.bitsson.gensokyou.registry;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.menu.CrystalStorageMenu;
import com.bitsson.gensokyou.menu.DanmakuAssemblyBenchMenu;
import com.bitsson.gensokyou.menu.RitualBuilderMenu;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.menu.TreasureBasinMenu;
import com.bitsson.gensokyou.menu.ChinkonMirrorSampleMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.network.IContainerFactory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {

    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, Gensokyou.MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<com.bitsson.gensokyou.menu.RitualCraftingWorkbenchMenu>> RITUAL_CRAFTING_WORKBENCH =
            MENUS.register("ritual_crafting_workbench", () -> new MenuType<>(
                    (IContainerFactory<com.bitsson.gensokyou.menu.RitualCraftingWorkbenchMenu>) com.bitsson.gensokyou.menu.RitualCraftingWorkbenchMenu::new,
                    FeatureFlags.VANILLA_SET));

    public static final DeferredHolder<MenuType<?>, MenuType<RitualCoreMenu>> RITUAL_CORE =
            MENUS.register("ritual_core", () -> new MenuType<>(
                    (IContainerFactory<RitualCoreMenu>) RitualCoreMenu::new,
                    FeatureFlags.VANILLA_SET));

    public static final DeferredHolder<MenuType<?>, MenuType<DanmakuAssemblyBenchMenu>> DANMAKU_ASSEMBLY_BENCH =
            MENUS.register("danmaku_assembly_bench", () -> new MenuType<>(
                    (IContainerFactory<DanmakuAssemblyBenchMenu>) DanmakuAssemblyBenchMenu::new,
                    FeatureFlags.VANILLA_SET));

    public static final DeferredHolder<MenuType<?>, MenuType<RitualBuilderMenu>> RITUAL_BUILDER =
            MENUS.register("ritual_builder", () -> new MenuType<>(
                    (IContainerFactory<RitualBuilderMenu>) RitualBuilderMenu::new,
                    FeatureFlags.VANILLA_SET));

    public static final DeferredHolder<MenuType<?>, MenuType<com.bitsson.gensokyou.menu.RitualEditorMenu>> RITUAL_EDITOR =
            MENUS.register("ritual_editor", () -> new MenuType<>(
                    (IContainerFactory<com.bitsson.gensokyou.menu.RitualEditorMenu>)
                            com.bitsson.gensokyou.menu.RitualEditorMenu::new,
                    FeatureFlags.VANILLA_SET));

    public static final DeferredHolder<MenuType<?>, MenuType<CrystalStorageMenu>> CRYSTAL_STORAGE =
            MENUS.register("crystal_storage", () -> new MenuType<>(
                    (IContainerFactory<CrystalStorageMenu>) CrystalStorageMenu::new,
                    FeatureFlags.VANILLA_SET));

    public static final DeferredHolder<MenuType<?>, MenuType<com.bitsson.gensokyou.menu.WujinzangTerminalMenu>> WUJINZANG_TERMINAL =
            MENUS.register("wujinzang_terminal", () -> new MenuType<>(
                    (IContainerFactory<com.bitsson.gensokyou.menu.WujinzangTerminalMenu>)
                            com.bitsson.gensokyou.menu.WujinzangTerminalMenu::new,
                    FeatureFlags.VANILLA_SET));

    /**
     * 灵力引爆器配置界面（无物品槽，纯参数面板）。
     *
     * <p>客户端工厂从 {@code openMenu(provider, pos)} 写入的 extraData 里读回真实坐标——
     * 界面初始化时据此向服务端请求一次状态，避免「开屏同 tick 发状态包被丢」的竞态。
     */
    public static final DeferredHolder<MenuType<?>, MenuType<com.bitsson.gensokyou.menu.SpiritBombMenu>> SPIRIT_BOMB =
            MENUS.register("spirit_bomb", () -> new MenuType<>(
                    (IContainerFactory<com.bitsson.gensokyou.menu.SpiritBombMenu>)
                            (id, inventory, buf) -> new com.bitsson.gensokyou.menu.SpiritBombMenu(
                                    id, inventory, buf.readBlockPos()),
                    FeatureFlags.VANILLA_SET));

    /** 整地器配置界面（无物品槽，纯参数面板）。客户端工厂同上读回真实坐标。 */
    public static final DeferredHolder<MenuType<?>, MenuType<com.bitsson.gensokyou.menu.LandscapingMenu>> LANDSCAPING =
            MENUS.register("landscaping", () -> new MenuType<>(
                    (IContainerFactory<com.bitsson.gensokyou.menu.LandscapingMenu>)
                            (id, inventory, buf) -> new com.bitsson.gensokyou.menu.LandscapingMenu(
                                    id, inventory, buf.readBlockPos()),
                    FeatureFlags.VANILLA_SET));

    /** 聚宝盆界面：3×3 容器 + 背包。客户端工厂从 extraData 读回方块坐标。 */
    public static final DeferredHolder<MenuType<?>, MenuType<TreasureBasinMenu>> TREASURE_BASIN =
            MENUS.register("treasure_basin", () -> new MenuType<>(
                    (IContainerFactory<TreasureBasinMenu>)
                            (id, inventory, buf) -> new TreasureBasinMenu(id, inventory, buf.readBlockPos()),
                    FeatureFlags.VANILLA_SET));

    /** Read-only offering preview; extra data is the lower-half BE position. */
    public static final DeferredHolder<MenuType<?>, MenuType<ChinkonMirrorSampleMenu>> CHINKON_MIRROR_SAMPLE =
            MENUS.register("chinkon_mirror_sample", () -> new MenuType<>(
                    (IContainerFactory<ChinkonMirrorSampleMenu>)
                            (id, inventory, buf) -> new ChinkonMirrorSampleMenu(id, inventory, buf.readBlockPos()),
                    FeatureFlags.VANILLA_SET));

    private ModMenus() {
    }
}
