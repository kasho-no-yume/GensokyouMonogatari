package com.bitsson.gensokyou.registry;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.item.BuilderSelection;
import com.bitsson.gensokyou.item.DollIdentity;
import com.bitsson.gensokyou.item.DollInventory;
import com.bitsson.gensokyou.item.codex.CodexData;
import com.bitsson.gensokyou.item.codex.BossResidualData;
import com.bitsson.gensokyou.item.weapon.RuneAffix;
import com.bitsson.gensokyou.item.weapon.WeaponSlots;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.neoforge.registries.DeferredHolder;
import com.mojang.serialization.Codec;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

public final class ModDataComponents {

    public static final DeferredRegister<DataComponentType<?>> DATA_COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, Gensokyou.MODID);

    /** Fresh model cores share one item; the layout identifies both ritual and tier. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<net.minecraft.resources.ResourceLocation>> MODEL_RITUAL_LAYOUT =
            DATA_COMPONENTS.register("model_ritual_layout", () -> DataComponentType.<net.minecraft.resources.ResourceLocation>builder()
                    .persistent(net.minecraft.resources.ResourceLocation.CODEC)
                    .networkSynchronized(net.minecraft.resources.ResourceLocation.STREAM_CODEC).build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.bitsson.gensokyou.ritual.migration.MigrationToken>> RITUAL_MIGRATION =
            DATA_COMPONENTS.register("ritual_migration", () -> DataComponentType.<com.bitsson.gensokyou.ritual.migration.MigrationToken>builder()
                    .persistent(com.bitsson.gensokyou.ritual.migration.MigrationToken.CODEC)
                    .networkSynchronized(com.bitsson.gensokyou.ritual.migration.MigrationToken.STREAM_CODEC).build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<WeaponSlots>> WEAPON_SLOTS =
            DATA_COMPONENTS.register("weapon_slots", () -> DataComponentType.<WeaponSlots>builder()
                    .persistent(WeaponSlots.CODEC)
                    .networkSynchronized(WeaponSlots.STREAM_CODEC)
                    .build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<List<RuneAffix>>> RUNE_AFFIXES =
            DATA_COMPONENTS.register("rune_affixes", () -> DataComponentType.<List<RuneAffix>>builder()
                    .persistent(RuneAffix.CODEC.listOf())
                    .networkSynchronized(RuneAffix.STREAM_CODEC.apply(ByteBufCodecs.list()))
                    .build());

    /** 增幅核晶石随机色（ARGB，首次获取时掷定，随物品持久化并同步客户端供 tint 使用）。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> CRYSTAL_COLOR =
            DATA_COMPONENTS.register("crystal_color", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());

    /**
     * 洗练度（星移之仪软保底）：保留 +1、采纳减半，驱动 {@code SeiiNumbers.pityExponent}
     * 把低位偏置指数 k 压向 1（不平移带、不抬法定上沿）。刻意挂在核上而非 BE 会话上 —— 跟物走，换仪式/拆结构/换地图都不丢。
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> RUNE_REROLLS =
            DATA_COMPONENTS.register("rune_rerolls", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());

    /** Missing/zero means legacy interval-reduction values; one means frequency bonuses. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> RUNE_VALUE_VERSION =
            DATA_COMPONENTS.register("rune_value_version", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());

    /**
     * 核生成语义版本：缺失/0 = legacy 规则表（旧条数、旧带宽），1 = 新版统一池
     * （3/4/5 条、低位偏置、组合预算；星移洗练采纳/首次生成时写入）。
     * 与 {@link #RUNE_VALUE_VERSION}（仅攻速词条语义）相互独立。
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> CORE_RULE_VERSION =
            DATA_COMPONENTS.register("core_rule_version", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());

    /** 仪式构建器当前选择（图案 id + 品阶），随物品持久化并同步客户端。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BuilderSelection>> RITUAL_BUILDER_SELECTION =
            DATA_COMPONENTS.register("ritual_builder_selection", () -> DataComponentType.<BuilderSelection>builder()
                    .persistent(BuilderSelection.CODEC)
                    .networkSynchronized(BuilderSelection.STREAM_CODEC)
                    .build());

    /** 仪式构建器是否允许替换冲突方块，缺失即关闭。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> RITUAL_BUILDER_REPLACE_BLOCKS =
            DATA_COMPONENTS.register("ritual_builder_replace_blocks", () -> DataComponentType.<Boolean>builder()
                    .persistent(Codec.BOOL)
                    .networkSynchronized(ByteBufCodecs.BOOL)
                    .build());

    /** Inventory carried by an orchestration doll item (nine backpack slots and two hands). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<DollInventory>> DOLL_INVENTORY =
            DATA_COMPONENTS.register("doll_inventory", () -> DataComponentType.<DollInventory>builder()
                    .persistent(DollInventory.CODEC)
                    .networkSynchronized(DollInventory.STREAM_CODEC)
                    .build());

    /** Stable identity and appearance seed carried by an orchestration doll item. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<DollIdentity>> DOLL_IDENTITY =
            DATA_COMPONENTS.register("doll_identity", () -> DataComponentType.<DollIdentity>builder()
                    .persistent(DollIdentity.CODEC)
                    .networkSynchronized(DollIdentity.STREAM_CODEC)
                    .build());

    /** 仪式构建器绑定的无尽藏核心（维度 + 坐标），缺失即未绑定；随物品持久化并同步客户端。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.bitsson.gensokyou.item.BuilderBind>> RITUAL_BUILDER_BIND =
            DATA_COMPONENTS.register("ritual_builder_bind", () -> DataComponentType.<com.bitsson.gensokyou.item.BuilderBind>builder()
                    .persistent(com.bitsson.gensokyou.item.BuilderBind.CODEC)
                    .networkSynchronized(com.bitsson.gensokyou.item.BuilderBind.STREAM_CODEC)
                    .build());

    /** Container-face marker carried by the job marker item. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.bitsson.gensokyou.item.JobMarker>> JOB_MARKER =
            DATA_COMPONENTS.register("job_marker", () -> DataComponentType.<com.bitsson.gensokyou.item.JobMarker>builder()
                    .persistent(com.bitsson.gensokyou.item.JobMarker.CODEC)
                    .networkSynchronized(com.bitsson.gensokyou.item.JobMarker.STREAM_CODEC)
                    .build());

    /** 编辑杖会话态（锚点/维度/选择/按阶级工作区），随物品持久化并同步客户端。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.bitsson.gensokyou.ritual.editor.EditorState>> RITUAL_EDITOR_STATE =
            DATA_COMPONENTS.register("ritual_editor_state",
                    () -> DataComponentType.<com.bitsson.gensokyou.ritual.editor.EditorState>builder()
                            .persistent(com.bitsson.gensokyou.ritual.editor.EditorState.CODEC)
                            .networkSynchronized(com.bitsson.gensokyou.ritual.editor.EditorState.STREAM_CODEC)
                            .build());

    /** 灵力核心已存灵力（long；容量/速率是物品定值，不入组件）。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.bitsson.gensokyou.spirit.SpiritCoreData>> SPIRIT_CORE_POWER =
            DATA_COMPONENTS.register("spirit_core_power",
                    () -> DataComponentType.<com.bitsson.gensokyou.spirit.SpiritCoreData>builder()
                            .persistent(com.bitsson.gensokyou.spirit.SpiritCoreData.CODEC)
                            .networkSynchronized(com.bitsson.gensokyou.spirit.SpiritCoreData.STREAM_CODEC)
                            .build());

    /**
     * 道具符卡品质（1~5，player-spellcard-quality）。掉落/生成时写入；
     * 缺失（无组件）视为品 1——既有符卡（无想封印/冰符/光反）不设组件，自动落品 1。
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> SPELLCARD_QUALITY =
            DATA_COMPONENTS.register("spellcard_quality", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());

    /** 众生典籍收容状态（mob 类型 + 数量 + 驯服警告标记）。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CodexData>> CODEX_DATA =
            DATA_COMPONENTS.register("codex_data", () -> DataComponentType.<CodexData>builder()
                    .persistent(CodexData.CODEC)
                    .networkSynchronized(CodexData.STREAM_CODEC)
                    .build());

    /** 寄宿残魂的众生典籍：被寄宿 BOSS 的实体类型 id + 其自身品阶（合成时定格）。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BossResidualData>> BOSS_RESIDUAL_DATA =
            DATA_COMPONENTS.register("boss_residual_data", () -> DataComponentType.<BossResidualData>builder()
                    .persistent(BossResidualData.CODEC)
                    .networkSynchronized(BossResidualData.STREAM_CODEC)
                    .build());

    private ModDataComponents() {
    }
}
