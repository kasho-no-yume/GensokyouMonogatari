package com.bitsson.gensokyou.registry;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.CrystalBlock;
import com.bitsson.gensokyou.block.ChinkonMirrorSampleBlock;
import com.bitsson.gensokyou.block.ModelRitualCoreBlock;
import com.bitsson.gensokyou.block.ModelRitualPedestalBlock;
import com.bitsson.gensokyou.block.ModelRitualPartBlock;
import com.bitsson.gensokyou.block.DanmakuAssemblyBenchBlock;
import com.bitsson.gensokyou.block.ForestTelescopeBlock;
import com.bitsson.gensokyou.block.RitualCoreBlock;
import com.bitsson.gensokyou.block.RitualPedestalBlock;
import com.bitsson.gensokyou.block.SukimaBlock;
import com.bitsson.gensokyou.block.LandscapingBlock;
import com.bitsson.gensokyou.block.SpiritBombBlock;
import com.bitsson.gensokyou.block.SpiritTreatmentBlock;
import com.bitsson.gensokyou.block.SpiritCropBlock;
import com.bitsson.gensokyou.block.SpiritPlantBlock;
import com.bitsson.gensokyou.block.SpiritSaplingBlock;
import com.bitsson.gensokyou.block.SpiritSoilBlock;
import com.bitsson.gensokyou.block.SpiritSoilFarmlandBlock;
import com.bitsson.gensokyou.block.TieredBlock;
import com.bitsson.gensokyou.block.TreasureBasinBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS =
            DeferredRegister.createBlocks(Gensokyou.MODID);

    /** 品阶数（0-5 灰/绿/蓝/金/红/紫）。 */
    public static final int TIER_COUNT = 6;

    /** 仪式石：按品阶独立注册 ritual_stone_0..5。 */
    public static final List<DeferredBlock<TieredBlock>> RITUAL_STONES = new ArrayList<>();
    /** 祭品台：单一方块，tier BlockState 属性驱动变色（品阶视觉由核心重扫写入）。 */
    public static final DeferredBlock<RitualPedestalBlock> RITUAL_PEDESTAL =
            BLOCKS.registerBlock("ritual_pedestal", RitualPedestalBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.DIAMOND).strength(2F / 3F, 6F).noOcclusion());
    public static final DeferredBlock<SpiritTreatmentBlock> SPIRIT_OXIDIZER =
            BLOCKS.registerBlock("spirit_oxidizer", SpiritTreatmentBlock::new, treatmentProperties());
    public static final DeferredBlock<SpiritTreatmentBlock> SPIRIT_FREEZER =
            BLOCKS.registerBlock("spirit_freezer", SpiritTreatmentBlock::new, treatmentProperties());

    private static BlockBehaviour.Properties treatmentProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.DIAMOND).strength(1.5F, 6F)
                .noOcclusion().pushReaction(PushReaction.BLOCK);
    }
    /** 仪式石台阶：装饰变种，按品阶独立注册 ritual_stone_slab_0..5。 */
    public static final List<DeferredBlock<SlabBlock>> RITUAL_STONE_SLABS = new ArrayList<>();
    /** 仪式石楼梯：装饰变种，按品阶独立注册 ritual_stone_stairs_0..5。 */
    public static final List<DeferredBlock<StairBlock>> RITUAL_STONE_STAIRS = new ArrayList<>();
    /** 仪式石墙：装饰变种，按品阶独立注册 ritual_stone_wall_0..5。 */
    public static final List<DeferredBlock<WallBlock>> RITUAL_STONE_WALLS = new ArrayList<>();

    static {
        for (int i = 0; i < TIER_COUNT; i++) {
            final int tier = i;
            RITUAL_STONES.add(BLOCKS.registerBlock("ritual_stone_" + i,
                    properties -> new TieredBlock(properties, tier),
                    stoneProperties()));
        }
        // 装饰变种：直接用原版方块类，品阶只体现在注册名与贴图；tierOf() 不感知（不参与仪式匹配）
        for (int i = 0; i < TIER_COUNT; i++) {
            final int tier = i;
            RITUAL_STONE_SLABS.add(BLOCKS.registerBlock("ritual_stone_slab_" + tier,
                    SlabBlock::new, stoneProperties()));
            RITUAL_STONE_STAIRS.add(BLOCKS.registerBlock("ritual_stone_stairs_" + tier,
                    properties -> new StairBlock(RITUAL_STONES.get(tier).get().defaultBlockState(), properties),
                    stoneProperties()));
            RITUAL_STONE_WALLS.add(BLOCKS.registerBlock("ritual_stone_wall_" + tier,
                    properties -> new WallBlock(properties.forceSolidOn()), stoneProperties()));
        }
    }

    /** 仪式石族的共用属性：与仪式石本体保持一致。 */
    private static BlockBehaviour.Properties stoneProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.DIAMOND).strength(1.25F, 6F)
                .requiresCorrectToolForDrops();
    }

    /** 全 mod 唯一的主仪式方块：不同仪式由多方块结构区分，品阶视觉由 tier 属性驱动。 */
    public static final DeferredBlock<RitualCoreBlock> RITUAL_CORE =
            BLOCKS.registerBlock("ritual_core", RitualCoreBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.DIAMOND).strength(2F / 3F, 1200F).noOcclusion());

    /** Single-item T1 monument: the visible anchor is also the real ritual core block. */
    public static final DeferredBlock<ModelRitualCoreBlock> CHINKON_MONUMENT =
            BLOCKS.registerBlock("chinkon_monument", ModelRitualCoreBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1F, 3600000F)
                            .sound(SoundType.STONE).noLootTable().noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK));
    /** Invisible per-cell shape/picking proxy; every placed state carries its geometry-cell index. */
    public static final DeferredBlock<ModelRitualCoreBlock> KAGUTSUCHI_HEARTH =
            BLOCKS.registerBlock("kagutsuchi_hearth", ModelRitualCoreBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1F, 3600000F)
                            .sound(SoundType.STONE).noLootTable().noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK));

    public static final DeferredBlock<ModelRitualPartBlock> CHINKON_MONUMENT_PART =
            BLOCKS.registerBlock("chinkon_monument_part", ModelRitualPartBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(-1F, 3600000F)
                            .noLootTable().noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK));
    /** Tray-rim proxies have the pedestal's localized identity, while retaining no inventory themselves. */
    public static final DeferredBlock<ModelRitualPartBlock> CHINKON_MONUMENT_TRAY =
            BLOCKS.registerBlock("chinkon_monument_tray", ModelRitualPartBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(-1F, 3600000F)
                            .noLootTable().noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK));
    /** True ritual pedestal BE and interaction at each monument offering position; no extra block drop. */
    public static final DeferredBlock<ModelRitualPedestalBlock> CHINKON_MONUMENT_PEDESTAL =
            BLOCKS.registerBlock("chinkon_monument_pedestal", ModelRitualPedestalBlock::new,
                    BlockBehaviour.Properties.of().strength(-1F, 3600000F).noOcclusion().dynamicShape().noLootTable().pushReaction(PushReaction.BLOCK));

    public static final DeferredBlock<ModelRitualPartBlock> KAGUTSUCHI_HEARTH_PART =
            BLOCKS.registerBlock("kagutsuchi_hearth_part", ModelRitualPartBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(-1F, 3600000F)
                            .noLootTable().noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK));
    public static final DeferredBlock<ModelRitualPartBlock> KAGUTSUCHI_HEARTH_TRAY =
            BLOCKS.registerBlock("kagutsuchi_hearth_tray", ModelRitualPartBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(-1F, 3600000F)
                            .noLootTable().noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK));
    public static final DeferredBlock<ModelRitualPedestalBlock> KAGUTSUCHI_HEARTH_PEDESTAL =
            BLOCKS.registerBlock("kagutsuchi_hearth_pedestal", ModelRitualPedestalBlock::new,
                    BlockBehaviour.Properties.of().strength(-1F, 3600000F).noOcclusion().dynamicShape().noLootTable().pushReaction(PushReaction.BLOCK));

    /** Oyamatsumi T0–T2 reuse the original core/pedestal inventories and sparse model proxies. */
    public static final DeferredBlock<ModelRitualCoreBlock> OYAMATSUMI_SHRINE =
            BLOCKS.registerBlock("oyamatsumi_shrine", ModelRitualCoreBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(-1F, 3600000F)
                            .sound(SoundType.STONE).noLootTable().noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK));
    public static final DeferredBlock<ModelRitualPartBlock> OYAMATSUMI_SHRINE_PART =
            BLOCKS.registerBlock("oyamatsumi_shrine_part", ModelRitualPartBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(-1F, 3600000F)
                            .noLootTable().noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK));
    public static final DeferredBlock<ModelRitualPartBlock> OYAMATSUMI_SHRINE_TRAY =
            BLOCKS.registerBlock("oyamatsumi_shrine_tray", ModelRitualPartBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(-1F, 3600000F)
                            .noLootTable().noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK));
    public static final DeferredBlock<ModelRitualPedestalBlock> OYAMATSUMI_SHRINE_PEDESTAL =
            BLOCKS.registerBlock("oyamatsumi_shrine_pedestal", ModelRitualPedestalBlock::new,
                    BlockBehaviour.Properties.of().strength(-1F, 3600000F).noOcclusion().dynamicShape().noLootTable().pushReaction(PushReaction.BLOCK));

    /** Resource-sacrifice models use the same core, inventory and ownership implementation. */
    public static final DeferredBlock<ModelRitualCoreBlock> KUKUNOCHI_GROVE = modelCore("kukunochi_grove");
    public static final DeferredBlock<ModelRitualPartBlock> KUKUNOCHI_GROVE_PART = modelPart("kukunochi_grove_part");
    public static final DeferredBlock<ModelRitualPartBlock> KUKUNOCHI_GROVE_TRAY = modelPart("kukunochi_grove_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> KUKUNOCHI_GROVE_PEDESTAL = modelPedestal("kukunochi_grove_pedestal");

    public static final DeferredBlock<ModelRitualCoreBlock> KAYANOHIME_ARBOR = modelCore("kayanohime_arbor");
    public static final DeferredBlock<ModelRitualPartBlock> KAYANOHIME_ARBOR_PART = modelPart("kayanohime_arbor_part");
    public static final DeferredBlock<ModelRitualPartBlock> KAYANOHIME_ARBOR_TRAY = modelPart("kayanohime_arbor_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> KAYANOHIME_ARBOR_PEDESTAL = modelPedestal("kayanohime_arbor_pedestal");

    public static final DeferredBlock<ModelRitualCoreBlock> WATATSUMI_SANCTUARY = modelCore("watatsumi_sanctuary");
    public static final DeferredBlock<ModelRitualPartBlock> WATATSUMI_SANCTUARY_PART = modelPart("watatsumi_sanctuary_part");
    public static final DeferredBlock<ModelRitualPartBlock> WATATSUMI_SANCTUARY_TRAY = modelPart("watatsumi_sanctuary_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> WATATSUMI_SANCTUARY_PEDESTAL = modelPedestal("watatsumi_sanctuary_pedestal");

    public static final DeferredBlock<ModelRitualCoreBlock> HANIYASU_KILN = modelCore("haniyasu_kiln");
    public static final DeferredBlock<ModelRitualPartBlock> HANIYASU_KILN_PART = modelPart("haniyasu_kiln_part");
    public static final DeferredBlock<ModelRitualPartBlock> HANIYASU_KILN_TRAY = modelPart("haniyasu_kiln_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> HANIYASU_KILN_PEDESTAL = modelPedestal("haniyasu_kiln_pedestal");

    /** Zaohua T0–T5 retain the original crafting/redstone lifecycle and real offering inventories. */
    public static final DeferredBlock<ModelRitualCoreBlock> ZAOHUA_ORRERY = modelCore("zaohua_orrery");
    public static final DeferredBlock<ModelRitualPartBlock> ZAOHUA_ORRERY_PART = modelPart("zaohua_orrery_part");
    public static final DeferredBlock<ModelRitualPartBlock> ZAOHUA_ORRERY_TRAY = modelPart("zaohua_orrery_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> ZAOHUA_ORRERY_PEDESTAL = modelPedestal("zaohua_orrery_pedestal");

    /** Resonance relay model roles; the existing relay behavior and core inventories remain authoritative. */
    public static final DeferredBlock<ModelRitualCoreBlock> RESONANCE_RELAY = modelCore("resonance_relay");
    public static final DeferredBlock<ModelRitualPartBlock> RESONANCE_RELAY_PART = modelPart("resonance_relay_part");
    public static final DeferredBlock<ModelRitualPartBlock> RESONANCE_RELAY_TRAY = modelPart("resonance_relay_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> RESONANCE_RELAY_PEDESTAL = modelPedestal("resonance_relay_pedestal");

    /** 八方归元 reuses its existing SpiritBank behavior and real pedestal inventories. */
    public static final DeferredBlock<ModelRitualCoreBlock> BAFANG_GUIYUAN = modelCore("bafang_guiyuan");
    public static final DeferredBlock<ModelRitualPartBlock> BAFANG_GUIYUAN_PART = modelPart("bafang_guiyuan_part");
    public static final DeferredBlock<ModelRitualPartBlock> BAFANG_GUIYUAN_TRAY = modelPart("bafang_guiyuan_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> BAFANG_GUIYUAN_PEDESTAL = modelPedestal("bafang_guiyuan_pedestal");

    /** Day-cycle generators retain T0's zero slots and T1's four real offerings. */
    public static final DeferredBlock<ModelRitualCoreBlock> NICHIRIN_CIRCLE = modelCore("nichirin_circle");
    public static final DeferredBlock<ModelRitualPartBlock> NICHIRIN_CIRCLE_PART = modelPart("nichirin_circle_part");
    public static final DeferredBlock<ModelRitualPartBlock> NICHIRIN_CIRCLE_TRAY = modelPart("nichirin_circle_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> NICHIRIN_CIRCLE_PEDESTAL = modelPedestal("nichirin_circle_pedestal");

    public static final DeferredBlock<ModelRitualCoreBlock> TSUKIKAGE_CIRCLE = modelCore("tsukikage_circle");
    public static final DeferredBlock<ModelRitualPartBlock> TSUKIKAGE_CIRCLE_PART = modelPart("tsukikage_circle_part");
    public static final DeferredBlock<ModelRitualPartBlock> TSUKIKAGE_CIRCLE_TRAY = modelPart("tsukikage_circle_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> TSUKIKAGE_CIRCLE_PEDESTAL = modelPedestal("tsukikage_circle_pedestal");

    /** Yumewatari reuses the passive sleep-production behavior and supports 0/4/8 slots. */
    public static final DeferredBlock<ModelRitualCoreBlock> YUMEWATARI_CIRCLE = modelCore("yumewatari_circle");
    public static final DeferredBlock<ModelRitualPartBlock> YUMEWATARI_CIRCLE_PART = modelPart("yumewatari_circle_part");
    public static final DeferredBlock<ModelRitualPartBlock> YUMEWATARI_CIRCLE_TRAY = modelPart("yumewatari_circle_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> YUMEWATARI_CIRCLE_PEDESTAL = modelPedestal("yumewatari_circle_pedestal");

    /** Tsukumogami keeps one serial burn batch and 4/8/12 real offering inventories. */
    public static final DeferredBlock<ModelRitualCoreBlock> TSUKUMOGAMI_MOUND = modelCore("tsukumogami_mound");
    public static final DeferredBlock<ModelRitualPartBlock> TSUKUMOGAMI_MOUND_PART = modelPart("tsukumogami_mound_part");
    public static final DeferredBlock<ModelRitualPartBlock> TSUKUMOGAMI_MOUND_TRAY = modelPart("tsukumogami_mound_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> TSUKUMOGAMI_MOUND_PEDESTAL = modelPedestal("tsukumogami_mound_pedestal");

    /** Houjouno retains the original non-consuming harvest business and 4/8/12 mother-seed slots. */
    public static final DeferredBlock<ModelRitualCoreBlock> HOUJOUNO_TEIHOU = modelCore("houjouno_teihou");
    public static final DeferredBlock<ModelRitualPartBlock> HOUJOUNO_TEIHOU_PART = modelPart("houjouno_teihou_part");
    public static final DeferredBlock<ModelRitualPartBlock> HOUJOUNO_TEIHOU_TRAY = modelPart("houjouno_teihou_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> HOUJOUNO_TEIHOU_PEDESTAL = modelPedestal("houjouno_teihou_pedestal");

    /** Shujou reuses the non-consuming codex business with 4/8/12 real reading desks. */
    public static final DeferredBlock<ModelRitualCoreBlock> SHUJOU_YOROKU = modelCore("shujou_yoroku");
    public static final DeferredBlock<ModelRitualPartBlock> SHUJOU_YOROKU_PART = modelPart("shujou_yoroku_part");
    public static final DeferredBlock<ModelRitualPartBlock> SHUJOU_YOROKU_TRAY = modelPart("shujou_yoroku_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> SHUJOU_YOROKU_PEDESTAL = modelPedestal("shujou_yoroku_pedestal");

    /** Kanayamahiko keeps the original smelting jobs with 8/16/32 real offering trays. */
    public static final DeferredBlock<ModelRitualCoreBlock> KANAYAMAHIKO_FORGE = modelCore("kanayamahiko_forge");
    public static final DeferredBlock<ModelRitualPartBlock> KANAYAMAHIKO_FORGE_PART = modelPart("kanayamahiko_forge_part");
    public static final DeferredBlock<ModelRitualPartBlock> KANAYAMAHIKO_FORGE_TRAY = modelPart("kanayamahiko_forge_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> KANAYAMAHIKO_FORGE_PEDESTAL = modelPedestal("kanayamahiko_forge_pedestal");

    /** Sunako keeps batch brewing, its core reagent slot and 4/4/8 real bottle stands. */
    public static final DeferredBlock<ModelRitualCoreBlock> SUNAKO_APOTHECARY = modelCore("sunako_apothecary");
    public static final DeferredBlock<ModelRitualPartBlock> SUNAKO_APOTHECARY_PART = modelPart("sunako_apothecary_part");
    public static final DeferredBlock<ModelRitualPartBlock> SUNAKO_APOTHECARY_TRAY = modelPart("sunako_apothecary_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> SUNAKO_APOTHECARY_PEDESTAL = modelPedestal("sunako_apothecary_pedestal");

    /** Shiken retains one core equipment/book slot and four real offering desks at every tier. */
    public static final DeferredBlock<ModelRitualCoreBlock> SHIKEN_CIRCLE = modelCore("shiken_circle");
    public static final DeferredBlock<ModelRitualPartBlock> SHIKEN_CIRCLE_PART = modelPart("shiken_circle_part");
    public static final DeferredBlock<ModelRitualPartBlock> SHIKEN_CIRCLE_TRAY = modelPart("shiken_circle_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> SHIKEN_CIRCLE_PEDESTAL = modelPedestal("shiken_circle_pedestal");

    /** Bousen uses its 16/32/64 model seats as optional real-candle hosts. */
    public static final DeferredBlock<ModelRitualCoreBlock> BOUSEN_CIRCLE = modelCore("bousen_circle");
    public static final DeferredBlock<ModelRitualPartBlock> BOUSEN_CIRCLE_PART = modelPart("bousen_circle_part");
    public static final DeferredBlock<ModelRitualPartBlock> BOUSEN_CIRCLE_TRAY = modelPart("bousen_circle_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> BOUSEN_CIRCLE_PEDESTAL = modelPedestal("bousen_circle_pedestal");

    /** Reiyoku bath models keep the original zero-offering, player-in-bath behavior. */
    public static final DeferredBlock<ModelRitualCoreBlock> REIYOKU_CIRCLE = modelCore("reiyoku_circle");
    public static final DeferredBlock<ModelRitualPartBlock> REIYOKU_CIRCLE_PART = modelPart("reiyoku_circle_part");
    public static final DeferredBlock<ModelRitualPartBlock> REIYOKU_CIRCLE_TRAY = modelPart("reiyoku_circle_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> REIYOKU_CIRCLE_PEDESTAL = modelPedestal("reiyoku_circle_pedestal");

    /** Star Shift retains its GUI target core and 4/12/20 real catalyst trays at T1/T3/T5. */
    public static final DeferredBlock<ModelRitualCoreBlock> SEII_CIRCLE = modelCore("seii_circle");
    public static final DeferredBlock<ModelRitualPartBlock> SEII_CIRCLE_PART = modelPart("seii_circle_part");
    public static final DeferredBlock<ModelRitualPartBlock> SEII_CIRCLE_TRAY = modelPart("seii_circle_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> SEII_CIRCLE_PEDESTAL = modelPedestal("seii_circle_pedestal");

    /** Kami no Megumi reuses the existing grace progression/refinement business with 4–20 offerings. */
    public static final DeferredBlock<ModelRitualCoreBlock> KAMI_NO_MEGUMI = modelCore("kami_no_megumi");
    public static final DeferredBlock<ModelRitualPartBlock> KAMI_NO_MEGUMI_PART = modelPart("kami_no_megumi_part");
    public static final DeferredBlock<ModelRitualPartBlock> KAMI_NO_MEGUMI_TRAY = modelPart("kami_no_megumi_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> KAMI_NO_MEGUMI_PEDESTAL = modelPedestal("kami_no_megumi_pedestal");

    public static final DeferredBlock<ModelRitualCoreBlock> BARRIER_BREAK_CIRCLE = modelCore("barrier_break_circle");
    public static final DeferredBlock<ModelRitualPartBlock> BARRIER_BREAK_CIRCLE_PART = modelPart("barrier_break_circle_part");
    public static final DeferredBlock<ModelRitualPartBlock> BARRIER_BREAK_CIRCLE_TRAY = modelPart("barrier_break_circle_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> BARRIER_BREAK_CIRCLE_PEDESTAL = modelPedestal("barrier_break_circle_pedestal");

    /** Hyakki keeps its summon-session business with four/eight/eight real offering stands. */
    public static final DeferredBlock<ModelRitualCoreBlock> HYAKKI_YAGYO = modelCore("hyakki_yagyo");
    public static final DeferredBlock<ModelRitualPartBlock> HYAKKI_YAGYO_PART = modelPart("hyakki_yagyo_part");
    public static final DeferredBlock<ModelRitualPartBlock> HYAKKI_YAGYO_TRAY = modelPart("hyakki_yagyo_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> HYAKKI_YAGYO_PEDESTAL = modelPedestal("hyakki_yagyo_pedestal");

    /** The original vault business owns real crystals above 4/8/16/32/64/128 model seats. */
    public static final DeferredBlock<ModelRitualCoreBlock> WUJINZANG_VAULT = modelCore("wujinzang_vault");
    public static final DeferredBlock<ModelRitualPartBlock> WUJINZANG_VAULT_PART = modelPart("wujinzang_vault_part");
    public static final DeferredBlock<ModelRitualPartBlock> WUJINZANG_VAULT_TRAY = modelPart("wujinzang_vault_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> WUJINZANG_VAULT_PEDESTAL = modelPedestal("wujinzang_vault_pedestal");

    /** Doll orchestration reuses the existing workshop behavior and 16/32/64 real stands. */
    public static final DeferredBlock<ModelRitualCoreBlock> DOLL_ORCHESTRATION = modelCore("doll_orchestration");
    public static final DeferredBlock<ModelRitualPartBlock> DOLL_ORCHESTRATION_PART = modelPart("doll_orchestration_part");
    public static final DeferredBlock<ModelRitualPartBlock> DOLL_ORCHESTRATION_TRAY = modelPart("doll_orchestration_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> DOLL_ORCHESTRATION_PEDESTAL = modelPedestal("doll_orchestration_pedestal");

    /** Creative debug source: T0, no offering stands, original passive energy behavior. */
    public static final DeferredBlock<ModelRitualCoreBlock> SUKIMA_FERRY = modelCore("sukima_ferry");
    public static final DeferredBlock<ModelRitualPartBlock> SUKIMA_FERRY_PART = modelPart("sukima_ferry_part");
    public static final DeferredBlock<ModelRitualPartBlock> SUKIMA_FERRY_TRAY = modelPart("sukima_ferry_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> SUKIMA_FERRY_PEDESTAL = modelPedestal("sukima_ferry_pedestal");
    public static final DeferredBlock<ModelRitualCoreBlock> SAIR_ENERGY = modelCore("sair_energy");
    public static final DeferredBlock<ModelRitualPartBlock> SAIR_ENERGY_PART = modelPart("sair_energy_part");
    public static final DeferredBlock<ModelRitualPartBlock> SAIR_ENERGY_TRAY = modelPart("sair_energy_tray");
    public static final DeferredBlock<ModelRitualPedestalBlock> SAIR_ENERGY_PEDESTAL = modelPedestal("sair_energy_pedestal");

    private static BlockBehaviour.Properties modelProperties() {
        return BlockBehaviour.Properties.of().strength(-1F, 3600000F).noLootTable()
                .noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK);
    }

    private static DeferredBlock<ModelRitualCoreBlock> modelCore(String name) {
        return BLOCKS.registerBlock(name, ModelRitualCoreBlock::new, modelProperties().mapColor(MapColor.STONE).sound(SoundType.STONE));
    }

    private static DeferredBlock<ModelRitualPartBlock> modelPart(String name) {
        return BLOCKS.registerBlock(name, ModelRitualPartBlock::new, modelProperties().mapColor(MapColor.NONE));
    }

    private static DeferredBlock<ModelRitualPedestalBlock> modelPedestal(String name) {
        return BLOCKS.registerBlock(name, ModelRitualPedestalBlock::new, modelProperties());
    }

    public static final DeferredBlock<com.bitsson.gensokyou.block.PackedRitualBlock> PACKED_RITUAL =
            BLOCKS.registerBlock("packed_ritual", com.bitsson.gensokyou.block.PackedRitualBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(2F / 3F, 1200F));

    /** 隙间传送门：由结界仪式行为管理，不可摧毁、可穿行（接触即传送）、无物品形态。 */
    public static final DeferredBlock<SukimaBlock> SUKIMA =
            BLOCKS.registerBlock("sukima", SukimaBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE)
                            .strength(-1.0F, 3600000.0F).noLootTable()
                            .noCollission());

    /**
     * 无尽藏晶：仪式产物与托管载体。本体空模型，1.5 格高正菱形水晶由 BER 绘制、可穿行。
     * 不可破坏、无掉落（玩家/爆炸均无法摧毁）；仪式经 setBlock/removeBlock 仍可移除。
     */
    public static final DeferredBlock<CrystalBlock> CRYSTAL =
            BLOCKS.registerBlock("crystal", CrystalBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_CYAN)
                            .strength(-1.0F, 3600000.0F).noLootTable()
                            .sound(SoundType.AMETHYST_CLUSTER)
                            .lightLevel(state -> 12).noOcclusion());

    /** 弹幕方术装配台：主武器模块化修改的方块化入口（右击开界面）。 */
    public static final DeferredBlock<DanmakuAssemblyBenchBlock> DANMAKU_ASSEMBLY_BENCH =
            BLOCKS.registerBlock("danmaku_assembly_bench", DanmakuAssemblyBenchBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.5F, 6F)
                            .sound(SoundType.WOOD));

    public static final DeferredBlock<com.bitsson.gensokyou.block.RitualCraftingWorkbenchBlock> RITUAL_CRAFTING_WORKBENCH =
            BLOCKS.registerBlock("ritual_crafting_workbench", com.bitsson.gensokyou.block.RitualCraftingWorkbenchBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(2.5F, 6F).sound(SoundType.WOOD)
                            .noOcclusion().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK));
    public static final DeferredBlock<com.bitsson.gensokyou.block.RitualCraftingWorkbenchPartBlock> RITUAL_CRAFTING_WORKBENCH_PART =
            BLOCKS.registerBlock("ritual_crafting_workbench_part", com.bitsson.gensokyou.block.RitualCraftingWorkbenchPartBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(2.5F, 6F).sound(SoundType.WOOD)
                            .noOcclusion().noLootTable().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK));

    /**
     * 灵力引爆器：真正的可放置方块（碰撞箱 + 方块贴图 + 右键开配置界面）。
     *
     * <p>它同时是设备与爆炸物：沉睡态由 {@code SpiritBombBlockEntity} 保存参数，
     * 启动后自行倒计时起爆。掉落由 {@link com.bitsson.gensokyou.block.SpiritBombBlock#getDrops}
     * 按运行时状态决定，故 {@code noLootTable()}。
     */
    public static final DeferredBlock<SpiritBombBlock> SPIRIT_BOMB =
            BLOCKS.registerBlock("spirit_bomb", SpiritBombBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED)
                            .strength(1.5F, 6F).sound(SoundType.STONE)
                            .noOcclusion().noLootTable());

    /**
     * 整地器：可放置的施工设备。右键开界面配置长(X)/宽(Z)/高(Y)盒体并启动，
     * 按盒体清除地形白名单、把底层铺成泥土。掉落由 {@code LandscapingBlock#getDrops} 给。
     */
    public static final DeferredBlock<LandscapingBlock> LANDSCAPING =
            BLOCKS.registerBlock("landscaping_tool", LandscapingBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN)
                            .strength(1.5F, 6F).sound(SoundType.STONE).noOcclusion().noLootTable());

    /** Fixed Marisa attic telescope; placed by the forest blueprint, no portable item. */
    public static final DeferredBlock<ForestTelescopeBlock> FOREST_TELESCOPE =
            BLOCKS.registerBlock("forest_telescope", ForestTelescopeBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.GOLD)
                            .strength(-1.0F, 3_600_000.0F).pushReaction(PushReaction.BLOCK)
                            .sound(SoundType.METAL).noOcclusion().noLootTable());

    /**
     * 聚宝盆：7×7×7 范围内牵引掉落物，9 格容量、满仓即停。
     *
     * <p>{@code fill} 四档由容器占用格数派生，驱动盆膛符文贴图与 0~3 微光；
     * 掉落由掉落表给（本体），内容物由 {@code onRemove → dropContents()} 负责。
     */
    public static final DeferredBlock<TreasureBasinBlock> TREASURE_BASIN =
            BLOCKS.registerBlock("treasure_basin", TreasureBasinBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.GOLD)
                            .strength(2.0F, 6F).sound(SoundType.METAL).noOcclusion()
                            .lightLevel(state -> state.getValue(TreasureBasinBlock.FILL)));

    /** 三阶返照铜镜：单次放置的上下两半，供品由下半方块实体持久化。 */
    public static final DeferredBlock<ChinkonMirrorSampleBlock> CHINKON_MIRROR_SAMPLE =
            BLOCKS.registerBlock("chinkon_mirror_sample", ChinkonMirrorSampleBlock::new,
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                            .strength(2.0F, 6.0F).sound(SoundType.COPPER).noOcclusion());

    // ---------------- 幻想乡素材方块（矿产/土产/木材）----------------
    /** 矿产：辰砂 / 灵铁矿 / 星银矿 / 鬼石。 */
    public static final DeferredBlock<Block> CINNABAR =
            BLOCKS.registerBlock("cinnabar", Block::new, oreProperties());
    public static final DeferredBlock<Block> SPIRIT_IRON_ORE =
            BLOCKS.registerBlock("spirit_iron_ore", Block::new, oreProperties());
    public static final DeferredBlock<Block> STAR_SILVER_ORE =
            BLOCKS.registerBlock("star_silver_ore", Block::new, oreProperties());
    public static final DeferredBlock<Block> ONI_STONE =
            BLOCKS.registerBlock("oni_stone", Block::new, oreProperties());
    /** 土产：灵土 / 瓷土 / 彼岸土 / 月砂。 */
    public static final DeferredBlock<SpiritSoilBlock> SPIRIT_SOIL =
            BLOCKS.registerBlock("spirit_soil", SpiritSoilBlock::new, soilProperties());
    /** 灵土耕地：锄 {@link #SPIRIT_SOIL} 得到；失效塌陷退回灵土而非泥土。 */
    public static final DeferredBlock<SpiritSoilFarmlandBlock> SPIRIT_SOIL_FARMLAND =
            BLOCKS.registerBlock("spirit_soil_farmland", SpiritSoilFarmlandBlock::new, farmlandProperties());
    public static final DeferredBlock<Block> PORCELAIN_CLAY =
            BLOCKS.registerBlock("porcelain_clay", Block::new, soilProperties());
    public static final DeferredBlock<Block> HIGAN_SOIL =
            BLOCKS.registerBlock("higan_soil", Block::new, soilProperties());
    public static final DeferredBlock<Block> MOON_SAND =
            BLOCKS.registerBlock("moon_sand", Block::new, sandProperties());
    /** 木材：神木 / 魔法木 / 常世木（原木柱，axis 朝向）。 */
    public static final DeferredBlock<Block> SACRED_WOOD =
            BLOCKS.registerBlock("sacred_wood", RotatedPillarBlock::new, woodProperties());
    public static final DeferredBlock<Block> MAGIC_WOOD =
            BLOCKS.registerBlock("magic_wood", RotatedPillarBlock::new, woodProperties());
    public static final DeferredBlock<Block> ETERNAL_WOOD =
            BLOCKS.registerBlock("eternal_wood", RotatedPillarBlock::new, woodProperties());
    /** 树叶（主题色叶簇）与树苗（十字小株）。 */
    public static final DeferredBlock<Block> SACRED_LEAVES =
            BLOCKS.registerBlock("sacred_leaves", Block::new, leavesProperties());
    public static final DeferredBlock<Block> MAGIC_LEAVES =
            BLOCKS.registerBlock("magic_leaves", Block::new, leavesProperties());
    public static final DeferredBlock<Block> ETERNAL_LEAVES =
            BLOCKS.registerBlock("eternal_leaves", Block::new, leavesProperties());
    public static final DeferredBlock<SpiritSaplingBlock> SACRED_SAPLING =
            BLOCKS.registerBlock("sacred_sapling", SpiritSaplingBlock::new, plantProperties());
    public static final DeferredBlock<SpiritSaplingBlock> MAGIC_SAPLING =
            BLOCKS.registerBlock("magic_sapling", SpiritSaplingBlock::new, plantProperties());
    public static final DeferredBlock<SaplingBlock> ETERNAL_SAPLING =
            BLOCKS.registerBlock("eternal_sapling", props -> new SaplingBlock(
                    GensokyoNaturalBlocks.treeGrower("eternal", "eternal_tree", false), props), plantProperties().randomTicks());
    public static final DeferredBlock<SpiritPlantBlock> SPIRIT_HERB =
            BLOCKS.registerBlock("spirit_herb", SpiritPlantBlock::new, plantProperties());
    public static final DeferredBlock<SpiritPlantBlock> GENTIAN =
            BLOCKS.registerBlock("gentian", SpiritPlantBlock::new, plantProperties());
    public static final DeferredBlock<SpiritPlantBlock> HIGANBANA =
            BLOCKS.registerBlock("higanbana", SpiritPlantBlock::new, plantProperties());
    public static final DeferredBlock<SpiritPlantBlock> MAGIC_MUSHROOM =
            BLOCKS.registerBlock("magic_mushroom", SpiritPlantBlock::new, plantProperties());

    /** 作物：4 种幻想乡植物的种子化产物（6 阶段 {@link SpiritCropBlock}）。 */
    public static final DeferredBlock<SpiritCropBlock> SPIRIT_HERB_CROP =
            BLOCKS.registerBlock("spirit_herb_crop", p -> new SpiritCropBlock(p, false), cropProperties());
    public static final DeferredBlock<SpiritCropBlock> GENTIAN_CROP =
            BLOCKS.registerBlock("gentian_crop", p -> new SpiritCropBlock(p, false), cropProperties());
    /** 彼岸花与魔法菇可种彼岸土（{@link SpiritCropBlock#mayPlaceOn}）。 */
    public static final DeferredBlock<SpiritCropBlock> HIGANBANA_CROP =
            BLOCKS.registerBlock("higanbana_crop", p -> new SpiritCropBlock(p, true), cropProperties());
    public static final DeferredBlock<SpiritCropBlock> MAGIC_MUSHROOM_CROP =
            BLOCKS.registerBlock("magic_mushroom_crop", p -> new SpiritCropBlock(p, true), cropProperties());

    // ---------------- 幻想乡大面积地形方块与地表植被 ----------------
    /** 基础岩土：幻想石 / 幻想土 / 幻想草径 / 幻想沙。 */
    public static final DeferredBlock<Block> GENSOKYO_STONE =
            BLOCKS.registerBlock("gensokyo_stone", Block::new, terrainStoneProperties());
    public static final DeferredBlock<Block> GENSOKYO_DIRT =
            BLOCKS.registerBlock("gensokyo_dirt", Block::new, soilProperties());
    public static final DeferredBlock<Block> GENSOKYO_GRASS_BLOCK =
            BLOCKS.registerBlock("gensokyo_grass_block", Block::new, grassBlockProperties());
    public static final DeferredBlock<Block> GENSOKYO_SAND =
            BLOCKS.registerBlock("gensokyo_sand", Block::new, sandProperties());
    /** 群系专属基底：白玉岩（白玉楼/高山） / 地底暗岩（地灵殿/深层） / 林间腐殖土（魔法森林/竹林）。 */
    public static final DeferredBlock<Block> HAKUGYOKU_STONE =
            BLOCKS.registerBlock("hakugyoku_stone", Block::new, terrainStoneProperties());
    public static final DeferredBlock<Block> CHIREIDEN_DEEPSLATE =
            BLOCKS.registerBlock("chireiden_deepslate", Block::new, deepslateProperties());
    public static final DeferredBlock<Block> FOREST_HUMUS =
            BLOCKS.registerBlock("forest_humus", Block::new, grassBlockProperties());
    /** 16x16 地表植被：幻想灵茵 / 冥界落樱瓣 / 幽光蕈簇 / 雾湖芦苇。 */
    public static final DeferredBlock<SpiritPlantBlock> GENSOKYO_SHORT_GRASS =
            BLOCKS.registerBlock("gensokyo_short_grass", SpiritPlantBlock::new, plantProperties());
    public static final DeferredBlock<SpiritPlantBlock> FALLEN_SAKURA_PETALS =
            BLOCKS.registerBlock("fallen_sakura_petals", SpiritPlantBlock::new, plantProperties());
    public static final DeferredBlock<SpiritPlantBlock> GLOW_MUSHROOM_CLUSTER =
            BLOCKS.registerBlock("glow_mushroom_cluster", SpiritPlantBlock::new,
                    plantProperties().lightLevel(state -> 7));
    public static final DeferredBlock<SugarCaneBlock> MISTY_REED =
            BLOCKS.registerBlock("misty_reed", SugarCaneBlock::new, plantProperties().randomTicks());

    private static BlockBehaviour.Properties terrainStoneProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
                .strength(1.5F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.STONE);
    }

    private static BlockBehaviour.Properties deepslateProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
                .strength(3.0F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE);
    }

    private static BlockBehaviour.Properties grassBlockProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.GRASS)
                .strength(0.6F).sound(SoundType.GRASS);
    }

    private static BlockBehaviour.Properties oreProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
                .strength(3.0F, 3.0F).requiresCorrectToolForDrops().sound(SoundType.STONE);
    }

    private static BlockBehaviour.Properties soilProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.DIRT)
                .strength(0.6F).sound(SoundType.GRAVEL);
    }

    private static BlockBehaviour.Properties sandProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SAND)
                .strength(0.5F).sound(SoundType.SAND);
    }

    /** 耕地属性：和原版耕地一致的强度与音效（{@code 0.6F}，脚步为 GRAVEL），参与随机刻。 */
    private static BlockBehaviour.Properties farmlandProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.DIRT)
                .strength(0.6F).sound(SoundType.GRAVEL)
                .randomTicks();
    }

    /** 作物属性：无碰撞、瞬间破坏、踏过即毁，参与随机刻。 */
    private static BlockBehaviour.Properties cropProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.PLANT)
                .noCollission().instabreak().sound(SoundType.CROP)
                .pushReaction(PushReaction.DESTROY)
                .randomTicks();
    }

    private static BlockBehaviour.Properties woodProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                .strength(2.0F, 3.0F).sound(SoundType.WOOD);
    }

    private static BlockBehaviour.Properties leavesProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.PLANT)
                .strength(0.2F).sound(SoundType.GRASS).noOcclusion().ignitedByLava();
    }

    private static BlockBehaviour.Properties plantProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.PLANT)
                .noCollission().instabreak().sound(SoundType.GRASS)
                .pushReaction(PushReaction.DESTROY);
    }

    /** 查询方块的仪式品阶；非品阶方块返回 -1（如仪式核心、单方块化后的祭品台）。 */
    public static int tierOf(Block block) {
        if (block instanceof TieredBlock tiered) {
            return tiered.tier();
        }
        return -1;
    }
}
