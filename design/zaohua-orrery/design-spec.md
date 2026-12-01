# 源初造化之仪（`gensokyou:zaohua_circle`）0~5 阶模型仪式设计交接单

> 对应规范：`model-ritual-design`；共享图集：`zaohua_atlas.png`（256×256）；模型格式：Blockbench `free`（连续多边形 `mesh` + 旋转 `cube`）；坐标系：16 模型单位 = 1 格，锚点 `(0, 0, 0)` 位于放置格底面中心，**正面朝南（+Z）**。

---

## 1. 原仪式功能、阶级与供位核对（依据 `zaohua_circle.json` & `ZaohuaCraftingBehavior.java`）

- **仪式定位**：**0~5 阶**（`tiers: [0, 1, 2, 3, 4, 5]`）非开关激活型核心无序合成仪式（`toggleable: false`，由 GUI 按钮「开始合成」或核心红石上升沿经 `ZaohuaCraftingService.trigger` 启动）。
  - 执行序列：锁定最大匹配配方（`match: "max"`，余料保留）→ 先聚灵（受灵汇主干，未启动不缓存灵力）→ 足额后扣料 → 约 5 秒原料离台螺旋上升汇聚（`ZAOHUA_ORBIT_HEIGHT = 2.0`，核心正上方汇聚烟花爆炸后产物受重力落地）。
  - 接入仅替换结构表示，不改动 `ZaohuaCraftingBehavior` / `ZaohuaCraftingService` / `ZaohuaFlightItem` 行为、配方与特效逻辑。
- **祭品台数量核实（严格一致：`8 + 8N`）**：经核查 `data/gensokyou/rituals/zaohua_circle.json`：
  - **0 阶**：**8 座**（`slot_0..7`）
  - **1 阶**：**16 座**（`slot_0..15`）
  - **2 阶**：**24 座**（`slot_0..23`）
  - **3 阶**：**32 座**（`slot_0..31`）
  - **4 阶**：**40 座**（`slot_0..39`）
  - **5 阶**：**48 座**（`slot_0..47`）
- **槽位分布与规范序**：每环 8 座，偶数环偏置 22.5°、奇数环偏置 16°/74° 交错排布，**四条主轴星道（±X / ±Z）完全避让供台**；环内按稳定 `(z, x)` 顺序编号，全部 `slot_i` 均已通过导出器 `--dry-run` 校验，**独占独立方块格、不占锚点、相邻无体素冲突**（详见 `slot_map.png`）。
- **占位假物规范**：所有预览占位晶核/灵锭均以 `preview_item_*` 命名，挂于 root 直属 `slot_i` 骨骼下，运行时导出器自动剔除。

---

## 2. 0~5 阶形体包络、尺寸与交互动线总表

