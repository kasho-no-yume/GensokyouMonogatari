# 镇魂返照之仪（`chinkon_hanshou_circle`）1~5 阶模型仪式设计交接单

> 对应规范：`model-ritual-design`；共享图集：`chinkon_hanshou_atlas.png`（256×256）；坐标系：16 模型单位 = 1 格，锚点 `(0, 0, 0)` 位于放置格底面中心，**正面朝南（+Z）**。

---

## 1. 功能与交互确认（依据 `ChinkonHanshouBehavior.java`）

- **仪式定位**：1~5 阶激活型一次性仪式，消耗灵力将祭品台上的「强敌残魂典籍」（`gensokyou:boss_residual_codex`）炼回碎符卡星与该 BOSS 主题信物。
- **阶级门槛**：仪式阶次须 ≥ 残魂典籍寄宿 BOSS 的品阶（1~5 阶分别解锁对应品阶 BOSS）。
- **祭品台数量与用途**：每阶固定 **4 个祭品台**（连续定位骨骼 `slot_0` ~ `slot_3`），各可摆 1 册残魂典籍；点供盘存取物品，点主体/中央魂籍案打开仪式核心面板。
- **占位假物规范**：所有供盘预览典籍均以 `preview_item_*` 命名，空台图隐藏，`export_runtime.py` 导出时自动剔除，游戏内由真实 `ItemStack` 替代。

---

## 2. 1~5 阶形体包络、定位与可通行性总表

| 阶次 | 名称与造型原型 | 源资产 `.bbmodel` | 实际静态包络（宽×深×高，格） | 动画最大包络（格） | 必要净空（格） | `slot_0`~`slot_3` 坐标（模型单位，Y 为展示中心） | 玩家可穿行与操作点说明 |
|---|---|---|---|---|---|---|---|
| **1 阶** | **返照铜镜碑**（八角台 + 返照古镜 + 悬卷魂籍） | `chinkon_hanshou_monument.bbmodel` | `3.0 × 3.0 × 4.5` | `3.2 × 3.2 × 4.7` | `3 × 3 × 5` | `(-16,19.6,16)`, `(16,19.6,16)`, `(16,19.6,-16)`, `(-16,19.6,-16)` | 绕台一周可触及四角供盘；正面（+Z）石阶对准碑身与展卷魂籍点开核心。已修复八角台基与镜面共面深度冲突。 |
| **2 阶** | **四方魂辇龛**（四柱重檐紫瓦神舆 + 倒悬青铜镇魂大钟） | `chinkon_tier_2.bbmodel` | `5.5 × 5.5 × 7.5` | `5.7 × 5.7 × 7.7` | `6 × 6 × 8` | `(-28,21.5,28)`, `(28,21.5,28)`, `(28,21.5,-28)`, `(-28,21.5,-28)` | **底层四面敞开可穿行**（净高 3.8 格）；四角露天供盘位于柱外齐腰高度（~1.3 格），中央悬卷魂籍为点主体核心。 |
| **3 阶** | **八极锁魂塔**（四裂柱悬空浮屠 + 双反向浑天环） | `chinkon_tier_3.bbmodel` | `8.5 × 8.5 × 12.5` | `8.7 × 8.7 × 12.7` | `9 × 9 × 13` | `(-38,23.5,38)`, `(38,23.5,38)`, `(38,23.5,-38)`, `(-38,23.5,-38)` | 底层八角回廊宽阔可走；南向（+Z）石阶直通中庭魂籍案；四角供坛独立设于回廊翼台，完全不被塔柱遮挡。 |
| **4 阶** | **幽冥双阙星仪**（东西双阙门楼 + 巨型悬空双轴返照星仪） | `chinkon_tier_4.bbmodel` | `11.0 × 10.0 × 18.5` | `11.5 × 10.5 × 18.8` | `12 × 11 × 19` | `(-34,24.0,44)`, `(34,24.0,44)`, `(42,24.0,-28)`, `(-42,24.0,-28)` | **中央南北神道（宽 3.4 格）完全可穿行**；4 座供盘分列神道两侧齐腰高度（~1.5 格），中庭正中展卷魂籍为点主体核心。 |
| **5 阶** | **诸神返照大结界殿**（星海镜面广场 + 四方石桥 + 断环石廊 + 10 格通天返照星镜） | `chinkon_tier_5.bbmodel` | `14.5 × 14.5 × 28.5` | `15.2 × 15.2 × 29.0` | `16 × 16 × 30` | `(-42,28.8,42)`, `(42,28.8,42)`, `(42,28.8,-42)`, `(-42,28.8,-42)` | **四方朱栏石桥直通中央岛台（完全步行，无需飞行）**；4 座礼器供坛环绕中庭，岛心大型展卷魂籍为点主体核心。 |

