# 埴山姬神之壤（`gensokyou:haniyasu_circle`）0~2 阶模型仪式设计交接单

> 对应规范：`model-ritual-design`；共享图集：`haniyasu_atlas.png`（256×256）；模型格式：Blockbench `free`（连续多边形 `mesh` + 旋转 `cube`）；坐标系：16 模型单位 = 1 格，锚点 `(0, 0, 0)` 位于放置格底面中心，**正面朝南（+Z）**。

---

## 1. 原仪式功能、阶级与供位核对（依据 `haniyasu_circle.json` & `HaniyasuBehavior.java`）

- **仪式定位**：**0~2 阶**（`tiers: [0, 1, 2]`）可开关（`toggleable: true`）工具献祭资源仪式（土与陶之神・泥土/陶土/砂砾类基础土域产出）。
  - 消耗祭品台上的铲子（`#minecraft:shovels`）与灵力（`BASE_SP_COST × 4^L`），按工具材质与不消耗信物结算并自核心上方空投产物；接入仅替换结构表示，不改动既有 `HaniyasuBehavior` / `ToolSacrificeBehavior` 经济数值与光柱逻辑。
- **祭品台数量核实（严格一致）**：经核查 `data/gensokyou/rituals/haniyasu_circle.json`：
  - **0 阶**：**4 座**（`['P', 0, 0, 2]` 四重展开）→ `slot_0` ~ `slot_3`
  - **1 阶**：**8 座**（新增 `['P', 0, -1, 3]`，分上下两层台阶）→ `slot_0` ~ `slot_7`
  - **2 阶**：**12 座**（新增 `['P', 4, -4, 4]`，分三层梯田）→ `slot_0` ~ `slot_11`
- **规范槽序映射（严格遵循原阵 `(y, z, x)` 排序）**：
  - **0 阶（4 座）**：`slot_0` 北、`slot_1` 西、`slot_2` 东、`slot_3` 南
  - **1 阶（8 座）**：先下层外环 4 座（`slot_0` 外北、`slot_1` 外西、`slot_2` 外东、`slot_3` 外南），再上层内环 4 座（`slot_4` 内北、`slot_5` 内西、`slot_6` 内东、`slot_7` 内南）
  - **2 阶（12 座）**：先最下层外四角（`slot_0` 外西北、`slot_1` 外东北、`slot_2` 外西南、`slot_3` 外东南），再中层正四方（`slot_4` 中北、`slot_5` 中西、`slot_6` 中东、`slot_7` 中南），再顶层内四方（`slot_8` 内北、`slot_9` 内西、`slot_10` 内东、`slot_11` 内南）
- **占位假物规范**：所有预览铲子与琥珀信物均以 `preview_item_*` 命名，位于 root 直属 `slot_i` 骨骼下，运行时导出器剔除并由真实 `ItemStack` 替代。

---

## 2. 0~2 阶形体包络、尺寸与交互动线总表

| 阶次 | 名称与造型原型 | 源资产 `.bbmodel` | 实际静态包络（宽×深×高，格） | 动画最大包络（格） | 必要净空（格） | 祭品台数 | 玩家动线与交互说明 |
|---|---|---|---|---|---|---|---|
| **0 阶** | **陶瓮露窑坛**（八边夯土台基 + 正南红陶缓坡 + 西北穹顶土窑与火膛烟囱 + 东北木架青瓷/朱釉陶瓮与吊灯 + 4 座泥砖陶台） | `haniyasu_tier_0.bbmodel` | `4.19 × 4.55 × 2.44` | `4.59 × 4.95 × 3.04` | `5 × 5 × 4` | **4** (`slot_0..3`) | 正南红陶缓坡直通台面，四周环行顺手放置铲子与信物，中央拉坯灵轮上方完全敞开。 |
| **1 阶** | **登窑梯田陶坊**（双层十二边/八边梯田台基 + 南/东缓坡 + 西北双室阶梯登窑与红陶烟拱 + 东北瓦檐陶棚与双吊灯 + 8 座双层陶台） | `haniyasu_tier_1.bbmodel` | `7.34 × 7.38 × 4.44` | `7.74 × 7.78 × 5.04` | `8 × 8 × 6` | **8** (`slot_0..7`) | 呼应原阵高低双层台位，南向两段缓坡连通上下梯田，8 座陶台均无遮挡，中央天窗敞开。 |
| **2 阶** | **埴山姬大登窑神殿**（三层十六边/十二边/八边大梯田 + 四向土坡 + 正南陶瓦门坊 + 西北三室皇家登窑与大红陶飞拱 + 东北青瓷澄泥塔楼 + 12 座三层陶台） | `haniyasu_tier_2.bbmodel` | `11.31 × 11.31 × 7.44` | `11.71 × 11.71 × 8.04` | `12 × 12 × 9` | **12** (`slot_0..11`) | 四向缓坡直登各级梯田，正南红陶门坊引流；12 座供台按原阵三层高度分布，步行皆可达。 |

