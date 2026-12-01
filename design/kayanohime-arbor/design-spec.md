# 草野姬神花亭（`gensokyou:kaya_no_hime_circle`）0~2 阶模型仪式设计交接单

> 对应规范：`model-ritual-design`；共享图集：`kayanohime_atlas.png`（256×256）；模型格式：Blockbench `free`（连续多边形 `mesh` + 旋转 `cube`）；坐标系：16 模型单位 = 1 格，锚点 `(0, 0, 0)` 位于放置格底面中心，**正面朝南（+Z）**。

---

## 1. 原仪式功能、阶级与供位核对（依据 `kaya_no_hime_circle.json` & `KayaNoHimeBehavior.java`）

- **仪式定位**：**0~2 阶**（`tiers: [0, 1, 2]`）可开关（`toggleable: true`）工具献祭资源仪式（草花之神・花卉/草木/苔藓等植物域产出）。
  - 消耗祭品台上的锄头（`#minecraft:hoes`）与灵力（`BASE_SP_COST × 4^L`），按工具材质与不消耗信物结算并自核心上方空投产物；接入仅替换结构表示，不改动 `KayaNoHimeBehavior` 经济数值与光柱逻辑。
- **祭品台数量核实（严格一致）**：经核查 `data/gensokyou/rituals/kaya_no_hime_circle.json`：
  - **0 阶**：**4 座**（`['P', 0, 0, 3]`）→ `slot_0` ~ `slot_3`
  - **1 阶**：**8 座**（新增 `['P', 3, 0, 3]`）→ `slot_0` ~ `slot_7`
  - **2 阶**：**12 座**（新增 `['P', 4, 0, 4]`）→ `slot_0` ~ `slot_11`
- **规范槽序映射（严格遵循原阵 `(y, z, x)` 排序）**：
  - **0 阶（4 座）**：`slot_0` 北、`slot_1` 西、`slot_2` 东、`slot_3` 南
  - **1 阶（8 座）**：`slot_0` 西北、`slot_1` 北、`slot_2` 东北、`slot_3` 西、`slot_4` 东、`slot_5` 西南、`slot_6` 南、`slot_7` 东南
  - **2 阶（12 座）**：`slot_0` 外西北、`slot_1` 外东北、`slot_2` 内西北、`slot_3` 内北、`slot_4` 内东北、`slot_5` 内西、`slot_6` 内东、`slot_7` 内西南、`slot_8` 内南、`slot_9` 内东南、`slot_10` 外西南、`slot_11` 外东南
- **占位假物规范**：所有预览锄头与花蜜信物均以 `preview_item_*` 命名，位于 root 直属 `slot_i` 骨骼下，运行时导出器剔除。

---

## 2. 0~2 阶形体包络、尺寸与交互动线总表

| 阶次 | 名称与造型原型 | 源资产 `.bbmodel` | 实际静态包络（宽×深×高，格） | 动画最大包络（格） | 必要净空（格） | 祭品台数 | 玩家动线与交互说明 |
|---|---|---|---|---|---|---|---|
| **0 阶** | **苔石花棚小亭**（八边苔石花圃 + 正南橡木缓坡 + 西北弯曲藤蔓花棚与垂藤 + 东北花园木灯 + 4 座花苔木台） | `kayanohime_tier_0.bbmodel` | `4.19 × 4.55 × 2.62` | `4.59 × 4.95 × 3.22` | `5 × 5 × 4` | **4** (`slot_0..3`) | 正南橡木踏坡走入，4 座缀花供台环绕中央莲露花盘，正上方完全敞开。 |
| **1 阶** | **百花藤廊花亭**（十二边花圃 + 南/东木栈缓坡 + 西北非对称双檐花亭与紫藤飞廊 + 东北双柱花架吊灯 + 8 座花台） | `kayanohime_tier_1.bbmodel` | `7.36 × 7.38 × 4.38` | `7.76 × 7.78 × 4.98` | `8 × 8 × 5` | **8** (`slot_0..7`) | 花亭偏置西北，保证中央莲露池天窗宽阔；8 座花台步行环绕可达。 |
| **2 阶** | **草野姬四季百花园殿**（十六边环流花瓣溪广场 + 四向橡木拱桥 + 正南花檐园门 + 西北重檐花阁与悬藤大拱 + 东北悬花塔楼 + 12 座四季花台） | `kayanohime_tier_2.bbmodel` | `11.44 × 11.44 × 6.44` | `11.84 × 11.84 × 7.04` | `12 × 12 × 8` | **12** (`slot_0..11`) | 四向木桥跨过花瓣溪直入花庭，正南花门迎客；外四角 + 内八方共 12 台步行无阻。 |