> **供品展示朝向**：所有 `slot_0` ~ `slot_3` 静止姿态朝南（+Z），在 `idle` 动画中绕 Y 轴平缓 360° 自转并上下轻浮（±0.09~0.10 格），放上典籍后距青铜爪盘边沿保留 ≥ 3 像素净空，无穿模。

---

## 3. 视图清单与操作可读性核验

每阶均已生成 5 合 1 核验图（正视图 +Z / 侧视图 +X / 俯视图 / 玩家平视空台 / 玩家平视满台放典籍），外加 1~5 阶真实 1:1 比例同框图：

- 1~5 阶同框陈列模型：`chinkon_all_tiers_lineup.bbmodel` / 预览图：`preview_all_tiers_lineup.png`
- 1 阶：`chinkon_hanshou_monument.bbmodel` / `preview_4view.png`
- 2 阶：`chinkon_tier_2.bbmodel` / `preview_tier_2.png`
- 3 阶：`chinkon_tier_3.bbmodel` / `preview_tier_3.png`
- 4 阶：`chinkon_tier_4.bbmodel` / `preview_tier_4.png`
- 5 阶：`chinkon_tier_5.bbmodel` / `preview_tier_5.png`

---

## 4. 无缝 `idle` 动画规格

所有阶次动画首尾关键帧（`t = 0` 与 `t = length`）完全重合（或整圈 ±360° 线性循环），满台时供盘物品与青铜爪/锁链均无穿模：

| 阶次 | 循环时长 | 驱动骨骼与动作 | 静止姿态（`t = 0`） |
|---|---|---|---|
| **1 阶** | `6.0 s` | `bound_tome`（Y 浮沉 +2.0）；`stardust_ring`（Y 360°）；`slot_0..3`（Y +1.4 + Y 360°）；`cold_flame_0..3`（呼吸缩放）；`banner_sway_2..3`（Z ±5°） | 魂籍微倾 18° 居中，镜与星屑静置 |
| **2 阶** | `8.0 s` | `t2_soul_bell`（Z ±3.5° 缓摆）；`t2_bound_tome`（Y +2.5）；`slot_0..3`（Y +1.6 + Y 360°）；`t2_banner_*`（Z ±4.5°） | 镇魂大钟垂直悬停，四幡自然下垂 |
| **3 阶** | `10.0 s` | `t3_ring_outer`（Y +360°）；`t3_ring_inner`（Y -360°）；`t3_core_stele`（Y +2.5）；`slot_0..3`（Y +1.6 + Y 360°） | 双环以 22°/-26° 倾角静止，紫晶碑居中 |
| **4 阶** | `12.0 s` | `t4_astro_outer`（Z +360°）；`t4_astro_mid`（Y +360°）；`t4_banner_*`（Z ±4.5°）；`slot_0..3`（Y +1.6 + Y 360°） | 双轴星环对称张开，返照镜正对南向 |
| **5 阶** | `16.0 s` | `t5_star_wheel`（Z +360° 十二星天轮慢转）；`t5_floating_cloister`（Y +360° 断环石廊公转）；`t5_imperial_canopy`（Y +4.0 浮沉）；`slot_0..3`（Y +1.6 + Y 360°） | 十二星天轮竖直正对南向，天盖端正悬顶 |

---