| 阶次 | 名称与造型原型 | 源资产 `.bbmodel` | 实际静态包络（宽×深×高，格） | 必要净空（格） | 祭品台数 | 玩家动线与天窗说明 |
|---|---|---|---|---|---|---|
| **0 阶** | **源初刻石星盘**（八边深板岩星盘 + 正南石阶 + 西北青铜测星弧 + 东北暖灯柱 + 8 座铜沿石柱供台） | `zaohua_tier_0.bbmodel` | `5.19 × 5.66 × 2.94` | `6 × 7 × 4` | **8** (`slot_0..7`) | 正南缓坡步入，环台一圈即可触及全部 8 座供台；中央完全敞开。 |
| **1 阶** | **二重炼成浑天坛**（十二边白石英+深板岩双阶星坛 + 四向星道 + 西北带箍紫晶日晷塔 + 东南测星弧 + 双环 16 台） | `zaohua_tier_1.bbmodel` | `8.38 × 8.38 × 4.94` | `9 × 9 × 6` | **16** (`slot_0..15`) | 四向石英斜坡星道直通核心，两环供台间留 ~1.0 格环形步道，步行存取无阻碍。 |
| **2 阶** | **紫晶三环星象台**（十二边三阶紫珀末地石星象台 + 正南紫金双柱天门 + 西南-东北对角紫金飞拱 + 双尖塔 + 三环 24 台） | `zaohua_tier_2.bbmodel` | `11.38 × 11.39 × 6.88` | `12 × 12 × 8` | **24** (`slot_0..23`) | 穿过正南门阙沿星道直入；对角飞拱顶部留 4 格通透天窗，绝不遮挡飞行汇聚。 |
| **3 阶** | **四重奥术创世浑天阁**（十六边四环黑曜紫珀圣坛 + 三足斜倾星枢尖塔 + 三道扎根星银飞拱 + 悬空金冕 + 四环 32 台） | `zaohua_tier_3.bbmodel` | `14.38 × 14.39 × 9.69` | `15 × 15 × 11` | **32** (`slot_0..31`) | 四向星道贯穿四环阶梯；飞拱稳扎台基，顶部金冕直径 ~4.5 格完全中空。 |
| **4 阶** | **五环太初星穹圣殿**（十六边五环创世广场 + 外环断续柱廊 + 正南重檐双阙天门 + 东侧常世樱木灵树 + 四道鎏金天弧 + 五环 40 台） | `zaohua_tier_4.bbmodel` | `17.38 × 17.39 × 11.81` | `18 × 18 × 13` | **40** (`slot_0..39`) | 常世樱木花冠高悬不挡路，四向星道与五环步道畅通；天顶黄道星轮宽 ~5.5 格中空。 |
| **5 阶** | **源初造化万象天仪**（二十边形六环虚空星海圣殿 + 五枢斜倾通天星塔 + 巨型常世樱木神树 + 六道紫金苍穹肋拱 + 双层反向黄道星穹 + 六环 48 台） | `zaohua_tier_5.bbmodel` | `20.12 × 20.59 × 14.59` | `21 × 21 × 16` | **48** (`slot_0..47`) | 严合 T5 建议占地（~20×20 格）；核心正上方 7 格宽苍穹天窗完全通透，供原料螺旋升空与烟花绽放。 |

---

## 3. 静态主体、动画装饰、碰撞与点击区域分离规格

1. **静态主体（`static_body` + `pedestal_body_*`）**：各环阶梯星盘、四向星道缓坡、中央核心基座、供台柱身、天门柱基、尖塔底座与拱脚石墩。
2. **动画装饰（均为 root 直属骨骼，不生成实体碰撞）**：
   - T0：`t0_core_crystal`、`t0_copper_ring`、`t0_lantern_swing`、`slot_0..7`
   - T1：`t1_core_crystal`、`t1_ring_inner/outer`、`t1_se_lantern`、`slot_0..15`
   - T2：`t2_core_crystal`、`t2_ring_inner/outer`、`t2_gate_chime`、`slot_0..23`
   - T3：`t3_core_crystal`、`t3_ring_a/b`、`t3_sky_crown`、`t3_gate_lan_l/r`、`slot_0..31`
   - T4：`t4_core_crystal`、`t4_ring_a/b`、`t4_zodiac_wheel`、`t4_gate_bell`、`slot_0..39`
   - T5：`t5_core_crystal`、`t5_inner/mid_armillary`、`t5_grand_zodiac_outer/inner`、`t5_gate_bell`、`t5_gate_lan_l/r`、`slot_0..47`
3. **行走碰撞与高空装饰分离**：飞拱（`*_arch*`）、星塔上半段（`*_crown*`）、屋檐（`*_roof*` / `*_eave*`）、花冠（`*_canopy*` / `*_bloom*`）与悬链（`*_rope*`）均按导出器关键字豁免实心墙碰撞；星盘台面、四向星道与供台底座自动生成可达行走/点击代理。
4. **交互与自动化端点**：全部 `slot_0..N-1` 映射到真实祭品台（右键存取、漏斗/管线兼容）；点击核心基座或主体打开原 `RitualCoreMenu`（含「开始合成」按钮与灵力核心槽）；核心方块保持红石上升沿触发。

---