---

## 3. 静态主体、动画装饰、碰撞与点击区域分离规格

1. **静态主体（`static_body` + `pedestal_body_*`）**：梯田台基、中央拉坯盘、缓坡通道、登窑窑室与烟囱、红陶飞拱、陶棚/澄泥塔楼、固定陶瓮与门坊。
2. **动画装饰（不默认建碰撞/代理 BE）**：
   - T0：`t0_clay_core`、`t0_lantern_swing`、`slot_0..3`
   - T1：`t1_clay_core`、`t1_tablet_orbit`、`t1_lantern_l/r`、`slot_0..7`
   - T2：`t2_clay_core`、`t2_orbit_in/out`、`t2_gate_shide`、`t2_gate_lan_l/r`、`slot_0..11`
3. **行走碰撞**：各级梯田顶面、缓坡、窑室基座与门坊柱基建简化碰撞；高空飞拱、吊灯、纸垂与悬浮公转件不设阻塞碰撞。
4. **实际点击区域与自动化端点**：4/8/12 处供盘分别映射到对应真实祭品台；可达主体点击打开原 `RitualCoreMenu`。
5. **必要净空**：`5×5×4` / `8×8×6` / `12×12×9` 格。

---

## 4. 无缝 `idle` 动画与几何评估

| 阶次 | 周期 | 静态面 | 动态面 | 总面数 | 元件数 | 动画摘要 |
|---|---|---|---|---|---|---|
| **0 阶** | `6.0 s` | 434 | 32 | **466** | 15 mesh / 7 cube | 琥珀陶核缓浮自转、陶棚吊灯轻摆、`slot_0..3` 缓浮自转 |
| **1 阶** | `8.0 s` | 813 | 74 | **887** | 25 mesh / 15 cube | 陶核自转、4 枚釉陶简反向公转、双吊灯错峰轻摆、`slot_0..7` 缓浮自转 |
| **2 阶** | `12.0 s` | 1277 | 178 | **1455** | 40 mesh / 24 cube | 陶核自转、内外双轨公转环、门坊纸垂与双吊灯轻摆、`slot_0..11` 缓浮自转 |

---

## 5. 0~2 阶生存无序合成配方（`recipes.json`，≤ 9 格）

| 阶次 | layout ID | 无序配料（9 格） |
|---|---|---|
| **0 阶** | `gensokyou:haniyasu_kiln` | `ritual_core` ×1 + `ritual_stone_0` ×2 + `ritual_pedestal` ×2 + `minecraft:mud_bricks` ×2 + `minecraft:clay` ×1 + `minecraft:lantern` ×1 |
| **1 阶** | `gensokyou:haniyasu_kiln_t1` | `haniyasu_kiln` ×1 + `ritual_stone_1` ×2 + `ritual_pedestal` ×2 + `minecraft:terracotta` ×1 + `minecraft:packed_mud` ×1 + `gensokyou:spirit_iron` ×2 |
| **2 阶** | `gensokyou:haniyasu_kiln_t2` | `haniyasu_kiln_t1` ×1 + `ritual_stone_2` ×2 + `ritual_pedestal` ×2 + `minecraft:dripstone_block` ×1 + `minecraft:calcite` ×1 + `gensokyou:star_silver` ×1 + `gensokyou:refined_cinnabar` ×1 |
