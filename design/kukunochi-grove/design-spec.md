# 久久能智神庭（`gensokyou:kukunochi_circle`）0~2 阶模型仪式设计交接单

> 对应规范：`model-ritual-design`；共享图集：`kukunochi_atlas.png`（256×256）；模型格式：Blockbench `free`（连续多边形 `mesh` + 旋转 `cube`）；坐标系：16 模型单位 = 1 格，锚点 `(0, 0, 0)` 位于放置格底面中心，**正面朝南（+Z）**。

---

## 1. 原仪式功能、阶级与供位核对（依据 `kukunochi_circle.json` & `KukunochiBehavior.java`）

- **仪式定位**：**0~2 阶**（`tiers: [0, 1, 2]`）可开关（`toggleable: true`）工具献祭资源仪式（木之祖神・原木/树苗/林木类基础木域产出）。
  - 消耗祭品台上的斧子（`#minecraft:axes`）与灵力（`BASE_SP_COST × 4^L`），按工具材质与不消耗信物结算并自核心上方空投产物；接入仅替换结构表示，不改动 `KukunochiBehavior` 经济数值与光柱逻辑。
- **祭品台数量核实（严格一致）**：经核查 `data/gensokyou/rituals/kukunochi_circle.json`：
  - **0 阶**：**4 座**（`['P', 0, 0, 3]`）→ `slot_0` ~ `slot_3`
  - **1 阶**：**8 座**（新增 `['P', 3, 0, 3]`）→ `slot_0` ~ `slot_7`
  - **2 阶**：**12 座**（新增 `['P', 5, 0, 5]`）→ `slot_0` ~ `slot_11`
- **规范槽序映射（严格遵循原阵 `(y, z, x)` 排序）**：
  - **0 阶（4 座）**：`slot_0` 北、`slot_1` 西、`slot_2` 东、`slot_3` 南
  - **1 阶（8 座）**：`slot_0` 西北、`slot_1` 北、`slot_2` 东北、`slot_3` 西、`slot_4` 东、`slot_5` 西南、`slot_6` 南、`slot_7` 东南
  - **2 阶（12 座）**：`slot_0` 外西北、`slot_1` 外东北、`slot_2` 内西北、`slot_3` 内北、`slot_4` 内东北、`slot_5` 内西、`slot_6` 内东、`slot_7` 内西南、`slot_8` 内南、`slot_9` 内东南、`slot_10` 外西南、`slot_11` 外东南
- **占位假物规范**：所有预览斧子与琥珀树脂信物均以 `preview_item_*` 命名，位于 root 直属 `slot_i` 骨骼下，运行时导出器剔除。

---

## 2. 0~2 阶形体包络、尺寸与交互动线总表

| 阶次 | 名称与造型原型 | 源资产 `.bbmodel` | 实际静态包络（宽×深×高，格） | 动画最大包络（格） | 必要净空（格） | 祭品台数 | 玩家动线与交互说明 |
|---|---|---|---|---|---|---|---|
| **0 阶** | **年轮古桩林坛**（八边深板岩苔石林基 + 正南缓坡 + 西北苍劲御神古木与注连绳/垂樱冠 + 东北林间石灯 + 4 座年轮树桩台） | `kukunochi_tier_0.bbmodel` | `4.25 × 4.61 × 2.81` | `4.65 × 5.01 × 3.41` | `5 × 6 × 4` | **4** (`slot_0..3`) | 正南石坡走入，中央巨型年轮心材盘正上方完全敞开，4 座古桩供台齐腰顺手。 |
| **1 阶** | **垂樱木庭祠**（十二边林庭 + 南/西石坡 + 西北板根古树与跨空樱枝飞拱 + 东北木造神门与紫旗灵灯 + 8 座注连树桩台） | `kukunochi_tier_1.bbmodel` | `7.48 × 7.50 × 4.56` | `7.88 × 7.90 × 5.16` | `8 × 8 × 6` | **8** (`slot_0..7`) | 西北古树与 `slot_0` 错开避让无穿模，中央年轮盘上空留宽阔天窗，8 座树桩皆可达。 |
| **2 阶** | **久久能智御神木殿**（十六边古林神庭 + 四向石木坡道 + 正南深橡樱木神门 + 西北参天御神母树与樱枝天拱 + 东北古樱与木钟亭 + 12 座雕木古桩台） | `kukunochi_tier_2.bbmodel` | `11.81 × 11.81 × 7.50` | `12.21 × 12.21 × 8.10` | `13 × 13 × 9` | **12** (`slot_0..11`) | 四向缓坡直通神庭，正南神门挂紫旗纸垂；外四角与内八方 12 座古桩全部步行可达。 |