## 4. 无缝 `idle` 动画与几何评估（经 `export_runtime.py --dry-run` 实测）

| 阶次 | 周期 | 静态面 | 动态面 | 总面数 | 代理格数 | 净空格数 | 动画摘要 |
|---|---|---|---|---|---|---|---|
| **0 阶** | `6.0 s` | 522 | 128 | **650** | 60 | 115 | 紫晶棱柱浮沉自转、暖铜刻度环反转、铁链提灯轻摆、`slot_0..7` 浮沉自转 |
| **1 阶** | `8.0 s` | 1166 | 248 | **1414** | 109 | 377 | 双锥紫晶核自转、双道鎏金/暖铜浑天环反向公转、海晶灯轻摆、`slot_0..15` |
| **2 阶** | `10.0 s` | 2436 | 284 | **2720** | 214 | 971 | 紫晶星核与四碎晶自转、紫金双轴浑天环反转、天门紫晶风铃轻摆、`slot_0..23` |
| **3 阶** | `12.0 s` | 3332 | 476 | **3808** | 303 | 2172 | 核心三轴星仪、高空鎏金星冕自转、天门双灯反相轻摆、`slot_0..31` |
| **4 阶** | `14.0 s` | 4537 | 488 | **5025** | 447 | 3821 | 核心星仪、天顶黄道十二宫星轮自转、天门大铃轻摆、`slot_0..39` |
| **5 阶** | `16.0 s` | 5473 | 728 | **6201** | 565 | 6519 | 核心双轨星仪、高空双层黄道星穹反向公转、天门星钟与双灯轻摆、`slot_0..47` |

---

## 5. 0~5 阶生存无序合成配方（`recipes.json`，每阶 9 格）

| 阶次 | layout ID | 无序配料（工作台 9 格） |
|---|---|---|
| **0 阶** | `gensokyou:zaohua_orrery` | `ritual_core` ×1 + `ritual_stone_0` ×2 + `ritual_pedestal` ×2 + `minecraft:deepslate_bricks` ×1 + `minecraft:chiseled_stone_bricks` ×1 + `minecraft:lantern` ×1 + `minecraft:copper_block` ×1 |
| **1 阶** | `gensokyou:zaohua_orrery_t1` | `zaohua_orrery` ×1 + `ritual_stone_1` ×2 + `ritual_pedestal` ×2 + `minecraft:quartz_block` ×1 + `minecraft:sea_lantern` ×1 + `gensokyou:spirit_iron` ×2 |
| **2 阶** | `gensokyou:zaohua_orrery_t2` | `zaohua_orrery_t1` ×1 + `ritual_stone_2` ×2 + `ritual_pedestal` ×2 + `minecraft:purpur_block` ×1 + `minecraft:end_stone_bricks` ×1 + `minecraft:amethyst_block` ×1 + `gensokyou:refined_cinnabar` ×1 |
| **3 阶** | `gensokyou:zaohua_orrery_t3` | `zaohua_orrery_t2` ×1 + `ritual_stone_3` ×2 + `ritual_pedestal` ×2 + `minecraft:obsidian` ×1 + `minecraft:gold_block` ×1 + `gensokyou:star_silver` ×1 + `gensokyou:broken_spell_card_star` ×1 |
| **4 阶** | `gensokyou:zaohua_orrery_t4` | `zaohua_orrery_t3` ×1 + `ritual_stone_4` ×2 + `ritual_pedestal` ×2 + `minecraft:cherry_log` ×1 + `gensokyou:star_silver` ×1 + `gensokyou:spellcard_star` ×1 + `gensokyou:magic_wood` ×1 |
| **5 阶** | `gensokyou:zaohua_orrery_t5` | `zaohua_orrery_t4` ×1 + `ritual_stone_5` ×2 + `ritual_pedestal` ×2 + `gensokyou:eternal_wood` ×1 + `gensokyou:spellcard_star` ×1 + `gensokyou:dragon_scale` ×1 + `gensokyou:tide_crystal` ×1 |