---

## 3. 静态主体、动画装饰、碰撞与点击区域分离规格

1. **静态主体（`static_body` + `pedestal_body_*`）**：花圃台基、花瓣溪、木栈桥、莲露盘、园门、花亭/花阁、藤拱、花塔与四季花簇。
2. **动画装饰（不默认建碰撞/代理 BE）**：
   - T0：`t0_bloom_core`、`t0_lantern_swing`、`t0_vine_drape`、`slot_0..3`
   - T1：`t1_bloom_core`、`t1_petal_orbit`、`t1_lantern_l/r`、`t1_wisteria_sway`、`slot_0..7`
   - T2：`t2_bloom_core`、`t2_petal_orbit_in/out`、`t2_gate_ribbons`、`t2_gate_lan_l/r`、`t2_arch_wisteria`、`slot_0..11`
3. **行走碰撞**：台基、花瓣溪底面、木栈桥、亭柱与园门柱基建简化碰撞；高空藤拱、垂藤、花瓣公转环与吊灯不设阻塞碰撞。
4. **实际点击区域与自动化端点**：4/8/12 处花台分别映射到真实祭品台；主体部位打开原 `RitualCoreMenu`。
5. **必要净空**：`5×5×4` / `8×8×5` / `12×12×8` 格。

---

## 4. 无缝 `idle` 动画与几何评估

| 阶次 | 周期 | 静态面 | 动态面 | 总面数 | 元件数 | 动画摘要 |
|---|---|---|---|---|---|---|
| **0 阶** | `6.0 s` | 410 | 66 | **476** | 14 mesh / 17 cube | 莲露晶核缓浮自转、园灯与垂藤轻摆、`slot_0..3` 缓浮自转 |
| **1 阶** | `8.0 s` | 728 | 154 | **882** | 28 mesh / 33 cube | 莲露晶核自转、6 枚花瓣晶石公转、双吊灯与垂藤轻摆、`slot_0..7` 缓浮自转 |
| **2 阶** | `12.0 s` | 1151 | 250 | **1401** | 40 mesh / 58 cube | 莲露晶核自转、内外双轨花瓣环、园门彩带/吊灯与藤拱紫藤轻摆、`slot_0..11` 缓浮自转 |

---

## 5. 0~2 阶生存无序合成配方（`recipes.json`，≤ 9 格）

| 阶次 | layout ID | 无序配料（9 格） |
|---|---|---|
| **0 阶** | `gensokyou:kayanohime_arbor` | `ritual_core` ×1 + `ritual_stone_0` ×2 + `ritual_pedestal` ×2 + `minecraft:moss_block` ×1 + `minecraft:oak_log` ×1 + `minecraft:poppy` ×1 + `minecraft:lantern` ×1 |
| **1 阶** | `gensokyou:kayanohime_arbor_t1` | `kayanohime_arbor` ×1 + `ritual_stone_1` ×2 + `ritual_pedestal` ×2 + `minecraft:moss_block` ×1 + `minecraft:cornflower` ×1 + `gensokyou:spirit_iron` ×2 |
| **2 阶** | `gensokyou:kayanohime_arbor_t2` | `kayanohime_arbor_t1` ×1 + `ritual_stone_2` ×2 + `ritual_pedestal` ×2 + `minecraft:flowering_azalea` ×1 + `minecraft:lily_of_the_valley` ×1 + `gensokyou:star_silver` ×1 + `gensokyou:refined_cinnabar` ×1 |
