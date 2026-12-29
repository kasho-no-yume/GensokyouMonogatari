package com.bitsson.gensokyou.registry;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.CrystalBlockEntity;
import com.bitsson.gensokyou.block.entity.ChinkonMirrorSampleBlockEntity;
import com.bitsson.gensokyou.block.entity.DanmakuAssemblyBenchBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.block.entity.SukimaBlockEntity;
import com.bitsson.gensokyou.block.entity.SpiritBombBlockEntity;
import com.bitsson.gensokyou.block.entity.SpiritTreatmentBlockEntity;
import com.bitsson.gensokyou.block.entity.TreasureBasinBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Set;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Gensokyou.MODID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RitualCoreBlockEntity>> RITUAL_CORE =
            BLOCK_ENTITIES.register("ritual_core", () -> new BlockEntityType<>(
                    RitualCoreBlockEntity::new,
                    Set.of(ModBlocks.CHINKON_MONUMENT.get(), ModBlocks.KAGUTSUCHI_HEARTH.get(), ModBlocks.OYAMATSUMI_SHRINE.get(),
                            ModBlocks.KUKUNOCHI_GROVE.get(), ModBlocks.KAYANOHIME_ARBOR.get(), ModBlocks.WATATSUMI_SANCTUARY.get(), ModBlocks.HANIYASU_KILN.get(), ModBlocks.ZAOHUA_ORRERY.get(),
                            ModBlocks.RESONANCE_RELAY.get(), ModBlocks.BAFANG_GUIYUAN.get(),
                            ModBlocks.NICHIRIN_CIRCLE.get(), ModBlocks.TSUKIKAGE_CIRCLE.get(), ModBlocks.YUMEWATARI_CIRCLE.get(), ModBlocks.TSUKUMOGAMI_MOUND.get(),
                            ModBlocks.BOUSEN_CIRCLE.get(), ModBlocks.REIYOKU_CIRCLE.get(), ModBlocks.HOUJOUNO_TEIHOU.get(), ModBlocks.SHUJOU_YOROKU.get(), ModBlocks.KANAYAMAHIKO_FORGE.get(), ModBlocks.SUNAKO_APOTHECARY.get(), ModBlocks.SHIKEN_CIRCLE.get(), ModBlocks.SEII_CIRCLE.get(),
                            ModBlocks.KAMI_NO_MEGUMI.get(), ModBlocks.BARRIER_BREAK_CIRCLE.get(), ModBlocks.HYAKKI_YAGYO.get(), ModBlocks.WUJINZANG_VAULT.get(),
                            ModBlocks.SUKIMA_FERRY.get(), ModBlocks.DOLL_ORCHESTRATION.get(), ModBlocks.SAIR_ENERGY.get()), null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity>> PACKED_RITUAL =
            BLOCK_ENTITIES.register("packed_ritual", () -> new BlockEntityType<>(
                    com.bitsson.gensokyou.block.entity.PackedRitualBlockEntity::new, Set.of(ModBlocks.PACKED_RITUAL.get()), null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.bitsson.gensokyou.block.entity.ModelRitualPartBlockEntity>> MODEL_RITUAL_PART =
            BLOCK_ENTITIES.register("model_ritual_part", () -> new BlockEntityType<>(
                    com.bitsson.gensokyou.block.entity.ModelRitualPartBlockEntity::new,
                    Set.of(ModBlocks.CHINKON_MONUMENT_PART.get(), ModBlocks.CHINKON_MONUMENT_TRAY.get(), ModBlocks.KAGUTSUCHI_HEARTH_PART.get(), ModBlocks.KAGUTSUCHI_HEARTH_TRAY.get(), ModBlocks.OYAMATSUMI_SHRINE_PART.get(), ModBlocks.OYAMATSUMI_SHRINE_TRAY.get(),
                            ModBlocks.KUKUNOCHI_GROVE_PART.get(), ModBlocks.KUKUNOCHI_GROVE_TRAY.get(),
                            ModBlocks.KAYANOHIME_ARBOR_PART.get(), ModBlocks.KAYANOHIME_ARBOR_TRAY.get(),
                            ModBlocks.WATATSUMI_SANCTUARY_PART.get(), ModBlocks.WATATSUMI_SANCTUARY_TRAY.get(),
                            ModBlocks.HANIYASU_KILN_PART.get(), ModBlocks.HANIYASU_KILN_TRAY.get(),
                            ModBlocks.ZAOHUA_ORRERY_PART.get(), ModBlocks.ZAOHUA_ORRERY_TRAY.get(),
                            ModBlocks.RESONANCE_RELAY_PART.get(), ModBlocks.RESONANCE_RELAY_TRAY.get(),
                            ModBlocks.BAFANG_GUIYUAN_PART.get(), ModBlocks.BAFANG_GUIYUAN_TRAY.get(),
                            ModBlocks.NICHIRIN_CIRCLE_PART.get(), ModBlocks.NICHIRIN_CIRCLE_TRAY.get(),
                            ModBlocks.TSUKIKAGE_CIRCLE_PART.get(), ModBlocks.TSUKIKAGE_CIRCLE_TRAY.get(),
                            ModBlocks.YUMEWATARI_CIRCLE_PART.get(), ModBlocks.YUMEWATARI_CIRCLE_TRAY.get(),
                            ModBlocks.TSUKUMOGAMI_MOUND_PART.get(), ModBlocks.TSUKUMOGAMI_MOUND_TRAY.get(),
                            ModBlocks.BOUSEN_CIRCLE_PART.get(), ModBlocks.BOUSEN_CIRCLE_TRAY.get(),
                            ModBlocks.REIYOKU_CIRCLE_PART.get(), ModBlocks.REIYOKU_CIRCLE_TRAY.get(),
                            ModBlocks.HOUJOUNO_TEIHOU_PART.get(), ModBlocks.HOUJOUNO_TEIHOU_TRAY.get(),
                            ModBlocks.SHUJOU_YOROKU_PART.get(), ModBlocks.SHUJOU_YOROKU_TRAY.get(),
                            ModBlocks.KANAYAMAHIKO_FORGE_PART.get(), ModBlocks.KANAYAMAHIKO_FORGE_TRAY.get(),
                            ModBlocks.SUNAKO_APOTHECARY_PART.get(), ModBlocks.SUNAKO_APOTHECARY_TRAY.get(),
                            ModBlocks.SHIKEN_CIRCLE_PART.get(), ModBlocks.SHIKEN_CIRCLE_TRAY.get(),
                             ModBlocks.SEII_CIRCLE_PART.get(), ModBlocks.SEII_CIRCLE_TRAY.get(),
                             ModBlocks.KAMI_NO_MEGUMI_PART.get(), ModBlocks.KAMI_NO_MEGUMI_TRAY.get(),
                             ModBlocks.BARRIER_BREAK_CIRCLE_PART.get(), ModBlocks.BARRIER_BREAK_CIRCLE_TRAY.get(),
                             ModBlocks.HYAKKI_YAGYO_PART.get(), ModBlocks.HYAKKI_YAGYO_TRAY.get(),
                              ModBlocks.WUJINZANG_VAULT_PART.get(), ModBlocks.WUJINZANG_VAULT_TRAY.get(),
                            ModBlocks.DOLL_ORCHESTRATION_PART.get(), ModBlocks.DOLL_ORCHESTRATION_TRAY.get(),
                            ModBlocks.SUKIMA_FERRY_PART.get(), ModBlocks.SUKIMA_FERRY_TRAY.get(),
                            ModBlocks.SAIR_ENERGY_PART.get(), ModBlocks.SAIR_ENERGY_TRAY.get()), null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RitualPedestalBlockEntity>> RITUAL_PEDESTAL =
            BLOCK_ENTITIES.register("ritual_pedestal", () -> new BlockEntityType<>(
                    RitualPedestalBlockEntity::new,
                    Set.of(ModBlocks.RITUAL_PEDESTAL.get(), ModBlocks.CHINKON_MONUMENT_PEDESTAL.get(), ModBlocks.KAGUTSUCHI_HEARTH_PEDESTAL.get(), ModBlocks.OYAMATSUMI_SHRINE_PEDESTAL.get(),
                            ModBlocks.KUKUNOCHI_GROVE_PEDESTAL.get(), ModBlocks.KAYANOHIME_ARBOR_PEDESTAL.get(),
                            ModBlocks.WATATSUMI_SANCTUARY_PEDESTAL.get(), ModBlocks.HANIYASU_KILN_PEDESTAL.get(), ModBlocks.ZAOHUA_ORRERY_PEDESTAL.get(),
                            ModBlocks.RESONANCE_RELAY_PEDESTAL.get(), ModBlocks.BAFANG_GUIYUAN_PEDESTAL.get(),
                            ModBlocks.NICHIRIN_CIRCLE_PEDESTAL.get(), ModBlocks.TSUKIKAGE_CIRCLE_PEDESTAL.get(),
                            ModBlocks.YUMEWATARI_CIRCLE_PEDESTAL.get(), ModBlocks.TSUKUMOGAMI_MOUND_PEDESTAL.get(),
                             ModBlocks.BOUSEN_CIRCLE_PEDESTAL.get(), ModBlocks.REIYOKU_CIRCLE_PEDESTAL.get(), ModBlocks.HOUJOUNO_TEIHOU_PEDESTAL.get(), ModBlocks.SHUJOU_YOROKU_PEDESTAL.get(), ModBlocks.KANAYAMAHIKO_FORGE_PEDESTAL.get(), ModBlocks.SUNAKO_APOTHECARY_PEDESTAL.get(), ModBlocks.SHIKEN_CIRCLE_PEDESTAL.get(), ModBlocks.SEII_CIRCLE_PEDESTAL.get(),
                             ModBlocks.KAMI_NO_MEGUMI_PEDESTAL.get(), ModBlocks.BARRIER_BREAK_CIRCLE_PEDESTAL.get(), ModBlocks.HYAKKI_YAGYO_PEDESTAL.get(), ModBlocks.WUJINZANG_VAULT_PEDESTAL.get(),
                            ModBlocks.SUKIMA_FERRY_PEDESTAL.get(), ModBlocks.DOLL_ORCHESTRATION_PEDESTAL.get(), ModBlocks.SAIR_ENERGY_PEDESTAL.get()),
                    null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SukimaBlockEntity>> SUKIMA =
            BLOCK_ENTITIES.register("sukima", () -> new BlockEntityType<>(
                    SukimaBlockEntity::new, Set.of(ModBlocks.SUKIMA.get()), null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SpiritTreatmentBlockEntity>> SPIRIT_TREATMENT =
            BLOCK_ENTITIES.register("spirit_treatment", () -> new BlockEntityType<>(
                    SpiritTreatmentBlockEntity::new, Set.of(ModBlocks.SPIRIT_OXIDIZER.get(), ModBlocks.SPIRIT_FREEZER.get()), null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CrystalBlockEntity>> CRYSTAL =
            BLOCK_ENTITIES.register("crystal", () -> new BlockEntityType<>(
                    CrystalBlockEntity::new, Set.of(ModBlocks.CRYSTAL.get()), null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DanmakuAssemblyBenchBlockEntity>> DANMAKU_ASSEMBLY_BENCH =
            BLOCK_ENTITIES.register("danmaku_assembly_bench", () -> new BlockEntityType<>(
                    DanmakuAssemblyBenchBlockEntity::new, Set.of(ModBlocks.DANMAKU_ASSEMBLY_BENCH.get()), null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.bitsson.gensokyou.block.entity.RitualCraftingWorkbenchBlockEntity>> RITUAL_CRAFTING_WORKBENCH =
            BLOCK_ENTITIES.register("ritual_crafting_workbench", () -> new BlockEntityType<>(
                    com.bitsson.gensokyou.block.entity.RitualCraftingWorkbenchBlockEntity::new,
                    Set.of(ModBlocks.RITUAL_CRAFTING_WORKBENCH.get()), null));

    /** 灵力引爆器方块实体：保存参数并在启动后自行倒计时起爆。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SpiritBombBlockEntity>> SPIRIT_BOMB =
            BLOCK_ENTITIES.register("spirit_bomb", () -> new BlockEntityType<>(
                    SpiritBombBlockEntity::new, Set.of(ModBlocks.SPIRIT_BOMB.get()), null));

    /** 整地器方块实体：保存长宽高与冷却，执行清除/整平。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.bitsson.gensokyou.block.entity.LandscapingBlockEntity>> LANDSCAPING =
            BLOCK_ENTITIES.register("landscaping", () -> new BlockEntityType<>(
                    com.bitsson.gensokyou.block.entity.LandscapingBlockEntity::new,
                    Set.of(ModBlocks.LANDSCAPING.get()), null));

    /** 聚宝盆方块实体：9 格容器 + 7×7×7 掉落物牵引。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TreasureBasinBlockEntity>> TREASURE_BASIN =
            BLOCK_ENTITIES.register("treasure_basin", () -> new BlockEntityType<>(
                    TreasureBasinBlockEntity::new, Set.of(ModBlocks.TREASURE_BASIN.get()), null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ChinkonMirrorSampleBlockEntity>> CHINKON_MIRROR_SAMPLE =
            BLOCK_ENTITIES.register("chinkon_mirror_sample", () -> new BlockEntityType<>(
                    ChinkonMirrorSampleBlockEntity::new, Set.of(ModBlocks.CHINKON_MIRROR_SAMPLE.get()), null));
}
