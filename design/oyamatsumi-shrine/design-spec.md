# 大山祇神之座（`gensokyou:oyamatsumi_circle`）0~2 阶模型仪式设计交接单

> 对应规范：`model-ritual-design`；共享图集：`oyamatsumi_atlas.png`（256×256）；模型格式：Blockbench `free`（连续多边形 `mesh` + 旋转 `cube`）；坐标系：16 模型单位 = 1 格，锚点 `(0, 0, 0)` 位于放置格底面中心，**正面朝南（+Z）**。

---

## 1. 原仪式功能、阶级与供位核对（依据 `oyamatsumi_circle.json` & `OyamatsumiBehavior.java`）

- **仪式定位**：**0~2 阶**（`tiers: [0, 1, 2]`）可开关（`toggleable: true`）工具献祭资源仪式（山之主・矿产与石料双通道产出）。
  - 消耗祭品台上的镐子（`#minecraft:pickaxes`）与灵力（`BASE_SP_COST × 4^L`），按工具材质与不消耗的信物（凋灵骷髅头 ×3 解锁地狱池、龙首 ×1 解锁末地池、指导书解锁幻想乡低阶带：辰砂/灵铁矿、花精之滴解锁幻想乡中阶带：星银矿/鬼石），分别从「石料」（`30 × mult^L`）与「矿物」（`10 × mult^L`）双独立通道结算并自核心上方空投产物。
  - 接入只更换结构表示，不改动既有经济数值、双通道保底逻辑与结算光柱特效（`KIND_SACRIFICE`）。
- **祭品台数量核实（严格一致）**：经核查 `data/gensokyou/rituals/oyamatsumi_circle.json`，原阵各阶祭品台逐级递增：
  - **0 阶**：**4 座**（`level 0` 定义 `['P', 0, 0, 3]`，四重对称展开）→ `slot_0` ~ `slot_3`
  - **1 阶**：**8 座**（`level 1` 新增 `['P', 2, 0, 2]`，四重对称展开）→ `slot_0` ~ `slot_7`
  - **2 阶**：**12 座**（`level 2` 新增 `['P', 0, 0, 7]`，四重对称展开）→ `slot_0` ~ `slot_11`
- **规范槽序映射（严格遵循原阵 `(y, z, x)` 排序）**：
  - **0 阶（4 座）**：`slot_0` 北 `(0,0,-3)`、`slot_1` 西 `(-3,0,0)`、`slot_2` 东 `(3,0,0)`、`slot_3` 南 `(0,0,3)`
  - **1 阶（8 座）**：`slot_0` 北 `(0,0,-3)`、`slot_1` 西北 `(-2,0,-2)`、`slot_2` 东北 `(2,0,-2)`、`slot_3` 西 `(-3,0,0)`、`slot_4` 东 `(3,0,0)`、`slot_5` 西南 `(-2,0,2)`、`slot_6` 东南 `(2,0,2)`、`slot_7` 南 `(0,0,3)`
  - **2 阶（12 座）**：`slot_0` 外北 `(0,0,-7)`、`slot_1` 内北 `(0,0,-3)`、`slot_2` 内西北 `(-2,0,-2)`、`slot_3` 内东北 `(2,0,-2)`、`slot_4` 外西 `(-7,0,0)`、`slot_5` 内西 `(-3,0,0)`、`slot_6` 内东 `(3,0,0)`、`slot_7` 外东 `(7,0,0)`、`slot_8` 内西南 `(-2,0,2)`、`slot_9` 内东南 `(2,0,2)`、`slot_10` 内南 `(0,0,3)`、`slot_11` 外南 `(0,0,7)`
- **占位假物规范**：所有供盘预览镐子与信物晶石均以 `preview_item_*` 命名，空台图隐藏，运行时导出器自动剔除，游戏内由真实 `ItemStack` 替代。

---

## 2. 0~2 阶形体包络、尺寸与交互动线总表

| 阶次 | 名称与造型原型 | 源资产 `.bbmodel` | 实际静态包络（宽×深×高，格） | 动画最大包络（格） | 必要净空（格） | 祭品台数 | 玩家动线与交互说明 |
|---|---|---|---|---|---|---|---|
| **0 阶** | **磐座露坛**（八边深板岩台基 + 非对称西北御神磐座与注连绳 + 紫晶矿簇 + 东北木挑矿灯 + 4 座切角石砧） | `oyamatsumi_tier_0.bbmodel` | `4.25 × 4.52 × 2.94` | `4.65 × 4.92 × 3.54` | `5 × 5 × 4` | **4** (`slot_0..3`) | 正南缓坡方解石阶直通台面，四周平地绕行一周即可顺手放镐与信物（齐腰高 ~1.18 格），中央地脉石盘正上方完全敞开。 |
| **1 阶** | **矿脉岩窟祠**（双层十二边层岩台基 + NW/NE 非对称双峰与自然岩拱 + 悬空神社木梁纸垂双吊灯 + 8 座双环石砧） | `oyamatsumi_tier_1.bbmodel` | `7.15 × 7.39 × 5.44` | `7.55 × 7.79 × 6.04` | `8 × 8 × 7` | **8** (`slot_0..7`) | 半开放岩窟中庭彻底敞开，正南双灯石阶走入；4 座外正方标准砧 + 4 座内对角苔石砧全部无遮挡，中央上空留宽阔天窗供空投落物。 |
| **2 阶** | **大山祇灵峰岩殿**（十六边青金矿脉环渠广场 + 四向石桥 + 正南风化石造明神鸟居 + NW 主峰与自然巨岩天拱 + NE 矿泉飞瀑 + 12 座礼器矿砧） | `oyamatsumi_tier_2.bbmodel` | `10.75 × 10.75 × 9.11` | `11.15 × 11.15 × 9.71` | `12 × 12 × 10` | **12** (`slot_0..11`) | 四向缓坡石桥跨过矿脉渠直入中庭，正南石鸟居立于外南 `slot_11` 与内南 `slot_10` 之间；12 座供台（4 外环礼器高砧 + 8 内环砧）步行皆可达，中央天窗通透。 |