## 5. 1~5 阶生存无序合成配方方案（工作台 ≤ 9 格）

> 遵循规则：1 阶**不使用末地材料**；2~5 阶按原 `chinkon_hanshou_circle.json` 材料进度递增（深板岩/紫水晶/灵魂灯笼 → 哭泣黑曜石 → 紫珀/末地石 → 龙鳞/星银/高阶仪式石）；**不使用廉价替代物**，且任意相邻阶次配方不重方、均需对应阶次仪式石或上一阶碑体进阶。

| 阶次 | 产出 | 无序配料（工作台格数） | 主要取得途径 |
|---|---|---|---|
| **1 阶** | `gensokyou:chinkon_monument`（1 阶） | `gensokyou:ritual_core` ×1 + `gensokyou:ritual_stone_1` ×2 + `gensokyou:ritual_pedestal` ×2 + `minecraft:soul_lantern` ×1 + `minecraft:amethyst_block` ×1 + `minecraft:chain` ×1 + `gensokyou:spirit_iron` ×1（**共 9 格**） | 主世界 + 下界灵魂沙峡谷 + 1 阶仪式进度（**无末地材料**） |
| **2 阶** | `gensokyou:chinkon_monument_t2`（2 阶） | `gensokyou:chinkon_monument`（1 阶）×1 + `gensokyou:ritual_stone_2` ×2 + `minecraft:crying_obsidian` ×2 + `minecraft:soul_lantern` ×1 + `gensokyou:refined_cinnabar` ×2 + `gensokyou:sacred_wood` ×1（**共 9 格**） | 1 阶碑体升级 + 下界猪灵交易/废弃传送门哭泣黑曜石 + 2 阶仪式石 + 炼制辰砂 |
| **3 阶** | `gensokyou:chinkon_monument_t3`（3 阶） | `gensokyou:chinkon_monument_t2`（2 阶）×1 + `gensokyou:ritual_stone_3` ×2 + `minecraft:purpur_block` ×2 + `gensokyou:star_silver` ×2 + `gensokyou:broken_spell_card_star` ×1 + `minecraft:amethyst_block` ×1（**共 9 格**） | 2 阶碑体升级 + 末地城紫珀 + 金山彦命炼制星银 + 碎符卡星 + 3 阶仪式石 |
| **4 阶** | `gensokyou:chinkon_monument_t4`（4 阶） | `gensokyou:chinkon_monument_t3`（3 阶）×1 + `gensokyou:ritual_stone_4` ×2 + `minecraft:end_stone_bricks` ×2 + `gensokyou:star_silver` ×2 + `gensokyou:spellcard_star` ×1 + `gensokyou:magic_wood` ×1（**共 9 格**） | 3 阶碑体升级 + 末地石砖 + 完整符卡星 + 魔法之森魔木 + 4 阶仪式石 |
| **5 阶** | `gensokyou:chinkon_monument_t5`（5 阶） | `gensokyou:chinkon_monument_t4`（4 阶）×1 + `gensokyou:ritual_stone_5` ×2 + `gensokyou:dragon_scale` ×2 + `gensokyou:spellcard_star` ×2 + `gensokyou:eternal_wood` ×1 + `gensokyou:tide_crystal` ×1（**共 9 格**） | 4 阶碑体升级 + 终局龙鳞/潮汐晶/永恒木 + 双符卡星 + 5 阶仪式石 |

---

## 6. 1 阶深度冲突修复说明

- 原 1 阶底面八角台基的 4 块交叉石板同为 `sy = 3.5`（上阶同为 `3.0`），导致顶/底面在 OpenGL 中共面产生深度冲突（z-fighting）；镜面 4 块交叉平板同理。
- 现已在 `build_chinkon.py` 与 `build_chinkon_tiers.py`（`add_octagon_slab` / `add_vertical_mirror_disc`）中对交叉平板做逐片 `-0.08` 厚度阶梯错位，顶底/前后均彻底消除共面冲突。
- 重新执行 `python design/chinkon-monument/export_runtime.py` 即可把修复后的 1 阶模型同步回游戏资源目录。
