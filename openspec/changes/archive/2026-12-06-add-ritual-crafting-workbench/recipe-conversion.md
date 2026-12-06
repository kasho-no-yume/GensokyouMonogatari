# 仪式核心配方逐阶转换表

本次范围：30 条现有正式核心配方转为有序 9×9，62 个阶级保留为后续独立设计。全部 92 个生存阶级均已有模型定义，模型行为与迁移验收仍由原迁移 change 签收；赛尔能源 T0 继续为创造专用。

成本快照：`tools/data/ritual_workbench_costs.json`；每条配方的精确位置与数量：`src/main/resources/data/gensokyou/recipe/<layout>.json`。

| 仪式 / 阶 | 原获取入口 | 本次生产配方 / 输出 layout | 世界进度 | 材料与中间件 |
|---|---|---|---|---|
| `gensokyou:bafang_guiyuan_circle` T2 | `legacy-structure:bafang_guiyuan_circle.json` | 待独立设计；layout `bafang_guiyuan_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:bafang_guiyuan_circle` T3 | `legacy-structure:bafang_guiyuan_circle.json` | 待独立设计；layout `bafang_guiyuan_t3` 已登记 | 幻想乡 | 后续配方设计确认 |
| `gensokyou:bafang_guiyuan_circle` T4 | `legacy-structure:bafang_guiyuan_circle.json` | 待独立设计；layout `bafang_guiyuan_t4` 已登记 | 超人类 4 | 后续配方设计确认 |
| `gensokyou:bafang_guiyuan_circle` T5 | `legacy-structure:bafang_guiyuan_circle.json` | 待独立设计；layout `bafang_guiyuan_t5` 已登记 | 超人类 5 | 后续配方设计确认 |
| `gensokyou:barrier_break_circle` T2 | `legacy-structure:barrier_break_circle.json` | 待独立设计；layout `barrier_break_circle` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:bousen_circle` T1 | `legacy-structure:bousen_circle.json` | 待独立设计；layout `bousen_circle` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:bousen_circle` T2 | `legacy-structure:bousen_circle.json` | 待独立设计；layout `bousen_circle_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:bousen_circle` T3 | `legacy-structure:bousen_circle.json` | 待独立设计；layout `bousen_circle_t3` 已登记 | 幻想乡 | 后续配方设计确认 |
| `gensokyou:chinkon_hanshou_circle` T1 | `3x3:chinkon_monument.json` | `chinkon_monument` → 同名 layout | 下界 | `gensokyou:ritual_core` ×1；`gensokyou:ritual_stone_1` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:soul_lantern` ×1；`minecraft:amethyst_block` ×1；`minecraft:chain` ×1；`gensokyou:spirit_iron` ×1 |
| `gensokyou:chinkon_hanshou_circle` T2 | `3x3:chinkon_monument_t2.json` | `chinkon_monument_t2` → 同名 layout | 末地 | `gensokyou:chinkon_monument` ×1；`gensokyou:ritual_stone_2` ×2；`minecraft:crying_obsidian` ×2；`minecraft:soul_lantern` ×1；`gensokyou:refined_cinnabar` ×2；`gensokyou:sacred_wood` ×1 |
| `gensokyou:chinkon_hanshou_circle` T3 | `3x3:chinkon_monument_t3.json` | `chinkon_monument_t3` → 同名 layout | 幻想乡 | `gensokyou:chinkon_monument_t2` ×1；`gensokyou:ritual_stone_3` ×2；`minecraft:purpur_block` ×2；`gensokyou:star_silver` ×2；`gensokyou:broken_spell_card_star` ×1；`minecraft:amethyst_block` ×1 |
| `gensokyou:chinkon_hanshou_circle` T4 | `3x3:chinkon_monument_t4.json` | `chinkon_monument_t4` → 同名 layout | 超人类 4 | `gensokyou:chinkon_monument_t3` ×1；`gensokyou:ritual_stone_4` ×2；`minecraft:end_stone_bricks` ×2；`gensokyou:star_silver` ×2；`gensokyou:spellcard_star` ×1；`gensokyou:magic_wood` ×1 |
| `gensokyou:chinkon_hanshou_circle` T5 | `3x3:chinkon_monument_t5.json` | `chinkon_monument_t5` → 同名 layout | 超人类 5 | `gensokyou:chinkon_monument_t4` ×1；`gensokyou:ritual_stone_5` ×2；`gensokyou:dragon_scale` ×2；`gensokyou:spellcard_star` ×2；`gensokyou:eternal_wood` ×1；`gensokyou:tide_crystal` ×1 |
| `gensokyou:doll_orchestration_circle` T3 | `legacy-structure:doll_orchestration_circle.json` | 待独立设计；layout `doll_orchestration_t3` 已登记 | 幻想乡 | 后续配方设计确认 |
| `gensokyou:doll_orchestration_circle` T4 | `legacy-structure:doll_orchestration_circle.json` | 待独立设计；layout `doll_orchestration_t4` 已登记 | 超人类 4 | 后续配方设计确认 |
| `gensokyou:doll_orchestration_circle` T5 | `legacy-structure:doll_orchestration_circle.json` | 待独立设计；layout `doll_orchestration_t5` 已登记 | 超人类 5 | 后续配方设计确认 |
| `gensokyou:haniyasu_circle` T0 | `3x3:haniyasu_kiln.json` | `haniyasu_kiln` → 同名 layout | 初始 | `gensokyou:ritual_core` ×1；`gensokyou:ritual_stone_0` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:mud_bricks` ×2；`minecraft:clay` ×1；`minecraft:lantern` ×1 |
| `gensokyou:haniyasu_circle` T1 | `3x3:haniyasu_kiln_t1.json` | `haniyasu_kiln_t1` → 同名 layout | 下界 | `gensokyou:haniyasu_kiln` ×1；`gensokyou:ritual_stone_1` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:terracotta` ×1；`minecraft:packed_mud` ×1；`gensokyou:spirit_iron` ×2 |
| `gensokyou:haniyasu_circle` T2 | `3x3:haniyasu_kiln_t2.json` | `haniyasu_kiln_t2` → 同名 layout | 末地 | `gensokyou:haniyasu_kiln_t1` ×1；`gensokyou:ritual_stone_2` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:dripstone_block` ×1；`minecraft:calcite` ×1；`gensokyou:star_silver` ×1；`gensokyou:refined_cinnabar` ×1 |
| `gensokyou:houjouno_teihou_circle` T0 | `legacy-structure:houjouno_teihou_circle.json` | 待独立设计；layout `houjouno_teihou` 已登记 | 初始 | 后续配方设计确认 |
| `gensokyou:houjouno_teihou_circle` T1 | `legacy-structure:houjouno_teihou_circle.json` | 待独立设计；layout `houjouno_teihou_t1` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:houjouno_teihou_circle` T2 | `legacy-structure:houjouno_teihou_circle.json` | 待独立设计；layout `houjouno_teihou_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:hyakki_yagyo_circle` T1 | `legacy-structure:hyakki_yagyo_circle.json` | 待独立设计；layout `hyakki_yagyo` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:hyakki_yagyo_circle` T2 | `legacy-structure:hyakki_yagyo_circle.json` | 待独立设计；layout `hyakki_yagyo_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:hyakki_yagyo_circle` T3 | `legacy-structure:hyakki_yagyo_circle.json` | 待独立设计；layout `hyakki_yagyo_t3` 已登记 | 幻想乡 | 后续配方设计确认 |
| `gensokyou:kagutsuchi_flame_circle` T0 | `3x3:kagutsuchi_hearth.json` | `kagutsuchi_hearth` → 同名 layout | 初始 | `gensokyou:ritual_core` ×1；`gensokyou:ritual_stone_0` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:coal_block` ×2；`minecraft:copper_block` ×1；`minecraft:lantern` ×1 |
| `gensokyou:kagutsuchi_flame_circle` T1 | `3x3:kagutsuchi_hearth_t1.json` | `kagutsuchi_hearth_t1` → 同名 layout | 下界 | `gensokyou:kagutsuchi_hearth` ×1；`gensokyou:ritual_stone_1` ×2；`minecraft:polished_blackstone_bricks` ×2；`minecraft:copper_block` ×2；`minecraft:soul_lantern` ×1；`gensokyou:spirit_iron` ×1 |
| `gensokyou:kagutsuchi_flame_circle` T2 | `3x3:kagutsuchi_hearth_t2.json` | `kagutsuchi_hearth_t2` → 同名 layout | 末地 | `gensokyou:kagutsuchi_hearth_t1` ×1；`gensokyou:ritual_stone_2` ×2；`minecraft:crying_obsidian` ×2；`minecraft:polished_basalt` ×1；`minecraft:glowstone` ×1；`gensokyou:refined_cinnabar` ×2 |
| `gensokyou:kagutsuchi_flame_circle` T3 | `3x3:kagutsuchi_hearth_t3.json` | `kagutsuchi_hearth_t3` → 同名 layout | 幻想乡 | `gensokyou:kagutsuchi_hearth_t2` ×1；`gensokyou:ritual_stone_3` ×2；`minecraft:crying_obsidian` ×2；`gensokyou:star_silver` ×2；`gensokyou:broken_spell_card_star` ×1；`gensokyou:sacred_wood` ×1 |
| `gensokyou:kami_no_megumi_circle` T1 | `legacy-structure:kami_no_megumi_circle.json` | 待独立设计；layout `kami_no_megumi` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:kami_no_megumi_circle` T2 | `legacy-structure:kami_no_megumi_circle.json` | 待独立设计；layout `kami_no_megumi_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:kami_no_megumi_circle` T3 | `legacy-structure:kami_no_megumi_circle.json` | 待独立设计；layout `kami_no_megumi_t3` 已登记 | 幻想乡 | 后续配方设计确认 |
| `gensokyou:kami_no_megumi_circle` T4 | `legacy-structure:kami_no_megumi_circle.json` | 待独立设计；layout `kami_no_megumi_t4` 已登记 | 超人类 4 | 后续配方设计确认 |
| `gensokyou:kami_no_megumi_circle` T5 | `legacy-structure:kami_no_megumi_circle.json` | 待独立设计；layout `kami_no_megumi_t5` 已登记 | 超人类 5 | 后续配方设计确认 |
| `gensokyou:kanayamahiko_circle` T0 | `legacy-structure:kanayamahiko_circle.json` | 待独立设计；layout `kanayamahiko_forge` 已登记 | 初始 | 后续配方设计确认 |
| `gensokyou:kanayamahiko_circle` T1 | `legacy-structure:kanayamahiko_circle.json` | 待独立设计；layout `kanayamahiko_forge_t1` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:kanayamahiko_circle` T2 | `legacy-structure:kanayamahiko_circle.json` | 待独立设计；layout `kanayamahiko_forge_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:kaya_no_hime_circle` T0 | `3x3:kayanohime_arbor.json` | `kayanohime_arbor` → 同名 layout | 初始 | `gensokyou:ritual_core` ×1；`gensokyou:ritual_stone_0` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:moss_block` ×1；`minecraft:oak_log` ×1；`minecraft:poppy` ×1；`minecraft:lantern` ×1 |
| `gensokyou:kaya_no_hime_circle` T1 | `3x3:kayanohime_arbor_t1.json` | `kayanohime_arbor_t1` → 同名 layout | 下界 | `gensokyou:kayanohime_arbor` ×1；`gensokyou:ritual_stone_1` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:moss_block` ×1；`minecraft:cornflower` ×1；`gensokyou:spirit_iron` ×2 |
| `gensokyou:kaya_no_hime_circle` T2 | `3x3:kayanohime_arbor_t2.json` | `kayanohime_arbor_t2` → 同名 layout | 末地 | `gensokyou:kayanohime_arbor_t1` ×1；`gensokyou:ritual_stone_2` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:flowering_azalea` ×1；`minecraft:lily_of_the_valley` ×1；`gensokyou:star_silver` ×1；`gensokyou:refined_cinnabar` ×1 |
| `gensokyou:kukunochi_circle` T0 | `3x3:kukunochi_grove.json` | `kukunochi_grove` → 同名 layout | 初始 | `gensokyou:ritual_core` ×1；`gensokyou:ritual_stone_0` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:dark_oak_log` ×1；`minecraft:stone_bricks` ×1；`minecraft:mossy_cobblestone` ×1；`minecraft:lantern` ×1 |
| `gensokyou:kukunochi_circle` T1 | `3x3:kukunochi_grove_t1.json` | `kukunochi_grove_t1` → 同名 layout | 下界 | `gensokyou:kukunochi_grove` ×1；`gensokyou:ritual_stone_1` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:cherry_log` ×1；`minecraft:deepslate_tiles` ×1；`gensokyou:spirit_iron` ×2 |
| `gensokyou:kukunochi_circle` T2 | `3x3:kukunochi_grove_t2.json` | `kukunochi_grove_t2` → 同名 layout | 末地 | `gensokyou:kukunochi_grove_t1` ×1；`gensokyou:ritual_stone_2` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:cherry_sapling` ×1；`minecraft:sea_lantern` ×1；`gensokyou:star_silver` ×1；`gensokyou:refined_cinnabar` ×1 |
| `gensokyou:nichirin_circle` T0 | `legacy-structure:nichirin_circle.json` | 待独立设计；layout `nichirin_circle` 已登记 | 初始 | 后续配方设计确认 |
| `gensokyou:nichirin_circle` T1 | `legacy-structure:nichirin_circle.json` | 待独立设计；layout `nichirin_circle_t1` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:oyamatsumi_circle` T0 | `3x3:oyamatsumi_shrine.json` | `oyamatsumi_shrine` → 同名 layout | 初始 | `gensokyou:ritual_core` ×1；`gensokyou:ritual_stone_0` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:deepslate` ×2；`minecraft:raw_iron_block` ×1；`minecraft:lantern` ×1 |
| `gensokyou:oyamatsumi_circle` T1 | `3x3:oyamatsumi_shrine_t1.json` | `oyamatsumi_shrine_t1` → 同名 layout | 下界 | `gensokyou:oyamatsumi_shrine` ×1；`gensokyou:ritual_stone_1` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:amethyst_block` ×1；`minecraft:waxed_copper_block` ×1；`gensokyou:spirit_iron` ×2 |
| `gensokyou:oyamatsumi_circle` T2 | `3x3:oyamatsumi_shrine_t2.json` | `oyamatsumi_shrine_t2` → 同名 layout | 末地 | `gensokyou:oyamatsumi_shrine_t1` ×1；`gensokyou:ritual_stone_2` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:lapis_block` ×1；`minecraft:calcite` ×1；`gensokyou:star_silver` ×1；`gensokyou:refined_cinnabar` ×1 |
| `gensokyou:reiyoku_circle` T1 | `legacy-structure:reiyoku_circle.json` | 待独立设计；layout `reiyoku_circle` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:reiyoku_circle` T2 | `legacy-structure:reiyoku_circle.json` | 待独立设计；layout `reiyoku_circle_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:reiyoku_circle` T3 | `legacy-structure:reiyoku_circle.json` | 待独立设计；layout `reiyoku_circle_t3` 已登记 | 幻想乡 | 后续配方设计确认 |
| `gensokyou:reiyoku_circle` T4 | `legacy-structure:reiyoku_circle.json` | 待独立设计；layout `reiyoku_circle_t4` 已登记 | 超人类 4 | 后续配方设计确认 |
| `gensokyou:reiyoku_circle` T5 | `legacy-structure:reiyoku_circle.json` | 待独立设计；layout `reiyoku_circle_t5` 已登记 | 超人类 5 | 后续配方设计确认 |
| `gensokyou:resonance_relay` T2 | `legacy-structure:resonance_relay.json` | 待独立设计；layout `resonance_relay_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:resonance_relay` T3 | `legacy-structure:resonance_relay.json` | 待独立设计；layout `resonance_relay_t3` 已登记 | 幻想乡 | 后续配方设计确认 |
| `gensokyou:resonance_relay` T4 | `legacy-structure:resonance_relay.json` | 待独立设计；layout `resonance_relay_t4` 已登记 | 超人类 4 | 后续配方设计确认 |
| `gensokyou:resonance_relay` T5 | `legacy-structure:resonance_relay.json` | 待独立设计；layout `resonance_relay_t5` 已登记 | 超人类 5 | 后续配方设计确认 |
| `gensokyou:seii_circle` T1 | `legacy-structure:seii_circle.json` | 待独立设计；layout `seii_circle` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:seii_circle` T3 | `legacy-structure:seii_circle.json` | 待独立设计；layout `seii_circle_t3` 已登记 | 幻想乡 | 后续配方设计确认 |
| `gensokyou:seii_circle` T5 | `legacy-structure:seii_circle.json` | 待独立设计；layout `seii_circle_t5` 已登记 | 超人类 5 | 后续配方设计确认 |
| `gensokyou:shiken_circle` T1 | `legacy-structure:shiken_circle.json` | 待独立设计；layout `shiken_circle` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:shiken_circle` T2 | `legacy-structure:shiken_circle.json` | 待独立设计；layout `shiken_circle_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:shiken_circle` T3 | `legacy-structure:shiken_circle.json` | 待独立设计；layout `shiken_circle_t3` 已登记 | 幻想乡 | 后续配方设计确认 |
| `gensokyou:shujou_yoroku_circle` T0 | `legacy-structure:shujou_yoroku_circle.json` | 待独立设计；layout `shujou_yoroku` 已登记 | 初始 | 后续配方设计确认 |
| `gensokyou:shujou_yoroku_circle` T1 | `legacy-structure:shujou_yoroku_circle.json` | 待独立设计；layout `shujou_yoroku_t1` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:shujou_yoroku_circle` T2 | `legacy-structure:shujou_yoroku_circle.json` | 待独立设计；layout `shujou_yoroku_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:sunako_circle` T1 | `legacy-structure:sunako_circle.json` | 待独立设计；layout `sunako_apothecary` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:sunako_circle` T2 | `legacy-structure:sunako_circle.json` | 待独立设计；layout `sunako_apothecary_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:sunako_circle` T3 | `legacy-structure:sunako_circle.json` | 待独立设计；layout `sunako_apothecary_t3` 已登记 | 幻想乡 | 后续配方设计确认 |
| `gensokyou:tsukikage_circle` T0 | `legacy-structure:tsukikage_circle.json` | 待独立设计；layout `tsukikage_circle` 已登记 | 初始 | 后续配方设计确认 |
| `gensokyou:tsukikage_circle` T1 | `legacy-structure:tsukikage_circle.json` | 待独立设计；layout `tsukikage_circle_t1` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:tsukumogami_no_tsuka` T0 | `legacy-structure:tsukumogami_no_tsuka.json` | 待独立设计；layout `tsukumogami_mound` 已登记 | 初始 | 后续配方设计确认 |
| `gensokyou:tsukumogami_no_tsuka` T1 | `legacy-structure:tsukumogami_no_tsuka.json` | 待独立设计；layout `tsukumogami_mound_t1` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:tsukumogami_no_tsuka` T2 | `legacy-structure:tsukumogami_no_tsuka.json` | 待独立设计；layout `tsukumogami_mound_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:watatsumi_circle` T0 | `3x3:watatsumi_sanctuary.json` | `watatsumi_sanctuary` → 同名 layout | 初始 | `gensokyou:ritual_core` ×1；`gensokyou:ritual_stone_0` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:prismarine_bricks` ×1；`minecraft:blue_ice` ×1；`minecraft:fishing_rod` ×1；`minecraft:lantern` ×1 |
| `gensokyou:watatsumi_circle` T1 | `3x3:watatsumi_sanctuary_t1.json` | `watatsumi_sanctuary_t1` → 同名 layout | 下界 | `gensokyou:watatsumi_sanctuary` ×1；`gensokyou:ritual_stone_1` ×2；`minecraft:dark_prismarine` ×1；`minecraft:sea_lantern` ×1；`minecraft:waxed_oxidized_copper` ×1；`minecraft:chain` ×1；`gensokyou:spirit_iron` ×2 |
| `gensokyou:watatsumi_circle` T2 | `3x3:watatsumi_sanctuary_t2.json` | `watatsumi_sanctuary_t2` → 同名 layout | 末地 | `gensokyou:watatsumi_sanctuary_t1` ×1；`gensokyou:ritual_stone_2` ×2；`minecraft:quartz_block` ×1；`minecraft:gold_block` ×1；`minecraft:sea_lantern` ×1；`minecraft:waxed_copper_block` ×1；`gensokyou:star_silver` ×1；`gensokyou:refined_cinnabar` ×1 |
| `gensokyou:wujinzang_circle` T0 | `legacy-structure:wujinzang_circle.json` | 待独立设计；layout `wujinzang_vault` 已登记 | 初始 | 后续配方设计确认 |
| `gensokyou:wujinzang_circle` T1 | `legacy-structure:wujinzang_circle.json` | 待独立设计；layout `wujinzang_vault_t1` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:wujinzang_circle` T2 | `legacy-structure:wujinzang_circle.json` | 待独立设计；layout `wujinzang_vault_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:wujinzang_circle` T3 | `legacy-structure:wujinzang_circle.json` | 待独立设计；layout `wujinzang_vault_t3` 已登记 | 幻想乡 | 后续配方设计确认 |
| `gensokyou:wujinzang_circle` T4 | `legacy-structure:wujinzang_circle.json` | 待独立设计；layout `wujinzang_vault_t4` 已登记 | 超人类 4 | 后续配方设计确认 |
| `gensokyou:wujinzang_circle` T5 | `legacy-structure:wujinzang_circle.json` | 待独立设计；layout `wujinzang_vault_t5` 已登记 | 超人类 5 | 后续配方设计确认 |
| `gensokyou:yumewatari_circle` T0 | `legacy-structure:yumewatari_circle.json` | 待独立设计；layout `yumewatari_circle` 已登记 | 初始 | 后续配方设计确认 |
| `gensokyou:yumewatari_circle` T1 | `legacy-structure:yumewatari_circle.json` | 待独立设计；layout `yumewatari_circle_t1` 已登记 | 下界 | 后续配方设计确认 |
| `gensokyou:yumewatari_circle` T2 | `legacy-structure:yumewatari_circle.json` | 待独立设计；layout `yumewatari_circle_t2` 已登记 | 末地 | 后续配方设计确认 |
| `gensokyou:zaohua_circle` T0 | `3x3:zaohua_orrery.json` | `zaohua_orrery` → 同名 layout | 初始 | `gensokyou:ritual_core` ×1；`gensokyou:ritual_stone_0` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:deepslate_bricks` ×1；`minecraft:chiseled_stone_bricks` ×1；`minecraft:lantern` ×1；`minecraft:copper_block` ×1 |
| `gensokyou:zaohua_circle` T1 | `3x3:zaohua_orrery_t1.json` | `zaohua_orrery_t1` → 同名 layout | 下界 | `gensokyou:zaohua_orrery` ×1；`gensokyou:ritual_stone_1` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:quartz_block` ×1；`minecraft:sea_lantern` ×1；`gensokyou:spirit_iron` ×2 |
| `gensokyou:zaohua_circle` T2 | `3x3:zaohua_orrery_t2.json` | `zaohua_orrery_t2` → 同名 layout | 末地 | `gensokyou:zaohua_orrery_t1` ×1；`gensokyou:ritual_stone_2` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:purpur_block` ×1；`minecraft:end_stone_bricks` ×1；`minecraft:amethyst_block` ×1；`gensokyou:refined_cinnabar` ×1 |
| `gensokyou:zaohua_circle` T3 | `3x3:zaohua_orrery_t3.json` | `zaohua_orrery_t3` → 同名 layout | 幻想乡 | `gensokyou:zaohua_orrery_t2` ×1；`gensokyou:ritual_stone_3` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:obsidian` ×1；`minecraft:gold_block` ×1；`gensokyou:star_silver` ×1；`gensokyou:broken_spell_card_star` ×1 |
| `gensokyou:zaohua_circle` T4 | `3x3:zaohua_orrery_t4.json` | `zaohua_orrery_t4` → 同名 layout | 超人类 4 | `gensokyou:zaohua_orrery_t3` ×1；`gensokyou:ritual_stone_4` ×2；`gensokyou:ritual_pedestal` ×2；`minecraft:cherry_log` ×1；`gensokyou:star_silver` ×1；`gensokyou:spellcard_star` ×1；`gensokyou:magic_wood` ×1 |
| `gensokyou:zaohua_circle` T5 | `3x3:zaohua_orrery_t5.json` | `zaohua_orrery_t5` → 同名 layout | 超人类 5 | `gensokyou:zaohua_orrery_t4` ×1；`gensokyou:ritual_stone_5` ×2；`gensokyou:ritual_pedestal` ×2；`gensokyou:eternal_wood` ×1；`gensokyou:spellcard_star` ×1；`gensokyou:dragon_scale` ×1；`gensokyou:tide_crystal` ×1 |