> **满台净空核验**：所有 `slot_0`~`slot_N` 展示中心位于石砧顶沿上方 ≥ 3.6 模型单位处，放入镐子、头颅、指导书、花精之滴并在 `idle` 中自转浮沉时均无穿模。各阶精确 `slot_*` 坐标见 `stats.json` 与 `slot_map.png`。

---

## 3. 静态主体、动画装饰、碰撞与点击区域分离规格

为避免用整座大包围盒生成冗余代理 BE，交付按以下五类分离：

1. **静态主体（`static_body` + `pedestal_body_*`）**：
   - 地基、中央地脉池/主坛、四向石阶/石桥、石鸟居、山峰、自然岩拱、固定矿晶簇、矿泉飞瀑与石灯柱。
2. **动画装饰（独立骨骼组）**：
   - T0：`t0_ore_core`、`t0_lantern_swing`、`t0_shide_sway`、`slot_0..3`
   - T1：`t1_ore_core`、`t1_shard_orbit`、`t1_lantern_l`、`t1_lantern_r`、`t1_shide_sway`、`slot_0..7`
   - T2：`t2_ore_core`、`t2_inner_orbit`、`t2_outer_orbit`、`t2_torii_shide`、`t2_lantern_sw`、`t2_lantern_ne`、`slot_0..11`
   - 以上动画件**不默认生成实体碰撞或代理 BE**，仅参与渲染与动画净空计算。
3. **行走碰撞（简化碰撞体积）**：
   - 台基顶面、中央地脉坛壁、山峰基座、石鸟居柱基与正南/四向缓坡石桥生成简化行走碰撞，确保玩家无需跳跃或飞行即可沿斜坡步行进入中庭并绕行全部供台。
   - 高空自然岩拱、挑杆吊灯、纸垂、悬浮晶核与公转碎矿环**不生成阻塞性实体碰撞**。
4. **实际点击区域与自动化端点**：
   - **供盘区（4 / 8 / 12 处）**：每个 `slot_i` 对应真实祭品台，其石砧顶沿与上方展示物点击盒均落到同一真实祭品台；外部漏斗/管道接至对应槽位。
   - **主体区**：台基、中央主坛、山峰底部、石鸟居柱等可达主体部位点击均打开原 `RitualCoreMenu`（需适配 T2 半径的菜单交互距离）；普通部位代理核心物品接口（遵循原 `ToolSacrificeBehavior` 契约）。
5. **必要净空**：
   - 按上表「必要净空（格）」在放置投影与服务端冲突检查阶段预留（`5×5×4` / `8×8×7` / `12×12×10`），确保四周动线、高空岩拱与动画扫掠区不被地形裁剪或邻近结构重叠。

---

## 4. 无缝 `idle` 动画规格

所有 `idle` 动画首尾关键帧（`t = 0` 与 `t = length`）完全闭合（或整圈 ±360° 线性循环）：

| 阶次 | 周期 | 动画轨道说明 |
|---|---|---|
| **0 阶** | `6.0 s` | `t0_ore_core` 缓浮 +2.0u 并 360° 自转；`t0_lantern_swing` ±4.0° 轻摆；`t0_shide_sway` ±4.5° 轻拂；`slot_0..3` 缓浮 +1.2u + 360° 自转。 |
| **1 阶** | `8.0 s` | `t1_ore_core` 缓浮 +2.8u 并 360° 自转；`t1_shard_orbit` 倾角 ±6.0° 反向 -360° 公转并轻柔起伏 +1.8u；双吊灯 `t1_lantern_l/r` 错峰 ±4.5° 缓摆；`t1_shide_sway` ±5.0° 轻拂；`slot_0..7` 缓浮 +1.4u + 360° 自转。 |
| **2 阶** | `12.0 s` | `t2_ore_core` 缓浮 +3.6u 并 360° 自转；`t2_inner_orbit` 倾斜 ±8°/+5° 正向 +360° 公转；`t2_outer_orbit` 反向 -360° 公转并缓浮 +2.4u；石鸟居纸垂 `t2_torii_shide` ±5.5° 拂动；双侧吊灯 `t2_lantern_sw/ne` 错峰 ±4.5° 缓摆；`slot_0..11` 缓浮 +1.5u + 360° 自转。 |

