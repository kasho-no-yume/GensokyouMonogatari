# 仪式合成材料获取审计

由 `python tools/audit_ritual_crafting_sources.py --write` 生成。
以当前配方、产出池和信物条件逐阶段求解，全部 **61 个 0～2 阶仪式物品**均可达。
本表核对物品获取依赖；灵力数值、战斗难度与耗时按玩法规则另行结算。

原版材料阶段登记见 `tools/data/ritual_crafting_sources.json`；配方规范见[制定规范](ritual-crafting-guidelines.md)。

| 幻想乡材料 | 最早阶段 | 已走通的来源 | 直接前提 |
|---|---:|---|---|
| `gensokyou:cinnabar` | 0 | `ritual_loot/oyamatsumi_circle/gensokyou_low` | `layout:gensokyou:oyamatsumi_shrine`, `minecraft:iron_pickaxe`, `gensokyou:guide_book`, `ritual-power` |
| `gensokyou:fairy_nectar` | 1 | `ritual_recipes/hyakki_boss_big_fairy/reward` | `layout:gensokyou:hyakki_yagyo`, `ritual-power`, `gensokyou:guide_book`, `gensokyou:ritual_stone_1`, `gensokyou:refined_cinnabar`, `gensokyou:ppoint` |
| `gensokyou:gentian` | 0 | `loot_table/blocks/gentian_crop` | `gensokyou:gentian_seeds` |
| `gensokyou:gentian_seeds` | 0 | `ritual_loot/kaya_no_hime_circle/gensokyou_low` | `layout:gensokyou:kayanohime_arbor`, `minecraft:iron_hoe`, `gensokyou:guide_book`, `ritual-power` |
| `gensokyou:guide_book` | 0 | `recipe/memory_pages_to_guide_book` | `gensokyou:memory_fragment` |
| `gensokyou:higanbana` | 0 | `loot_table/blocks/higanbana_crop` | `gensokyou:higanbana_seeds` |
| `gensokyou:higanbana_seeds` | 0 | `ritual_loot/kaya_no_hime_circle/gensokyou_low` | `layout:gensokyou:kayanohime_arbor`, `minecraft:iron_hoe`, `gensokyou:guide_book`, `ritual-power` |
| `gensokyou:magic_wood` | 0 | `ritual_loot/kukunochi_circle/gensokyou_low` | `layout:gensokyou:kukunochi_grove`, `minecraft:iron_axe`, `gensokyou:guide_book`, `ritual-power` |
| `gensokyou:memory_fragment` | 0 | `loot_table/entities/fairy` | 主世界妖精掉落 |
| `gensokyou:mermaid_scale` | 1 | `ritual_special/watatsumi_special/gensokyou_low` | `layout:gensokyou:watatsumi_sanctuary_t1`, `minecraft:fishing_rod`, `gensokyou:guide_book`, `ritual-power` |
| `gensokyou:porcelain` | 1 | `ritual_smelt_recipes/gensokyou:kanayamahiko_porcelain` | `layout:gensokyou:kanayamahiko_forge`, `gensokyou:porcelain_clay`, `gensokyou:spirit_charcoal`, `ritual-power` |
| `gensokyou:porcelain_clay` | 0 | `ritual_loot/haniyasu_circle/gensokyou_low` | `layout:gensokyou:haniyasu_kiln`, `minecraft:iron_shovel`, `gensokyou:guide_book`, `ritual-power` |
| `gensokyou:ppoint` | 0 | `loot_table/entities/fairy` | 主世界妖精掉落 |
| `gensokyou:refined_cinnabar` | 1 | `ritual_smelt_recipes/gensokyou:kanayamahiko_cinnabar` | `layout:gensokyou:kanayamahiko_forge`, `gensokyou:cinnabar`, `gensokyou:spirit_charcoal`, `ritual-power` |
| `gensokyou:ritual_core` | 0 | `recipe/ritual_core` | `tag:gensokyou:ritual_stones`, `gensokyou:ppoint`, `minecraft:diamond` |
| `gensokyou:ritual_crafting_workbench` | 0 | `recipe/ritual_crafting_workbench` | `gensokyou:ritual_stone_0`, `gensokyou:ppoint`, `minecraft:crafting_table`, `tag:minecraft:planks` |
| `gensokyou:ritual_pedestal` | 0 | `recipe/ritual_pedestal` | `minecraft:smooth_stone`, `gensokyou:ritual_stone_0`, `gensokyou:ppoint` |
| `gensokyou:ritual_stone_0` | 0 | `recipe/ritual_stone` | `minecraft:stone`, `gensokyou:ppoint` |
| `gensokyou:ritual_stone_1` | 1 | `ritual_recipes/zaohua_stone_t1` | `layout:gensokyou:zaohua_orrery`, `ritual-power`, `minecraft:diamond`, `gensokyou:ritual_stone_0`, `gensokyou:magic_wood`, `minecraft:blackstone` |
| `gensokyou:ritual_stone_2` | 2 | `ritual_recipes/zaohua_stone_t2` | `layout:gensokyou:zaohua_orrery_t1`, `ritual-power`, `gensokyou:ritual_stone_1`, `gensokyou:spirit_iron`, `gensokyou:star_silver`, `gensokyou:tide_crystal`, `gensokyou:spirit_herb`, `gensokyou:gentian`, `gensokyou:higanbana`, `minecraft:purpur_block` |
| `gensokyou:ritual_stone_slab_2` | 2 | `recipe/ritual_stone_slab_2` | `gensokyou:ritual_stone_2` |
| `gensokyou:ritual_stone_stairs_0` | 0 | `recipe/ritual_stone_stairs_0` | `gensokyou:ritual_stone_0` |
| `gensokyou:ritual_stone_stairs_1` | 1 | `recipe/ritual_stone_stairs_1` | `gensokyou:ritual_stone_1` |
| `gensokyou:ritual_stone_stairs_2` | 2 | `recipe/ritual_stone_stairs_2` | `gensokyou:ritual_stone_2` |
| `gensokyou:sacred_wood` | 0 | `ritual_loot/kukunochi_circle/gensokyou_low` | `layout:gensokyou:kukunochi_grove`, `minecraft:iron_axe`, `gensokyou:guide_book`, `ritual-power` |
| `gensokyou:spirit_charcoal` | 1 | `ritual_recipes/zaohua_spirit_charcoal` | `layout:gensokyou:zaohua_orrery_t1`, `ritual-power`, `minecraft:charcoal`, `gensokyou:sacred_wood` |
| `gensokyou:spirit_herb` | 0 | `loot_table/blocks/spirit_herb_crop` | `gensokyou:spirit_herb_seeds` |
| `gensokyou:spirit_herb_seeds` | 0 | `ritual_loot/kaya_no_hime_circle/gensokyou_low` | `layout:gensokyou:kayanohime_arbor`, `minecraft:iron_hoe`, `gensokyou:guide_book`, `ritual-power` |
| `gensokyou:spirit_iron` | 1 | `ritual_smelt_recipes/gensokyou:kanayamahiko_spirit_iron` | `layout:gensokyou:kanayamahiko_forge`, `gensokyou:spirit_iron_ore`, `gensokyou:spirit_charcoal`, `ritual-power` |
| `gensokyou:spirit_iron_ore` | 0 | `ritual_loot/oyamatsumi_circle/gensokyou_low` | `layout:gensokyou:oyamatsumi_shrine`, `minecraft:iron_pickaxe`, `gensokyou:guide_book`, `ritual-power` |
| `gensokyou:spirit_soil` | 0 | `ritual_loot/haniyasu_circle/gensokyou_low` | `layout:gensokyou:haniyasu_kiln`, `minecraft:iron_shovel`, `gensokyou:guide_book`, `ritual-power` |
| `gensokyou:star_silver` | 1 | `ritual_smelt_recipes/gensokyou:kanayamahiko_star_silver` | `layout:gensokyou:kanayamahiko_forge`, `gensokyou:star_silver_ore`, `gensokyou:spirit_charcoal`, `ritual-power` |
| `gensokyou:star_silver_ore` | 1 | `ritual_loot/oyamatsumi_circle/gensokyou_high` | `layout:gensokyou:oyamatsumi_shrine`, `minecraft:iron_pickaxe`, `gensokyou:fairy_nectar`, `ritual-power` |
| `gensokyou:talisman_paper` | 1 | `ritual_recipes/zaohua_talisman_paper` | `layout:gensokyou:zaohua_orrery_t1`, `ritual-power`, `gensokyou:sacred_wood`, `gensokyou:spirit_herb` |
| `gensokyou:tide_crystal` | 1 | `ritual_special/watatsumi_special/gensokyou_high` | `layout:gensokyou:watatsumi_sanctuary_t1`, `minecraft:fishing_rod`, `gensokyou:fairy_nectar`, `ritual-power` |

高阶：7 条既有配方沿用主题材料并标记待复核，另外 24 个高阶保持待设计。