---

## 3. 静态主体、动画装饰、碰撞与点击区域分离规格

1. **静态主体（`static_body` + `pedestal_body_*`）**：林庭台基、年轮心材盘、缓坡、御神树干/板根/树冠、跨空樱枝拱、神门与木钟亭。
2. **动画装饰（不默认建碰撞/代理 BE）**：
   - T0：`t0_amber_core`、`t0_lantern_swing`、`t0_shide_sway`、`slot_0..3`
   - T1：`t1_amber_core`、`t1_leaf_orbit`、`t1_banner_sway`、`t1_lantern_ne`、`slot_0..7`
   - T2：`t2_heartwood_core`、`t2_leaf_orbit_in/out`、`t2_gate_banners`、`t2_gate_lan_l/r`、`slot_0..11`
3. **行走碰撞**：台基、缓坡、树干底部与神门柱基建简化碰撞；高空树冠、跨空枝拱、紫旗纸垂、灵灯与叶环不设阻塞碰撞。
4. **实际点击区域与自动化端点**：4/8/12 处树桩供台分别映射至真实祭品台；可达主体点击打开原 `RitualCoreMenu`。
5. **必要净空**：`5×6×4` / `8×8×6` / `13×13×9` 格。

---

## 4. 无缝 `idle` 动画与几何评估

| 阶次 | 周期 | 静态面 | 动态面 | 总面数 | 元件数 | 动画摘要 |
|---|---|---|---|---|---|---|
| **0 阶** | `6.0 s` | 361 | 44 | **405** | 13 mesh / 8 cube | 琥珀木核缓浮自转、石灯与注连纸垂轻摆、`slot_0..3` 缓浮自转 |
| **1 阶** | `8.0 s` | 869 | 80 | **949** | 31 mesh / 13 cube | 琥珀木核自转、6 枚樱叶/林叶公转、紫旗与灵灯轻摆、`slot_0..7` 缓浮自转 |
| **2 阶** | `12.0 s` | 1373 | 202 | **1575** | 54 mesh / 21 cube | 心材琥珀核自转、内外双轨叶灵环、神门紫旗与双灵灯轻摆、`slot_0..11` 缓浮自转 |

---

## 5. 0~2 阶生存无序合成配方（`recipes.json`，≤ 9 格）

| 阶次 | layout ID | 无序配料（9 格） |
|---|---|---|
| **0 阶** | `gensokyou:kukunochi_grove` | `ritual_core` ×1 + `ritual_stone_0` ×2 + `ritual_pedestal` ×2 + `minecraft:dark_oak_log` ×1 + `minecraft:stone_bricks` ×1 + `minecraft:mossy_cobblestone` ×1 + `minecraft:lantern` ×1 |
| **1 阶** | `gensokyou:kukunochi_grove_t1` | `kukunochi_grove` ×1 + `ritual_stone_1` ×2 + `ritual_pedestal` ×2 + `minecraft:cherry_log` ×1 + `minecraft:deepslate_tiles` ×1 + `gensokyou:spirit_iron` ×2 |
| **2 阶** | `gensokyou:kukunochi_grove_t2` | `kukunochi_grove_t1` ×1 + `ritual_stone_2` ×2 + `ritual_pedestal` ×2 + `minecraft:cherry_sapling` ×1 + `minecraft:sea_lantern` ×1 + `gensokyou:star_silver` ×1 + `gensokyou:refined_cinnabar` ×1 |