---

## 5. 几何面数与运行占位评估表

> 注：删面与减少运行代理 BE 是两类独立收益，不能用纯面数推算帧率；接入后按 `model-ritual-code-dev` 的同屏压力场景实机验收。

| 阶次 | 静态四边形 | 动态四边形 | 总四边形 | `mesh` / `cube` 元件数 | 真实祭品台数 | 动画新增占位说明 |
|---|---|---|---|---|---|---|
| **0 阶** | 515 | 66 | **581** | 15 mesh / 24 cube | 4 | 仅中央晶核、吊灯与纸垂微幅摆动，无额外地面占位。 |
| **1 阶** | 944 | 140 | **1084** | 30 mesh / 34 cube | 8 | 碎矿公转环与双吊灯位于岩窟内腔，不超出静态包络。 |
| **2 阶** | 1603 | 232 | **1835** | 54 mesh / 62 cube | 12 | 双轨晶石星环位于主坛上空天窗内，仅需动画净空，不分配代理 BE。 |

---

## 6. 0~2 阶生存无序合成配方方案（`recipes.json`，工作台 ≤ 9 格）

> 遵循规则：0 阶**纯主世界材料**；高阶仅接受上一阶**全新空核心**（带 `gensokyou:model_ritual_layout` 组件的 `gensokyou:model_ritual_core`）升级，禁止继承打包凭证或库存；任意相邻阶不重方。

| 阶次 | 建议 layout ID | 无序配料（工作台格数） | 材料进度说明 |
|---|---|---|---|
| **0 阶** | `gensokyou:oyamatsumi_shrine` | `gensokyou:ritual_core` ×1 + `gensokyou:ritual_stone_0` ×2 + `gensokyou:ritual_pedestal` ×2 + `minecraft:deepslate` ×2 + `minecraft:raw_iron_block` ×1 + `minecraft:lantern` ×1（**9 格**） | 纯主世界开荒期可得，呼应深板岩与粗铁矿脉 |
| **1 阶** | `gensokyou:oyamatsumi_shrine_t1` | `gensokyou:oyamatsumi_shrine` ×1 + `gensokyou:ritual_stone_1` ×2 + `gensokyou:ritual_pedestal` ×2 + `minecraft:amethyst_block` ×1 + `minecraft:waxed_copper_block` ×1 + `gensokyou:spirit_iron` ×2（**9 格**） | 0 阶空核升级 + 增补供台 + 紫水晶/铜块 + T1 幻想乡灵铁 + 1 阶仪式石 |
| **2 阶** | `gensokyou:oyamatsumi_shrine_t2` | `gensokyou:oyamatsumi_shrine_t1` ×1 + `gensokyou:ritual_stone_2` ×2 + `gensokyou:ritual_pedestal` ×2 + `minecraft:lapis_block` ×1 + `minecraft:calcite` ×1 + `gensokyou:star_silver` ×1 + `gensokyou:refined_cinnabar` ×1（**9 格**） | 1 阶空核升级 + 增补供台 + 青金石/方解石 + T2 幻想乡星银与精炼辰砂 + 2 阶仪式石 |

---

## 7. 给开发侧（`model-ritual-code-dev`）的交接确认项

1. **`free` 格式连续 `mesh` 导出支持**：已沿用与 `kagutsuchi-flame` 相同的 `free` 格式 `mesh`（含三角/四边面）+ 旋转 `cube` 规范，`preview_item_*` 可直接由导出器滤除。
2. **变长槽位映射（4 / 8 / 12 槽）**：务必按本交接单第 1 节与 `slot_map.png` 的 `(y, z, x)` 规范序绑定 `slot_0..3`、`slot_0..7`、`slot_0..11`，确保工具扫描与不消耗信物计数在所有入口一致，且为 `slot_*` 导出动画轨道以带动真实物品浮沉自转。
3. **空投落点与结算光柱兼容**：三阶模型中央主坛正上方均保留了完全通透的天窗，原有 `RitualOutputs.spawn` 空投落点与 `KIND_SACRIFICE` 结算光柱特效可直接复用。
4. **资产清单**：
   - 可复现生成脚本：`design/oyamatsumi-shrine/build_oyamatsumi.py`
   - 共享图集：`design/oyamatsumi-shrine/oyamatsumi_atlas.png`
   - 0~2 阶源模型：`oyamatsumi_tier_0.bbmodel` ~ `oyamatsumi_tier_2.bbmodel`
   - 1:1 同框对比源模型与渲染图：`oyamatsumi_all_tiers_lineup.bbmodel` / `preview_all_tiers_lineup.png`
   - 分阶 5 合 1 核验图（含空/满台对照）：`preview_tier_0.png` ~ `preview_tier_2.png`
   - 稳定编号定位图：`slot_map.png`
   - 配方方案与统计数据：`recipes.json` / `stats.json`
